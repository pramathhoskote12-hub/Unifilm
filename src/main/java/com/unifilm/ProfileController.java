package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * User profile dashboard (/u/{username}) and the members directory (/members).
 */
@Controller
public class ProfileController {

    private static final DateTimeFormatter JOINED =
            DateTimeFormatter.ofPattern("MMM d, yyyy");

    private static final int HEATMAP_WEEKS = 12;

    private final UserRepository userRepository;
    private final MovieListRepository movieListRepository;
    private final RatingRepository ratingRepository;
    private final FriendService friendService;
    private final AnimeEntryRepository animeRepository;

    public ProfileController(
            UserRepository userRepository,
            MovieListRepository movieListRepository,
            RatingRepository ratingRepository,
            FriendService friendService,
            AnimeEntryRepository animeRepository
    ) {
        this.userRepository = userRepository;
        this.movieListRepository = movieListRepository;
        this.ratingRepository = ratingRepository;
        this.friendService = friendService;
        this.animeRepository = animeRepository;
    }


    /* ---------- MY PROFILE ---------- */

    @GetMapping("/profile")
    public String myProfile(HttpSession session) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        return me == null ? "redirect:/login" : "redirect:/u/" + me.getUsername();
    }


    /* ---------- PROFILE DASHBOARD ---------- */

    @GetMapping("/u/{username}")
    public String profile(
            @PathVariable String username,
            HttpSession session,
            Model model
    ) {
        User user = userRepository
                .findByUsernameIgnoreCase(username)
                .filter(u -> u.getPasswordHash() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        boolean isOwner = me != null && me.getId().equals(user.getId());

        List<MovieList> entries = movieListRepository.findByUserId(user.getId());
        Map<Long, Rating> ratings = ratingRepository.findByUserId(user.getId()).stream()
                .collect(Collectors.toMap(Rating::getMovieId, r -> r, (a, b) -> a));

        List<EntryView> views = entries.stream()
                .map(e -> new EntryView(e, ratings.get(e.getMovieId())))
                .sorted(Comparator.comparing(EntryView::updatedAt).reversed())
                .toList();

        model.addAttribute("profileUser", user);
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("joined", user.getCreatedAt() == null ? "—" : user.getCreatedAt().format(JOINED));
        model.addAttribute("lastOnline", timeAgo(user.getLastActiveAt()));

        // ---- friends ----
        model.addAttribute("friendState", friendService.state(me, user));
        model.addAttribute("profileFriends", friendService.friendsOf(user));

        // ---- anime series (from MyAnimeList) ----
        model.addAttribute("animeList", AnimeController.sorted(animeRepository.findByUserId(user.getId())));

        // ---- headline stats ----
        long completedMinutes = views.stream()
                .filter(v -> v.status() == WatchStatus.COMPLETED)
                .mapToLong(v -> v.runtime() == null ? 0 : v.runtime())
                .sum();
        model.addAttribute("daysWatched", String.format("%.1f", completedMinutes / 1440.0));
        model.addAttribute("hoursWatched", completedMinutes / 60);

        IntSummaryStatistics scoreStats = ratings.values().stream()
                .mapToInt(Rating::getScore).summaryStatistics();
        model.addAttribute("meanScore",
                scoreStats.getCount() == 0 ? "—" : String.format("%.2f", scoreStats.getAverage()));
        model.addAttribute("scoredCount", scoreStats.getCount());
        model.addAttribute("totalEntries", views.size());

        // ---- status breakdown ----
        Map<WatchStatus, Long> byStatus = new EnumMap<>(WatchStatus.class);
        for (WatchStatus s : WatchStatus.values()) {
            byStatus.put(s, 0L);
        }
        views.forEach(v -> byStatus.merge(v.status(), 1L, Long::sum));
        List<StatusSlice> slices = Arrays.stream(WatchStatus.values())
                .map(s -> new StatusSlice(s, byStatus.get(s),
                        views.isEmpty() ? 0 : byStatus.get(s) * 100.0 / views.size()))
                .toList();
        model.addAttribute("statusSlices", slices);

        // ---- score distribution (10 down to 1) ----
        long[] scoreCounts = new long[11];
        ratings.values().forEach(r -> {
            if (r.getScore() >= 1 && r.getScore() <= 10) {
                scoreCounts[r.getScore()]++;
            }
        });
        long maxScoreCount = Arrays.stream(scoreCounts).max().orElse(0);
        List<ScoreBar> scoreBars = new ArrayList<>();
        for (int s = 10; s >= 1; s--) {
            scoreBars.add(new ScoreBar(s, scoreCounts[s],
                    maxScoreCount == 0 ? 0 : scoreCounts[s] * 100.0 / maxScoreCount));
        }
        model.addAttribute("scoreBars", scoreBars);

        // ---- top genres (from movies they've actually watched) ----
        Map<String, Long> genreCounts = views.stream()
                .filter(v -> v.status() == WatchStatus.COMPLETED || v.status() == WatchStatus.WATCHING)
                .filter(v -> v.genres() != null)
                .flatMap(v -> Arrays.stream(v.genres().split(",")))
                .map(String::trim)
                .filter(g -> !g.isEmpty())
                .collect(Collectors.groupingBy(g -> g, Collectors.counting()));
        List<Map.Entry<String, Long>> topGenres = genreCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(5)
                .toList();
        long topGenreMax = topGenres.isEmpty() ? 1 : topGenres.get(0).getValue();
        model.addAttribute("topGenres", topGenres.stream()
                .map(e -> new ScoreBar(0, e.getValue(), e.getValue() * 100.0 / topGenreMax))
                .toList());
        model.addAttribute("topGenreNames", topGenres.stream().map(Map.Entry::getKey).toList());

        // ---- favorites ----
        model.addAttribute("favorites", views.stream().filter(EntryView::favorite).limit(10).toList());

        // ---- recent updates ----
        model.addAttribute("recent", views.stream().limit(8).toList());

        // ---- written reviews, newest first ----
        List<EntryView> reviews = views.stream()
                .filter(v -> v.review() != null && !v.review().isBlank())
                .toList();
        model.addAttribute("reviews", reviews.stream().limit(6).toList());
        model.addAttribute("reviewCount", reviews.size());

        // ---- how their verdicts split across the three sections ----
        Map<Verdict, Long> verdicts = new EnumMap<>(Verdict.class);
        for (Verdict v : Verdict.values()) {
            verdicts.put(v, 0L);
        }
        views.stream().filter(v -> v.verdict() != null)
                .forEach(v -> verdicts.merge(v.verdict(), 1L, Long::sum));
        model.addAttribute("verdicts", verdicts);

        // ---- activity heatmap (last 12 weeks, Monday-first columns) ----
        model.addAttribute("heatmap", buildHeatmap(views, ratings.values()));

        // ---- the list itself, grouped into tabs ----
        Map<WatchStatus, List<EntryView>> grouped = new EnumMap<>(WatchStatus.class);
        for (WatchStatus s : WatchStatus.values()) {
            grouped.put(s, new ArrayList<>());
        }
        views.forEach(v -> grouped.get(v.status()).add(v));
        grouped.values().forEach(list -> list.sort(Comparator.comparing(EntryView::title, String.CASE_INSENSITIVE_ORDER)));
        model.addAttribute("grouped", grouped);
        model.addAttribute("statuses", WatchStatus.values());

        return "profile";
    }


    /* ---------- MEMBERS DIRECTORY ---------- */

    @GetMapping("/members")
    public String members(Model model) {
        List<User> users = userRepository.findAll().stream()
                .filter(u -> u.getPasswordHash() != null)
                .sorted(Comparator.comparing(User::getLastActiveAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        List<MemberCard> cards = users.stream().map(u -> {
            List<MovieList> list = movieListRepository.findByUserId(u.getId());
            long completed = list.stream().filter(e -> e.getStatus() == WatchStatus.COMPLETED).count();
            OptionalDouble mean = ratingRepository.findByUserId(u.getId()).stream()
                    .mapToInt(Rating::getScore).average();
            return new MemberCard(u, list.size(), completed,
                    mean.isPresent() ? String.format("%.1f", mean.getAsDouble()) : "—",
                    timeAgo(u.getLastActiveAt()));
        }).toList();

        model.addAttribute("members", cards);
        return "members";
    }


    /* ---------- helpers ---------- */

    private List<List<HeatCell>> buildHeatmap(List<EntryView> views, Collection<Rating> ratings) {
        Map<LocalDate, Integer> perDay = new HashMap<>();
        views.forEach(v -> {
            if (v.addedAt() != null) perDay.merge(v.addedAt().toLocalDate(), 1, Integer::sum);
            if (v.updatedAt() != null && !v.updatedAt().equals(v.addedAt()))
                perDay.merge(v.updatedAt().toLocalDate(), 1, Integer::sum);
        });
        ratings.forEach(r -> {
            if (r.getRatedAt() != null) perDay.merge(r.getRatedAt().toLocalDate(), 1, Integer::sum);
        });

        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(today.getDayOfWeek().getValue() - 1L)
                .minusWeeks(HEATMAP_WEEKS - 1L);

        List<List<HeatCell>> weeks = new ArrayList<>();
        for (int w = 0; w < HEATMAP_WEEKS; w++) {
            List<HeatCell> week = new ArrayList<>();
            for (int d = 0; d < 7; d++) {
                LocalDate day = start.plusWeeks(w).plusDays(d);
                int count = perDay.getOrDefault(day, 0);
                int level = day.isAfter(today) ? -1
                        : count == 0 ? 0 : count == 1 ? 1 : count <= 3 ? 2 : count <= 5 ? 3 : 4;
                week.add(new HeatCell(day.format(DateTimeFormatter.ofPattern("MMM d")), count, level));
            }
            weeks.add(week);
        }
        return weeks;
    }

    static String timeAgo(LocalDateTime time) {
        if (time == null) {
            return "never";
        }
        Duration d = Duration.between(time, LocalDateTime.now());
        long minutes = Math.max(0, d.toMinutes());
        if (minutes < 2) return "just now";
        if (minutes < 60) return minutes + " minutes ago";
        long hours = minutes / 60;
        if (hours < 24) return hours + (hours == 1 ? " hour ago" : " hours ago");
        long days = hours / 24;
        if (days < 30) return days + (days == 1 ? " day ago" : " days ago");
        long months = days / 30;
        return months + (months == 1 ? " month ago" : " months ago");
    }


    /* ---------- view records ---------- */

    public record EntryView(
            Long movieId, String title, String posterPath, WatchStatus status,
            boolean favorite, Integer runtime, String genres, Integer score,
            Verdict verdict, String review,
            LocalDateTime addedAt, LocalDateTime updatedAt
    ) {
        EntryView(MovieList e, Rating r) {
            this(e.getMovieId(), e.getTitle(), e.getPosterPath(), e.getStatus(),
                    e.isFavorite(), e.getRuntimeMinutes(), e.getGenres(),
                    r == null ? null : r.getScore(), e.getVerdict(), e.getReview(),
                    e.getAddedAt(), e.getUpdatedAt());
        }

        public String ago() {
            return timeAgo(updatedAt);
        }

        public String posterUrl() {
            return posterPath == null || posterPath.isBlank()
                    ? null : "https://image.tmdb.org/t/p/w342" + posterPath;
        }

        public String runtimeLabel() {
            if (runtime == null || runtime == 0) return "—";
            return runtime / 60 + "h " + runtime % 60 + "m";
        }
    }

    public record StatusSlice(WatchStatus status, long count, double percent) {}

    public record ScoreBar(int score, long count, double percent) {}

    public record HeatCell(String label, int count, int level) {}

    public record MemberCard(User user, int entries, long completed, String meanScore, String lastOnline) {}
}
