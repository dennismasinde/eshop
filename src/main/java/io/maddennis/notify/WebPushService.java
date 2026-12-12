package io.maddennis.notify;

import jakarta.annotation.PreDestroy;
import nl.martijndwars.webpush.Notification;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Security;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Phone alerts: the same messages as the bell, also pushed to the phones and browsers that opted in.
 *
 * Switched on by three variables: VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY and VAPID_SUBJECT (a mailto: address).
 * Without the keys everything here quietly does nothing and the "Turn on phone alerts" button stays hidden.
 *
 * The sound is the phone's own default notification sound: a web page cannot pick one.
 */
@Service
public class WebPushService implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(WebPushService.class);

    private static final int MAX_DEVICES_PER_PERSON = 10;
    private static final int TTL_SECONDS = 24 * 60 * 60;       // an alert that cannot be delivered within a day is stale

    private final PushSubscriptionRepository repo;
    private final String publicKey;
    private final nl.martijndwars.webpush.PushService client;   // null when push is not configured
    private final ExecutorService pool;

    public WebPushService(PushSubscriptionRepository repo,
                          @Value("${VAPID_PUBLIC_KEY:}") String publicKey,
                          @Value("${VAPID_PRIVATE_KEY:}") String privateKey,
                          @Value("${VAPID_SUBJECT:mailto:admin@example.com}") String subject) {
        this.repo = repo;
        this.publicKey = publicKey == null ? "" : publicKey.trim();
        nl.martijndwars.webpush.PushService c = null;
        if (!this.publicKey.isEmpty() && privateKey != null && !privateKey.isBlank()) {
            try {
                if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                    Security.addProvider(new BouncyCastleProvider());
                }
                c = new nl.martijndwars.webpush.PushService(this.publicKey, privateKey.trim(), subject.trim());
                log.info("Web push is on");
            } catch (Exception e) {
                log.warn("Web push is off: the VAPID keys could not be loaded ({})", e.toString());
            }
        } else {
            log.info("Web push is off: set VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY and VAPID_SUBJECT to turn it on");
        }
        this.client = c;
        this.pool = c == null ? null : Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "web-push");
            t.setDaemon(true);
            return t;
        });
    }

    public boolean enabled() { return client != null; }

    /** The key the browser needs to subscribe; empty when push is off. */
    public String publicKey() { return enabled() ? publicKey : ""; }

    // ------------------------------------------------------------------ devices

    /** Remembers (or takes over) this device for this person. Returns false if it was refused. */
    @Transactional
    public boolean subscribe(String email, String endpoint, String p256dh, String auth) {
        String to = NotificationService.normalize(email);
        if (!enabled() || to.isEmpty() || !PushPayload.endpointAllowed(endpoint) || !validKey(p256dh) || !validKey(auth)) {
            return false;
        }
        String ep = endpoint.trim();
        Optional<PushSubscription> existing = repo.findByEndpoint(ep);
        if (existing.isPresent()) {
            existing.get().rebind(to, p256dh.trim(), auth.trim());       // the device moved to this person, or renewed its keys
            return true;
        }
        if (repo.countByRecipientEmail(to) >= MAX_DEVICES_PER_PERSON) return false;
        repo.save(new PushSubscription(to, ep, p256dh.trim(), auth.trim()));
        return true;
    }

    @Transactional(readOnly = true)
    public boolean isSubscribed(String email, String endpoint) {
        return endpoint != null && repo.existsByEndpointAndRecipientEmail(endpoint.trim(), NotificationService.normalize(email));
    }

    public void unsubscribe(String email, String endpoint) {
        if (endpoint != null) repo.removeByEndpointAndEmail(endpoint.trim(), NotificationService.normalize(email));
    }

    private static boolean validKey(String k) {
        return k != null && !k.isBlank() && k.length() <= 255 && k.matches("[A-Za-z0-9_\\-=+/]+");
    }

    // ------------------------------------------------------------------ sending

    @Override
    public void push(Collection<String> emails, String title, String body, String link, String orderNumber) {
        if (!enabled() || emails == null || emails.isEmpty()) return;
        String payload = PushPayload.json(PushPayload.clip(title, 120), PushPayload.clip(body, 300),
                link == null ? "" : link, orderNumber == null ? "" : orderNumber);
        for (String email : new LinkedHashSet<>(emails)) {
            // The lookup and the network calls happen on our own threads, never on the one that took the payment.
            pool.execute(() -> sendToPerson(NotificationService.normalize(email), payload));
        }
    }

    private void sendToPerson(String email, String payload) {
        List<PushSubscription> devices;
        try {
            devices = repo.findByRecipientEmail(email);
        } catch (RuntimeException e) {
            log.warn("Could not read phone alert subscriptions: {}", e.toString());
            return;
        }
        for (PushSubscription d : devices) {
            deliver(d.getEndpoint(), d.getP256dhKey(), d.getAuthSecret(), payload);
        }
    }

    private void deliver(String endpoint, String p256dh, String auth, String payload) {
        try {
            Notification n = new Notification(endpoint, p256dh, auth, payload.getBytes(StandardCharsets.UTF_8), TTL_SECONDS);
            var response = client.send(n);
            int code = response.getStatusLine().getStatusCode();
            if (code == 404 || code == 410) {
                repo.removeByEndpoint(endpoint);                         // the phone uninstalled or revoked it
                log.info("Removed an expired phone alert subscription ({})", hostOf(endpoint));
            } else if (code >= 300) {
                log.warn("Phone alert to {} was answered with HTTP {}", hostOf(endpoint), code);
            }
        } catch (Exception e) {
            log.warn("Phone alert to {} failed: {}", hostOf(endpoint), e.toString());
        }
    }

    private static String hostOf(String endpoint) {
        try {
            return URI.create(endpoint).getHost();
        } catch (RuntimeException e) {
            return "unknown host";
        }
    }

    @PreDestroy
    void shutdown() {
        if (pool != null) pool.shutdown();
    }
}
