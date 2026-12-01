package com.unifilm;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * A comment posted in one of the three piles on a movie page
 * (Liked it / Mixed / Didn't like it). Anyone logged in can post as many as they like.
 */
@Entity
@Table(name = "movie_comment", indexes = @Index(columnList = "movie_id"))
public class MovieComment {

    public static final int MAX_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "movie_id", nullable = false)
    private Long movieId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Verdict verdict;

    @Column(nullable = false, length = MAX_LENGTH)
    private String text;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public MovieComment() {
    }

    public MovieComment(User user, Long movieId, Verdict verdict, String text) {
        this.user = user;
        this.movieId = movieId;
        this.verdict = verdict;
        this.text = text;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public Long getMovieId() { return movieId; }
    public Verdict getVerdict() { return verdict; }
    public String getText() { return text; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
