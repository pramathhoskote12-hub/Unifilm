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
    // Spring injects a request-scoped proxy for the current session.
    private final HttpSession session;

    public HomeController(
            TmdbService tmdbService,
            UserRepository userRepository,
            MovieListRepository movieListRepository,
            RatingRepository ratingRepository,
            HttpSession session
    ) {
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

    @GetMapping("/api/movies/search")
    @ResponseBody
    public String searchMovies(
            @RequestParam String query
    ) {
        return tmdbService.searchMovies(query);
    }

    @GetMapping("/api/movies/{movieId}")
    @ResponseBody
    public String getMovieDetails(
            @PathVariable String movieId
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

    // The logged-in user if there is one, otherwise the shared demo user.
    private User getTemporaryUser() {

        User loggedIn =
                CurrentUserAdvice.findCurrentUser(session, userRepository);

        if (loggedIn != null) {
            return loggedIn;
        }

        return userRepository
                .findByUsername("demoUser")
                .orElseGet(() ->
                        userRepository.save(
                                new User("demoUser")
                        )
                );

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

        User user =
                getTemporaryUser();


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

        User user = getTemporaryUser();
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();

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


    /* ---------- REVIEWS FOR A MOVIE (the three sections) ---------- */

    @GetMapping("/api/movies/{movieId}/reviews")
    @ResponseBody
    public java.util.Map<String, Object> movieReviews(
            @PathVariable Long movieId
    ) {

        java.util.Map<String, java.util.List<java.util.Map<String, Object>>> sections = new java.util.LinkedHashMap<>();
        for (Verdict v : Verdict.values()) {
            sections.put(v.name(), new java.util.ArrayList<>());
        }

        movieListRepository.findByMovieId(movieId).stream()
                .filter(e -> e.getVerdict() != null && e.getUser().getPasswordHash() != null)
                .sorted(java.util.Comparator.comparing(MovieList::getUpdatedAt).reversed())
                .forEach(e -> {
                    java.util.Map<String, Object> r = new java.util.LinkedHashMap<>();
                    r.put("username", e.getUser().getUsername());
                    r.put("initials", e.getUser().getInitials());
                    r.put("hue", e.getUser().getAvatarHue());
                    r.put("status", e.getStatus().getLabel());
                    r.put("score", ratingRepository.findByUserIdAndMovieId(e.getUser().getId(), movieId)
                            .map(Rating::getScore).orElse(null));
                    r.put("review", e.getReview());
                    r.put("ago", ProfileController.timeAgo(e.getUpdatedAt()));
                    sections.get(e.getVerdict().name()).add(r);
                });

        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("sections", sections);
        return out;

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

        User user =
                getTemporaryUser();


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

        User user =
                getTemporaryUser();


        return movieListRepository
                .findByUserIdAndMovieId(
                        user.getId(),
                        movieId
                )
                .isPresent();

    }

}