package io.maddennis.auth;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "customers")
public class Customer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Google's stable per-account id ("sub" claim). */
    @Column(nullable = false, unique = true, updatable = false, length = 64)
    private String googleSub;

    @Column(nullable = false)
    private String email;
    private String fullName;
    @Column(length = 1024)
    private String pictureUrl;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant lastLoginAt;

    protected Customer() {}

    public Customer(String googleSub, String email, String fullName, String pictureUrl) {
        this.googleSub = googleSub;
        this.email = email;
        this.fullName = fullName;
        this.pictureUrl = pictureUrl;
        this.createdAt = Instant.now();
        this.lastLoginAt = this.createdAt;
    }

    public void touchLogin(String email, String fullName, String pictureUrl) {
        this.email = email;
        this.fullName = fullName;
        this.pictureUrl = pictureUrl;
        this.lastLoginAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getGoogleSub() { return googleSub; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public String getPictureUrl() { return pictureUrl; }
}
