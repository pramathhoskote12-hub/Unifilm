package com.unifilm;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String username;

    @Column(unique = true)
    private String email;

    private String passwordHash;

    // Short "about me" shown on the profile.
    @Column(length = 300)
    private String bio;

    // Free text, e.g. "Bengaluru".
    private String location;

    // When the account was created.
    private LocalDateTime createdAt;

    // Last time the user logged in or changed their list.
    private LocalDateTime lastActiveAt;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL)
    private List<Rating> ratings = new ArrayList<>();

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL)
    private List<MovieList> movieList = new ArrayList<>();

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (lastActiveAt == null) {
            lastActiveAt = createdAt;
        }
    }

    public User() {
    }

    public User(String username) {
        this.username = username;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getLastActiveAt() {
        return lastActiveAt != null ? lastActiveAt : createdAt;
    }

    public void setLastActiveAt(LocalDateTime lastActiveAt) {
        this.lastActiveAt = lastActiveAt;
    }

    /** One or two letters for the round avatar. */
    public String getInitials() {
        if (username == null || username.isEmpty()) {
            return "?";
        }
        String[] parts = username.split("[._]+");
        String first = parts[0].substring(0, 1);
        String second = parts.length > 1 && !parts[1].isEmpty() && Character.isLetter(parts[1].charAt(0))
                ? parts[1].substring(0, 1) : "";
        return (first + second).toUpperCase();
    }

    /** A stable colour (0-359) per user, used for the avatar gradient. */
    public int getAvatarHue() {
        return username == null ? 150 : Math.floorMod(username.hashCode(), 360);
    }

    public List<Rating> getRatings() {
        return ratings;
    }

    public List<MovieList> getMovieList() {
        return movieList;
    }
}
