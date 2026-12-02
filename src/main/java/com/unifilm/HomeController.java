package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
public class HomeController {

    private final TmdbService tmdbService;
    private final UserRepository userRepository;
    private final MovieListRepository movieListRepository;
    private final RatingRepository ratingRepository;
    private final MovieCommentRepository commentRepository;
    // Spring injects a request-scoped proxy for the current session.
    private final HttpSession session;

    public HomeController(
            TmdbService tmdbService,
            UserRepository userRepository,
            MovieListRepository movieListRepository,
            RatingRepository ratingRepository,
            MovieCommentRepository commentRepository,
            HttpSession session
    ) {
        this.commentRepository = commentRepository;
        this.tmdbService = tmdbService;
        this.userRepository = userRepository;
        this.movieListRepository = movieListRepository;
        this.ratingRepository = ratingRepository;
        this.session = session;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/health")
    @ResponseBody
    public java.util.Map<String, String> health() {
        return java.util.Map.of("status", "ok");
    }

    @GetMapping("/api/movies/search")
    @ResponseBody
    public String searchMovies(
            @RequestParam String query
    ) {
        return tmdbService.searchMovies(query);
    }

    private static final java.util.Set<String> SORTS = java.util.Set.of(
            "popularity.desc", "vote_average.desc", "primary_release_date.desc",
            "primary_release_date.asc", "title.asc");

    @GetMapping("/api/movies/genres")
    @ResponseBody
    public String genres() {
        return tmdbService.genres();
    }

    // Search with paging and an optional year (the other filters are applied in the browser).
    @GetMapping("/api/movies/search/page")
    @ResponseBody
    public String searchPage(
            @RequestParam String query,
            @RequestParam(required = false) Integer year,
            @RequestParam(defaultValue = "1") int page
    ) {
        return tmdbService.searchMovies(query, year, Math.max(1, Math.min(page, 50)));
    }

    // Browse by genre / years / rating, sorted. Used by genre links and the filters with no search text.
    @GetMapping("/api/movies/discover")
    @ResponseBody
    public String discover(
            @RequestParam(required = false) Integer genre,
            @RequestParam(required = false) Integer yearFrom,
            @RequestParam(required = false) Integer yearTo,
            @RequestParam(required = false) Double minRating,
            @RequestParam(defaultValue = "popularity.desc") String sort,
            @RequestParam(defaultValue = "1") int page
    ) {
        if (!SORTS.contains(sort)) sort = "popularity.desc";
        if (minRating != null && (minRating <= 0 || minRating > 10)) minRating = null;
        return tmdbService.discover(genre, yearFrom, yearTo, minRating, sort, Math.max(1, Math.min(page, 50)));
    }

    // The best YouTube trailer for a movie: official trailer > any trailer > teaser.
    @GetMapping("/api/movies/{movieId}/trailer")
    @ResponseBody
    public org.springframework.http.ResponseEntity<java.util.Map<String, String>> trailer(
            @PathVariable long movieId
    ) {
        tools.jackson.databind.JsonNode best = null;
        int bestRank = Integer.MAX_VALUE;

        for (tools.jackson.databind.JsonNode v : JSON.readTree(tmdbService.videos(movieId)).path("results")) {
            if (!"YouTube".equals(v.path("site").asString(""))) continue;
            String type = v.path("type").asString("");
            boolean official = v.path("official").asBoolean(false);
            int rank = switch (type) {
                case "Trailer" -> official ? 0 : 1;
                case "Teaser" -> official ? 2 : 3;
                default -> -1;
            };
            if (rank >= 0 && rank < bestRank) {
                best = v;
                bestRank = rank;
            }
        }

        if (best == null) {
            return org.springframework.http.ResponseEntity.notFound().build();
        }
        return org.springframework.http.ResponseEntity.ok(java.util.Map.of(
                "key", best.path("key").asString(""),
                "name", best.path("name").asString("Trailer")));
    }

    private static final tools.jackson.databind.ObjectMapper JSON = new tools.jackson.databind.ObjectMapper();

    @GetMapping("/api/movies/trending")
    @ResponseBody
    public String trendingMovies() {
        return tmdbService.trendingThisWeek();
    }

    @GetMapping("/api/movies/{movieId}")
    @ResponseBody
    public String getMovieDetails(
            @PathVariable long movieId
    ) {
        return tmdbService.getMovieDetails(movieId);
    }

    @GetMapping("/movie/{movieId}")
    public String moviePage() {
        return "movie";
    }

    @GetMapping("/search")
    public String searchPage() {
        return "search-results";
    }


    /* ---------- CURRENT USER ---------- */

    // The logged-in user, or null. Lists belong to accounts, so there is no guest list.
    private User currentUser() {
        return CurrentUserAdvice.findCurrentUser(session, userRepository);
    }


    /* ---------- ADD TO MY LIST ---------- */

    @PostMapping("/api/my-list/add")
    @ResponseBody
    public String addToMyList(
            @RequestParam Long movieId,
            @RequestParam String title,
            @RequestParam(required = false) String posterPath,
            @RequestParam(required = false) Integer runtime,
            @RequestParam(required = false) String genres,
            @RequestParam(required = false) WatchStatus status,
            @RequestParam(required = false) Integer score,
            @RequestParam(required = false) Verdict verdict,
            @RequestParam(required = false) String review
    ) {

        User user = currentUser();
        if (user == null) {
            return "login";
        }

        if (title.isBlank()) {
            return "bad title";
        }
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }
        if (score != null && (score < 0 || score > 10)) {
            score = null;
        }


        MovieList existing = movieListRepository
                .findByUserIdAndMovieId(user.getId(), movieId)
                .orElse(null);

        // Old-style call (no details from the dialog) on a movie already in the list.
        if (existing != null && status == null && score == null && verdict == null && review == null) {
            return "already";
        }


        MovieList movie = existing != null
                ? existing
                : new MovieList(user, movieId, title, posterPath);

        if (runtime != null) {
            movie.setRuntimeMinutes(runtime);
        }
        if (genres != null && !genres.isBlank()) {
            movie.setGenres(genres);
        }
        if (status != null) {
            movie.setStatus(status);
        }

        // Only someone who has seen (some of) the movie can review it.
        boolean canReview = movie.getStatus() != WatchStatus.PLAN_TO_WATCH;

        if (canReview) {
            if (score != null) {
                saveScore(user, movieId, score);
            }
            Verdict effective = verdict != null ? verdict : Verdict.fromScore(score != null && score > 0 ? score : null);
            movie.setVerdict(effective);
            String text = review == null ? null : review.trim();
            if (text != null && text.length() > 1000) {
                text = text.substring(0, 1000);
            }
            movie.setReview(text == null || text.isEmpty() ? null : text);
        } else {
            movie.setVerdict(null);
            movie.setReview(null);
            ratingRepository.findByUserIdAndMovieId(user.getId(), movieId)
                    .ifPresent(ratingRepository::delete);
        }

        movie.setUpdatedAt(java.time.LocalDateTime.now());
        movieListRepository.save(movie);
        touch(user);


        return existing != null ? "updated" : "added";

    }


