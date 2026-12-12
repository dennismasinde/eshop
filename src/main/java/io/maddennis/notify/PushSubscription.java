package io.maddennis.notify;

import jakarta.persistence.*;

import java.time.Instant;

/** One phone or browser that agreed to receive alerts for one person (identified by email, like notifications). */
@Entity
@Table(name = "push_subscriptions",
        indexes = @Index(name = "idx_push_recipient", columnList = "recipient_email"))
public class PushSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipient_email", nullable = false, length = 320)
    private String recipientEmail;

    /** The address of the browser's push service for this device. Unique: a device belongs to one person at a time. */
    @Column(nullable = false, unique = true, length = 1000)
    private String endpoint;

    @Column(name = "p256dh_key", nullable = false, length = 255)
    private String p256dhKey;

    @Column(name = "auth_secret", nullable = false, length = 255)
    private String authSecret;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected PushSubscription() {}

    public PushSubscription(String recipientEmail, String endpoint, String p256dhKey, String authSecret) {
        this.recipientEmail = recipientEmail;
        this.endpoint = endpoint;
        this.p256dhKey = p256dhKey;
        this.authSecret = authSecret;
    }

    /** The same device signed in as someone else, or its keys were renewed. */
    public void rebind(String recipientEmail, String p256dhKey, String authSecret) {
        this.recipientEmail = recipientEmail;
        this.p256dhKey = p256dhKey;
        this.authSecret = authSecret;
    }

    public Long getId() { return id; }
    public String getRecipientEmail() { return recipientEmail; }
    public String getEndpoint() { return endpoint; }
    public String getP256dhKey() { return p256dhKey; }
    public String getAuthSecret() { return authSecret; }
    public Instant getCreatedAt() { return createdAt; }
}
