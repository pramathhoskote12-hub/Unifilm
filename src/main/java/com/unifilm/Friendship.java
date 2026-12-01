package com.unifilm;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * A friend request from one member to another. While accepted is false it is a
 * pending request; once the other person accepts, the two are friends (both ways).
 * Declining or unfriending deletes the row.
 */
@Entity
@Table(
        name = "friendships",
        uniqueConstraints = @UniqueConstraint(columnNames = {"requester_id", "addressee_id"})
)
public class Friendship {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Who sent the request.
    @ManyToOne
    @JoinColumn(name = "requester_id", nullable = false)
    private User requester;

    // Who it was sent to.
    @ManyToOne
    @JoinColumn(name = "addressee_id", nullable = false)
    private User addressee;

    @Column(nullable = false)
    private boolean accepted;

    private LocalDateTime createdAt;

    private LocalDateTime acceptedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Friendship() {
    }

    public Friendship(User requester, User addressee) {
        this.requester = requester;
        this.addressee = addressee;
    }

    public Long getId() {
        return id;
    }

    public User getRequester() {
        return requester;
    }

    public User getAddressee() {
        return addressee;
    }

    public boolean isAccepted() {
        return accepted;
    }

    public void accept() {
        this.accepted = true;
        this.acceptedAt = LocalDateTime.now();
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getAcceptedAt() {
        return acceptedAt;
    }

    /** The person on the other side of this friendship, seen from userId. */
    public User other(Long userId) {
        return requester.getId().equals(userId) ? addressee : requester;
    }
}
