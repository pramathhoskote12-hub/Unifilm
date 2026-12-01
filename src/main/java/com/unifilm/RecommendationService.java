package com.unifilm;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * "Picked by your friends": movies and anime that friends rated highly, loved or
 * liked, that aren't on my own list yet.
 *
 * How it scores a title:
 *   1. Each friend gets a taste match with me (0-100%), from how close our scores are
 *      on the titles we've both rated. Few shared titles pull it towards 50%, so one
 *      lucky match doesn't count for much.
 *   2. Each friend's entry gives a signal: a 9/10 counts more than a 6/10, scores of
 *      5 or less and Dropped/"Didn't like it" count for nothing, a favourite gets a bonus,
 *      and unscored entries count a little (Liked it > Completed > Plan to watch).
 *   3. A title's total is the sum of signal x (0.5 + taste match) over the friends who have it.
 *      So two friends who loved something beat one, and friends whose taste is close to
 *      mine count more.
 */
@Service
public class RecommendationService {

    private static final int SHRINK = 3;     // shared titles needed before the match moves far from 50%

    private final FriendService friendService;
    private final MovieListRepository movieLists;
    private final RatingRepository ratings;
    private final AnimeEntryRepository animeLists;

    public RecommendationService(FriendService friendService, MovieListRepository movieLists,
                                 RatingRepository ratings, AnimeEntryRepository animeLists) {
        this.friendService = friendService;
        this.movieLists = movieLists;
        this.ratings = ratings;
        this.animeLists = animeLists;
    }

    public Picks forUser(User me, int limit) {
        List<User> friends = friendService.friendsOf(me);

        Set<Long> myMovies = movieLists.findByUserId(me.getId()).stream()
                .map(MovieList::getMovieId).collect(Collectors.toSet());
        Map<Long, Integer> myMovieScores = scoresOf(me);
        Map<Long, AnimeEntry> myAnime = byKey(animeLists.findByUserId(me.getId()), AnimeEntry::getMalId);

        Map<Long, Candidate> movies = new HashMap<>();
        Map<Long, Candidate> anime = new HashMap<>();
        List<FriendMatch> matches = new ArrayList<>();

        for (User friend : friends) {
            List<MovieList> theirMovies = movieLists.findByUserId(friend.getId());
            Map<Long, Integer> theirMovieScores = scoresOf(friend);
            List<AnimeEntry> theirAnime = animeLists.findByUserId(friend.getId());

            // ---- taste match from titles we've both scored ----
            int shared = 0;
            double diffSum = 0;
            for (var e : theirMovieScores.entrySet()) {
                Integer mine = myMovieScores.get(e.getKey());
                if (mine != null) {
                    shared++;
                    diffSum += Math.abs(mine - e.getValue());
                }
            }
            for (AnimeEntry a : theirAnime) {
                AnimeEntry mine = myAnime.get(a.getMalId());
                if (mine != null && mine.getScore() != null && a.getScore() != null) {
                    shared++;
                    diffSum += Math.abs(mine.getScore() - a.getScore());
                }
            }
            double raw = shared == 0 ? 0.5 : 1 - (diffSum / shared) / 9.0;
            double match = (shared * raw + SHRINK * 0.5) / (shared + SHRINK);
            matches.add(new FriendMatch(friend, (int) Math.round(match * 100), shared,
                    theirMovies.size() + theirAnime.size()));
            double weight = 0.5 + match;

            // ---- their movies I haven't listed ----
            for (MovieList m : theirMovies) {
                if (myMovies.contains(m.getMovieId())) continue;
                Integer score = theirMovieScores.get(m.getMovieId());
                double s = signal(score, m.getStatus(), m.isFavorite(), m.getVerdict());
                if (s <= 0) continue;
                movies.computeIfAbsent(m.getMovieId(), id -> new Candidate(
                                id, m.getTitle(),
                                m.getPosterPath() == null || m.getPosterPath().isBlank()
                                        ? null : "https://image.tmdb.org/t/p/w342" + m.getPosterPath(),
                                "/movie/" + id, firstGenres(m.getGenres())))
                        .add(friend, s * weight, score, m.isFavorite());
            }

            // ---- their anime I haven't listed ----
            for (AnimeEntry a : theirAnime) {
                if (myAnime.containsKey(a.getMalId())) continue;
                double s = signal(a.getScore(), a.getStatus(), a.isFavorite(), null);
                if (s <= 0) continue;
                anime.computeIfAbsent(a.getMalId(), id -> new Candidate(
                                id, a.getTitle(), a.getImageUrl(), a.getMalUrl(), a.getMetaLine()))
                        .add(friend, s * weight, a.getScore(), a.isFavorite());
            }
        }

        matches.sort(Comparator.comparingInt(FriendMatch::percent).reversed()
                .thenComparing(f -> f.friend().getUsername(), String.CASE_INSENSITIVE_ORDER));

        return new Picks(top(movies, limit), top(anime, limit), matches);
    }

