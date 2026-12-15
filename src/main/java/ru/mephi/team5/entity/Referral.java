package ru.mephi.team5.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.time.LocalDateTime;

@Entity
@Table(name = "referrals", indexes = @Index(name = "idx_referrals_inviter", columnList = "inviter_user_id"))
@Check(constraints = "invited_user_id <> inviter_user_id")
public class Referral {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invited_user_id", nullable = false, unique = true)
    private User invitedUser;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inviter_user_id", nullable = false)
    private User inviterUser;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected Referral() {
    }

    public Referral(User inviter, User invited) {
        this.inviterUser = inviter;
        this.invitedUser = invited;
    }

    public User getInvitedUser() {
        return invitedUser;
    }

    public User getInviterUser() {
        return inviterUser;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
