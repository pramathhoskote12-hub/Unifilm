package com.unifilm;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * An anime series (or OVA, special, anime movie...) on someone's list, identified by
 * its MyAnimeList id. Kept apart from MovieList, which is keyed by TMDB movie ids.
 */
@Entity
@Table(
        name = "anime_list",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "mal_id"})
)
public class AnimeEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "mal_id", nullable = false)
    private Long malId;

    private String title;

    // English title from MAL, when it differs from the main (usually romaji) title.
    private String englishTitle;

    @Column(length = 500)
    private String imageUrl;

    // MAL's media type: tv, movie, ova, ona, special, music...
    private String mediaType;

    // Total episodes (null while it's still airing and unknown).
    private Integer episodes;

    private Integer startYear;

    // Comma-separated genre names from MAL.
    @Column(length = 500)
    private String genres;

    @Enumerated(EnumType.STRING)
    private WatchStatus status;

    // 1-10, or null for no score.
    private Integer score;

    private Boolean favorite;

    private LocalDateTime addedAt;

    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (addedAt == null) addedAt = now;
        if (updatedAt == null) updatedAt = addedAt;
        if (status == null) status = WatchStatus.PLAN_TO_WATCH;
        if (favorite == null) favorite = false;
    }

    public AnimeEntry() {
    }

    public AnimeEntry(User user, Long malId) {
        this.user = user;
        this.malId = malId;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public Long getMalId() { return malId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getEnglishTitle() { return englishTitle; }
    public void setEnglishTitle(String englishTitle) { this.englishTitle = englishTitle; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public String getMediaType() { return mediaType; }
    public void setMediaType(String mediaType) { this.mediaType = mediaType; }

    public Integer getEpisodes() { return episodes; }
    public void setEpisodes(Integer episodes) { this.episodes = episodes; }

    public Integer getStartYear() { return startYear; }
    public void setStartYear(Integer startYear) { this.startYear = startYear; }

    public String getGenres() { return genres; }
    public void setGenres(String genres) { this.genres = genres; }

    public WatchStatus getStatus() { return status == null ? WatchStatus.PLAN_TO_WATCH : status; }
    public void setStatus(WatchStatus status) { this.status = status; }

    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }

    public boolean isFavorite() { return Boolean.TRUE.equals(favorite); }
    public void setFavorite(boolean favorite) { this.favorite = favorite; }

    public LocalDateTime getAddedAt() { return addedAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt != null ? updatedAt : addedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    /** Link to the series on MyAnimeList. */
    public String getMalUrl() {
        return "https://myanimelist.net/anime/" + malId;
    }

    /** "TV · 24 eps · 2019", skipping whatever is unknown. */
    public String getMetaLine() {
        StringBuilder sb = new StringBuilder();
        if (mediaType != null && !mediaType.isBlank()) sb.append(MalService.mediaTypeLabel(mediaType));
        if (episodes != null && episodes > 0) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(episodes).append(episodes == 1 ? " ep" : " eps");
        }
        if (startYear != null) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(startYear);
        }
        return sb.toString();
    }
}