    /**
     * How strongly one friend's entry argues for a title. 0 means "not a recommendation".
     */
    static double signal(Integer score, WatchStatus status, boolean favorite, Verdict verdict) {
        if (status == WatchStatus.DROPPED || verdict == Verdict.DISLIKED) return 0;
        double s;
        if (score != null && score > 0) {
            if (score <= 5) return 0;
            s = (score - 5) / 5.0;                       // 6 -> 0.2 ... 10 -> 1.0
        } else if (verdict == Verdict.LIKED) {
            s = 0.6;
        } else if (status == WatchStatus.COMPLETED || status == WatchStatus.WATCHING) {
            s = 0.3;
        } else if (status == WatchStatus.PLAN_TO_WATCH) {
            s = 0.1;
        } else {
            s = 0.15;
        }
        if (favorite) s += 0.4;
        return s;
    }

    private static List<Candidate> top(Map<Long, Candidate> all, int limit) {
        return all.values().stream()
                .sorted(Comparator.comparingDouble(Candidate::total).reversed()
                        .thenComparing(c -> -c.friends.size())
                        .thenComparing(c -> c.title == null ? "" : c.title, String.CASE_INSENSITIVE_ORDER))
                .limit(limit)
                .toList();
    }

    private Map<Long, Integer> scoresOf(User u) {
        return ratings.findByUserId(u.getId()).stream()
                .filter(r -> r.getScore() != null && r.getScore() > 0)
                .collect(Collectors.toMap(Rating::getMovieId, Rating::getScore, (a, b) -> a));
    }

    private static <T> Map<Long, T> byKey(List<T> list, Function<T, Long> key) {
        Map<Long, T> out = new HashMap<>();
        list.forEach(x -> out.putIfAbsent(key.apply(x), x));
        return out;
    }

    private static String firstGenres(String genres) {
        if (genres == null || genres.isBlank()) return "";
        return Arrays.stream(genres.split(",")).map(String::trim).limit(2).collect(Collectors.joining(" · "));
    }


    /* ---------- results ---------- */

    public record Picks(List<Candidate> movies, List<Candidate> anime, List<FriendMatch> friends) {
    }

    public record FriendMatch(User friend, int percent, int shared, int entries) {
    }

    /** Why a friend vouches for a title: their score and whether it's a favourite. */
    public record Vouch(User friend, Integer score, boolean favorite) {
        public String label() {
            String s = friend.getUsername();
            if (score != null && score > 0) s += " " + score + "/10";
            if (favorite) s += " ♥";
            return s;
        }
    }

    public static final class Candidate {
        private final long id;
        private final String title;
        private final String imageUrl;
        private final String link;
        private final String meta;
        private final List<Vouch> friends = new ArrayList<>();
        private double total;

        Candidate(long id, String title, String imageUrl, String link, String meta) {
            this.id = id;
            this.title = title;
            this.imageUrl = imageUrl;
            this.link = link;
            this.meta = meta;
        }

        void add(User friend, double points, Integer score, boolean favorite) {
            total += points;
            friends.add(new Vouch(friend, score, favorite));
        }

        public long getId() { return id; }
        public String getTitle() { return title; }
        public String getImageUrl() { return imageUrl; }
        public String getLink() { return link; }
        public String getMeta() { return meta; }
        public double total() { return total; }
        public List<Vouch> getFriends() {
            return friends.stream()
                    .sorted(Comparator.comparing((Vouch v) -> v.score() == null ? 0 : v.score()).reversed())
                    .toList();
        }

        /** "alice 9/10, bob ♥ and 2 more" */
        public String getWhy() {
            List<Vouch> sorted = getFriends();
            String names = sorted.stream().limit(2).map(Vouch::label).collect(Collectors.joining(", "));
            return sorted.size() > 2 ? names + " and " + (sorted.size() - 2) + " more" : names;
        }
    }
}