    /* ---------- ONE ENTRY (to pre-fill the dialog) ---------- */

    @GetMapping("/api/my-list/entry")
    @ResponseBody
    public java.util.Map<String, Object> myListEntry(
            @RequestParam Long movieId
    ) {

        User user = currentUser();
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();

        if (user == null) {
            out.put("inList", false);
            return out;
        }

        movieListRepository.findByUserIdAndMovieId(user.getId(), movieId).ifPresent(e -> {
            out.put("status", e.getStatus().name());
            out.put("verdict", e.getVerdict() == null ? null : e.getVerdict().name());
            out.put("review", e.getReview());
            out.put("score", ratingRepository.findByUserIdAndMovieId(user.getId(), movieId)
                    .map(Rating::getScore).orElse(null));
        });

        out.put("inList", !out.isEmpty());
        return out;

    }


    /* ---------- REVIEWS + COMMENTS FOR A MOVIE (the three piles) ---------- */

    // Each pile mixes list reviews (one per member, with their score) and comments
    // (posted straight into the pile, as many as people like), newest first.
    @GetMapping("/api/movies/{movieId}/reviews")
    @ResponseBody
    public java.util.Map<String, Object> movieReviews(
            @PathVariable Long movieId
    ) {

        User me = currentUser();

        java.util.Map<String, java.util.List<java.util.Map<String, Object>>> sections = new java.util.LinkedHashMap<>();
        for (Verdict v : Verdict.values()) {
            sections.put(v.name(), new java.util.ArrayList<>());
        }

        java.util.List<java.util.Map.Entry<java.time.LocalDateTime, java.util.Map<String, Object>>> all = new java.util.ArrayList<>();

        movieListRepository.findByMovieId(movieId).stream()
                .filter(e -> e.getVerdict() != null && e.getUser().getPasswordHash() != null)
                .forEach(e -> {
                    java.util.Map<String, Object> r = person(e.getUser());
                    r.put("type", "review");
                    r.put("verdict", e.getVerdict().name());
                    r.put("status", e.getStatus().getLabel());
                    r.put("score", ratingRepository.findByUserIdAndMovieId(e.getUser().getId(), movieId)
                            .map(Rating::getScore).orElse(null));
                    r.put("review", e.getReview());
                    r.put("ago", ProfileController.timeAgo(e.getUpdatedAt()));
                    all.add(java.util.Map.entry(e.getUpdatedAt(), r));
                });

        commentRepository.findByMovieId(movieId).forEach(c -> {
            java.util.Map<String, Object> r = person(c.getUser());
            r.put("type", "comment");
            r.put("id", c.getId());
            r.put("verdict", c.getVerdict().name());
            r.put("review", c.getText());
            r.put("ago", ProfileController.timeAgo(c.getCreatedAt()));
            r.put("mine", me != null && me.getId().equals(c.getUser().getId()));
            all.add(java.util.Map.entry(c.getCreatedAt(), r));
        });

        all.sort(java.util.Map.Entry.<java.time.LocalDateTime, java.util.Map<String, Object>>comparingByKey().reversed());
        all.forEach(e -> sections.get((String) e.getValue().get("verdict")).add(e.getValue()));

        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("sections", sections);
        out.put("loggedIn", me != null);
        return out;

    }

