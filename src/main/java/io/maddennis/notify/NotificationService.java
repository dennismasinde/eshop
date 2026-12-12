package io.maddennis.notify;

import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminAccountRepository;
import io.maddennis.auth.AdminRole;
import com.vaadin.flow.shared.Registration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Stores in-app notifications and tells open browser tabs about new ones.
 *
 * Notifications are best-effort and must never get in the way of an order or a payment, so:
 *  - they are written only AFTER the business transaction that caused them has committed (a rolled-back
 *    payment never announces itself), and
 *  - they are written in their own transaction, so a failure here is logged and never rolls anything back.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    static final int MAX_TITLE = 120;
    static final int MAX_BODY = 500;
    static final int MAX_LIST = 100;
    private static final Duration KEEP = Duration.ofDays(90);

    private final AppNotificationRepository repo;
    private final AdminAccountRepository admins;
    private final TransactionTemplate newTx;
    private final Map<String, List<Runnable>> listeners = new ConcurrentHashMap<>();
    private volatile PushSender pushSender;        // optional: phone alerts, when the keys are configured

    public NotificationService(AppNotificationRepository repo, AdminAccountRepository admins, PlatformTransactionManager txManager) {
        this.repo = repo;
        this.admins = admins;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Autowired(required = false)
    public void setPushSender(PushSender pushSender) {
        this.pushSender = pushSender;
    }

    // ------------------------------------------------------------------ sending

    /** Sends one notification to one person (customer, delivery person or staff member). */
    public void send(String email, NotificationType type, String title, String body, String link, String orderNumber) {
        String to = normalize(email);
        if (to.isEmpty()) return;
        afterCommit(() -> deliver(() -> List.of(to), type, title, body, link, orderNumber));
    }

    /** Sends to every enabled administrator and order manager, except {@code exceptEmail} (usually whoever did the thing). */
    public void sendToOrderManagers(NotificationType type, String title, String body, String link, String orderNumber, String exceptEmail) {
        afterCommit(() -> deliver(() -> staff(AdminRole::canManageOrders, exceptEmail), type, title, body, link, orderNumber));
    }

    /** Sends to the owners (the roles allowed to handle money), for things that need a human look. */
    public void sendToOwners(NotificationType type, String title, String body, String link, String orderNumber) {
        afterCommit(() -> deliver(() -> staff(AdminRole::canRefund, null), type, title, body, link, orderNumber));
    }

    private List<String> staff(Predicate<AdminRole> role, String exceptEmail) {
        String except = normalize(exceptEmail);
        List<String> out = new ArrayList<>();
        for (AdminAccount a : admins.findAllByOrderByEmailAsc()) {
            if (a.isEnabled() && role.test(a.getRole()) && !a.getEmail().equalsIgnoreCase(except)) out.add(normalize(a.getEmail()));
        }
        return out;
    }

    private void deliver(Supplier<Collection<String>> recipients, NotificationType type, String title, String body,
                         String link, String orderNumber) {
        try {
            List<String> stored = newTx.execute(st -> {
                List<String> done = new ArrayList<>();
                for (String to : new LinkedHashSet<>(recipients.get())) {
                    repo.save(new AppNotification(to, type, cut(title, MAX_TITLE), cut(body, MAX_BODY), link, orderNumber));
                    done.add(to);
                }
                return done;
            });
            if (stored != null) {
                stored.forEach(this::publish);                      // the new rows are committed by now
                PushSender push = pushSender;
                if (push != null && !stored.isEmpty()) push.push(stored, title, body, link, orderNumber);   // phones, best effort
            }
        } catch (RuntimeException e) {
            log.warn("Could not store notification {} for order {}: {}", type, orderNumber, e.toString());
        }
    }

    /** Runs the action once the surrounding transaction has committed; straight away if there is none. */
    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { action.run(); }
            });
        } else {
            action.run();
        }
    }

    // ------------------------------------------------------------------ live updates

    /** Calls {@code listener} whenever something new arrives for this person. It may run on any thread. */
    public Registration addListener(String email, Runnable listener) {
        String key = normalize(email);
        listeners.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(listener);
        return () -> listeners.computeIfPresent(key, (k, l) -> { l.remove(listener); return l.isEmpty() ? null : l; });
    }

    private void publish(String email) {
        List<Runnable> l = listeners.get(email);
        if (l == null) return;
        for (Runnable r : l) {
            try { r.run(); } catch (RuntimeException ignored) { /* a closed tab must not stop the others */ }
        }
    }

    // ------------------------------------------------------------------ reading

    @Transactional(readOnly = true)
    public long unreadCount(String email) {
        return repo.countByRecipientEmailAndReadAtIsNull(normalize(email));
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<AppNotification> list(String email, boolean unreadOnly, int limit) {
        String to = normalize(email);
        PageRequest page = PageRequest.of(0, Math.max(1, Math.min(limit, MAX_LIST)));
        return unreadOnly
                ? repo.findByRecipientEmailAndReadAtIsNullOrderByCreatedAtDescIdDesc(to, page)
                : repo.findByRecipientEmailOrderByCreatedAtDescIdDesc(to, page);
    }

    @Transactional
    public void markRead(String email, Long id) {
        if (id != null) repo.markRead(id, normalize(email), Instant.now());
    }

    @Transactional
    public int markAllRead(String email) {
        return repo.markAllRead(normalize(email), Instant.now());
    }

    /** Old notifications are dropped so the table never grows without bound. */
    @Scheduled(cron = "0 30 3 * * *", zone = "Africa/Nairobi")
    @Transactional
    public void purgeOld() {
        int n = repo.deleteOlderThan(Instant.now().minus(KEEP));
        if (n > 0) log.info("Purged {} notifications older than {} days", n, KEEP.toDays());
    }

    // ------------------------------------------------------------------ helpers

    static String normalize(String email) { return email == null ? "" : email.trim().toLowerCase(Locale.ROOT); }

    private static String cut(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
