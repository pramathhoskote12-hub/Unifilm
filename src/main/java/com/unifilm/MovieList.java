package com.unifilm;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "movie_list",
        uniqueConstraints = {
                @UniqueConstraint(
                        columnNames = {"user_id", "movie_id"}
                )
        }
)
public class MovieList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "movie_id", nullable = false)
    private Long movieId;

    private String title;

    private String posterPath;

    // Watching, Completed, On Hold, Dropped or Plan to Watch.
    @Enumerated(EnumType.STRING)
    private WatchStatus status;

    // Shown in the "Favorites" section of the profile.
    private Boolean favorite;

    // Taken from TMDB when the movie is added; used for "days watched" and top genres.
    private Integer runtimeMinutes;

    // Comma-separated genre names, e.g. "Action, Science Fiction".
    private String genres;

    // Which discussion section the user's review goes in.
    @Enumerated(EnumType.STRING)
    private Verdict verdict;

    // Optional short review.
    @Column(length = 1000)
    private String review;

    // When the movie was added to the list.
    private LocalDateTime addedAt;

    // When the status, score or favorite last changed.
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (addedAt == null) {
            addedAt = now;
        }
        if (updatedAt == null) {
            updatedAt = addedAt;
        }
        if (status == null) {
            status = WatchStatus.PLAN_TO_WATCH;
        }
        if (favorite == null) {
            favorite = false;
        }
    }

    public MovieList() {
    }

    public MovieList(
            User user,
            Long movieId,
            String title,
            String posterPath
    ) {
        this.user = user;
        this.movieId = movieId;
        this.title = title;
        this.posterPath = posterPath;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Long getMovieId() {
        return movieId;
    }

    public void setMovieId(Long movieId) {
        this.movieId = movieId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getPosterPath() {
        return posterPath;
    }

    public void setPosterPath(String posterPath) {
        this.posterPath = posterPath;
    }

    public WatchStatus getStatus() {
        return status == null ? WatchStatus.PLAN_TO_WATCH : status;
    }

    public void setStatus(WatchStatus status) {
        this.status = status;
    }

    public boolean isFavorite() {
        return Boolean.TRUE.equals(favorite);
    }

    public void setFavorite(boolean favorite) {
        this.favorite = favorite;
    }

    public Integer getRuntimeMinutes() {
        return runtimeMinutes;
    }

    public void setRuntimeMinutes(Integer runtimeMinutes) {
        this.runtimeMinutes = runtimeMinutes;
    }

    public String getGenres() {
        return genres;
    }

    public void setGenres(String genres) {
        this.genres = genres;
    }

    public Verdict getVerdict() {
        return verdict;
    }

    public void setVerdict(Verdict verdict) {
        this.verdict = verdict;
    }

    public String getReview() {
        return review;
    }

    public void setReview(String review) {
        this.review = review;
    }

    public LocalDateTime getAddedAt() {
        return addedAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt != null ? updatedAt : addedAt;
    }

    public void setAddedAt(LocalDateTime addedAt) {
        this.addedAt = addedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