    private static java.util.Map<String, Object> person(User u) {
        java.util.Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("username", u.getUsername());
        r.put("initials", u.getInitials());
        r.put("hue", u.getAvatarHue());
        return r;
    }


    private void saveScore(User user, Long movieId, int score) {
        // score 0 means "no score".
        if (score == 0) {
            ratingRepository
                    .findByUserIdAndMovieId(user.getId(), movieId)
                    .ifPresent(ratingRepository::delete);
        } else if (score >= 1 && score <= 10) {
            Rating rating = ratingRepository
                    .findByUserIdAndMovieId(user.getId(), movieId)
                    .orElseGet(() -> new Rating(user, movieId, score));
            rating.setScore(score);
            rating.setRatedAt(java.time.LocalDateTime.now());
            ratingRepository.save(rating);
        }
    }


    /* ---------- UPDATE STATUS / SCORE / FAVORITE ---------- */

    @PostMapping("/api/my-list/update")
    @ResponseBody
    public String updateMyListEntry(
            @RequestParam Long movieId,
            @RequestParam(required = false) WatchStatus status,
            @RequestParam(required = false) Integer score,
            @RequestParam(required = false) Boolean favorite
    ) {

        User user =
                CurrentUserAdvice.findCurrentUser(session, userRepository);

        if (user == null) {
            return "login";
        }

        MovieList entry = movieListRepository
                .findByUserIdAndMovieId(user.getId(), movieId)
                .orElse(null);

        if (entry == null) {
            return "missing";
        }

        if (status != null) {
            entry.setStatus(status);
        }

        if (favorite != null) {
            entry.setFavorite(favorite);
        }

        if (score != null) {
            saveScore(user, movieId, score);
        }

        entry.setUpdatedAt(java.time.LocalDateTime.now());
        movieListRepository.save(entry);
        touch(user);

        return "updated";

    }


    private void touch(User user) {
        if (user.getPasswordHash() != null) {
            user.setLastActiveAt(java.time.LocalDateTime.now());
            userRepository.save(user);
        }
    }


    /* ---------- MY LIST PAGE ---------- */

    @GetMapping("/my-list")
    public String myListPage() {
        return "redirect:/profile";
    }


    /* ---------- REMOVE FROM MY LIST ---------- */

    @PostMapping("/api/my-list/remove")
    @ResponseBody
    public String removeFromMyList(
            @RequestParam Long movieId
    ) {

        User user = currentUser();
        if (user == null) {
            return "login";
        }


        movieListRepository
                .findByUserIdAndMovieId(
                        user.getId(),
                        movieId
                )
                .ifPresent(
                        movieListRepository::delete
                );

        ratingRepository
                .findByUserIdAndMovieId(user.getId(), movieId)
                .ifPresent(ratingRepository::delete);


        return "removed";

    }


    /* ---------- CHECK MY LIST ---------- */

    @GetMapping("/api/my-list/check")
    @ResponseBody
    public boolean checkMyList(
            @RequestParam Long movieId
    ) {

        User user = currentUser();
        if (user == null) {
            return false;
        }


        return movieListRepository
                .findByUserIdAndMovieId(
                        user.getId(),
                        movieId
                )
                .isPresent();

    }

}