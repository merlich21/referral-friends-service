package ru.mephi.team5.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.time.LocalDateTime;


@Entity
@Table(name = "users")
@Check(constraints = "referral_code ~ '^[A-Z0-9]{8}$'")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String login;

    @Column(nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "referral_code", nullable = false, unique = true, length = 8)
    private String referralCode;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected User() {
    }

    public User(String login, String passwordHash, String referralCode) {
        this.login = login;
        this.passwordHash = passwordHash;
        this.referralCode = referralCode;
    }

    public Long getId() {
        return id;
    }

    public String getLogin() {
        return login;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getReferralCode() {
        return referralCode;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
