package ru.mephi.team5.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.time.LocalDateTime;

@Entity
@Table(name = "friendships", uniqueConstraints = @UniqueConstraint(name = "uq_friendship_pair", columnNames = {"user_low", "user_high"}))
@Check(constraints = "user_low < user_high")
public class Friendship {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_low", nullable = false)
    private User userLow;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_high", nullable = false)
    private User userHigh;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected Friendship() {
    }

    public Friendship(User low, User high) {
        if (low.getId() >= high.getId()) throw new IllegalArgumentException("userLow must have smaller ID");
        this.userLow = low;
        this.userHigh = high;
    }

    public Long getId() {
        return id;
    }

    public User getUserLow() {
        return userLow;
    }

    public User getUserHigh() {
        return userHigh;
    }
}
