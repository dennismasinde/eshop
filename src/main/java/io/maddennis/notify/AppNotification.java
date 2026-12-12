package io.maddennis.notify;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * One in-app message for one person. People are identified by their (lower-case) email, which is the one
 * thing customers, delivery people and administrators all sign in with.
 */
@Entity
@Table(name = "notifications",
        indexes = @Index(name = "idx_notifications_recipient", columnList = "recipient_email, created_at"))
public class AppNotification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipient_email", nullable = false, updatable = false, length = 320)
    private String recipientEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 32)
    private NotificationType type;

    @Column(nullable = false, updatable = false, length = 120)
    private String title;

    @Column(nullable = false, updatable = false, length = 500)
    private String body;

    /** In-app location to open when the notification is clicked, e.g. "order/ES-ABC123" or "deliveries". */
    @Column(length = 200, updatable = false)
    private String link;

    @Column(length = 24, updatable = false)
    private String orderNumber;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant readAt;

    protected AppNotification() {}

    AppNotification(String recipientEmail, NotificationType type, String title, String body, String link, String orderNumber) {
        this.recipientEmail = recipientEmail;
        this.type = type;
        this.title = title;
        this.body = body;
        this.link = link;
        this.orderNumber = orderNumber;
    }

    public Long getId() { return id; }
    public String getRecipientEmail() { return recipientEmail; }
    public NotificationType getType() { return type; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public String getLink() { return link; }
    public String getOrderNumber() { return orderNumber; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
    public boolean isRead() { return readAt != null; }
}
