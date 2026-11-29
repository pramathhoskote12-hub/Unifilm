package com.unifilm;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * One member's vote for the film club's monthly screening.
 * Everyone gets one vote per month and can change it until the month ends.
 */
@Entity
@Table(
        name = "monthly_vote",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "vote_month"})
)
public class MonthlyVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    /** Like "2026-11". */
    @Column(name = "vote_month", nullable = false, length = 7)
    private String month;

    @Column(name = "movie_id", nullable = false)
    private Long movieId;

    @Column(nullable = false)
    private String title;

    private String posterPath;

    private LocalDateTime votedAt;

    public MonthlyVote() {
    }

    public MonthlyVote(User user, String month) {
        this.user = user;
        this.month = month;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getMonth() { return month; }
    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getPosterPath() { return posterPath; }
    public void setPosterPath(String posterPath) { this.posterPath = posterPath; }
    public LocalDateTime getVotedAt() { return votedAt; }
    public void setVotedAt(LocalDateTime votedAt) { this.votedAt = votedAt; }
}
