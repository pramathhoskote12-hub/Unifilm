package com.unifilm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * Runs list imports in the background: matches each movie to TMDB and adds it
 * to the user's list. The browser polls {@link #job} to show progress.
 */
@Service
public class ImportService {

    private static final Logger LOG = LoggerFactory.getLogger(ImportService.class);

    private final TmdbService tmdb;
    private final UserRepository userRepository;
    private final MovieListRepository movieListRepository;
    private final RatingRepository ratingRepository;
    private final ObjectMapper json = new ObjectMapper();

    // A couple of imports at a time; each one looks up a few movies in parallel.
    private final ExecutorService jobs = Executors.newFixedThreadPool(2);
    private final ExecutorService lookups = Executors.newFixedThreadPool(6);

    private final Map<String, Job> jobsById = new ConcurrentHashMap<>();

    public ImportService(TmdbService tmdb, UserRepository userRepository,
                         MovieListRepository movieListRepository, RatingRepository ratingRepository) {
        this.tmdb = tmdb;
        this.userRepository = userRepository;
        this.movieListRepository = movieListRepository;
        this.ratingRepository = ratingRepository;
    }


    /** Progress of one import, sent to the browser as JSON. */
    public static final class Job {
        public final String id = UUID.randomUUID().toString();
        public final String source;
        public volatile String state = "running";   // running, done, failed
        public volatile String message;
        public volatile int total;
        public volatile int done;
        public volatile int added;
        public volatile int alreadyOnList;
        public volatile int skippedNotMovies;
        public final List<String> notFound = Collections.synchronizedList(new ArrayList<>());
        final long userId;
        final long startedAt = System.currentTimeMillis();

        Job(long userId, String source) {
            this.userId = userId;
            this.source = source;
        }
    }

    public Job job(String id, long userId) {
        Job j = jobsById.get(id);
        return j != null && j.userId == userId ? j : null;
    }


    /** Starts an import. The parsing step runs in the background too, since it may download things. */
    public Job start(User user, String source, Callable<ListImportParsers.Parsed> parse) {
        // Forget jobs older than a day.
        long cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L;
        jobsById.values().removeIf(j -> j.startedAt < cutoff);

        Job job = new Job(user.getId(), source);
        jobsById.put(job.id, job);

        jobs.submit(() -> {
            try {
                ListImportParsers.Parsed parsed = parse.call();
                job.skippedNotMovies = parsed.skippedNotMovies();
                run(job, parsed.items());
                job.state = "done";
            } catch (IllegalArgumentException e) {
                job.message = e.getMessage();
                job.state = "failed";
            } catch (Exception e) {
                LOG.warn("Import failed", e);
                job.message = "Something went wrong while importing. Nothing after the last movie counted was added.";
                job.state = "failed";
            }
        });
        return job;
    }


    private void run(Job job, List<ImportItem> items) throws InterruptedException {

        job.total = items.size();
        if (items.isEmpty()) {
            job.message = "We couldn't find any movies in that list.";
            return;
        }

        User user = userRepository.findById(job.userId).orElseThrow();
        Set<Long> onList = movieListRepository.findByUserId(user.getId()).stream()
                .map(MovieList::getMovieId).collect(Collectors.toCollection(HashSet::new));

        // Look movies up in parallel, but save them one by one in list order.
        List<Future<Match>> futures = new ArrayList<>();
        for (ImportItem item : items) {
            futures.add(lookups.submit(() -> match(item)));
        }

        for (int i = 0; i < items.size(); i++) {
            ImportItem item = items.get(i);
            Match m;
            try {
                m = futures.get(i).get(2, TimeUnit.MINUTES);
            } catch (ExecutionException | TimeoutException e) {
                m = null;
            }

            if (m == null) {
                job.notFound.add(item.year() == null ? item.title() : item.title() + " (" + item.year() + ")");
            } else if (!onList.add(m.id)) {
                job.alreadyOnList++;
            } else {
                save(user, item, m);
                job.added++;
            }
            job.done = i + 1;
        }

        if (job.added > 0) {
            user.setLastActiveAt(LocalDateTime.now());
            userRepository.save(user);
        }
    }


    private record Match(long id, String title, String posterPath, Integer runtime, String genres) {
    }

    /** Finds the TMDB movie for an imported entry, or null. */
    private Match match(ImportItem item) {
        try {
            Long id = item.tmdbId();
            if (id == null) id = search(item.title(), item.year(), item.anime());
            if (id == null && item.altTitle() != null) id = search(item.altTitle(), item.year(), item.anime());
            if (id == null) return null;

            JsonNode d = json.readTree(tmdb.getMovieDetails(id));
            List<String> genres = new ArrayList<>();
            d.path("genres").forEach(g -> genres.add(g.path("name").asString("")));
            int runtime = d.path("runtime").asInt(0);
            String poster = d.path("poster_path").asString(null);

            return new Match(id, d.path("title").asString(item.title()), poster,
                    runtime > 0 ? runtime : null, genres.isEmpty() ? null : String.join(", ", genres));
        } catch (Exception e) {
            LOG.debug("Could not match {}: {}", item.title(), e.toString());
            return null;
        }
    }

    /**
     * TMDB search. With a year, the release year has to match (give or take one, since
     * festival and release dates differ). Without one, we only accept an exact title match,
     * except for anime: MAL uses romaji titles ("Kimi no Na wa.") that TMDB finds through its
     * alternative titles, so there we take the top hit if it's a Japanese animated film.
     */
    private Long search(String title, Integer year, boolean anime) throws Exception {
        if (year != null) {
            for (int y : new int[]{year, year - 1, year + 1}) {
                JsonNode results = json.readTree(tmdb.searchMovies(title, y)).path("results");
                if (results.size() > 0) {
                    JsonNode best = results.get(0);
                    for (JsonNode r : results) {   // prefer an exact title match within that year
                        if (sameTitle(r, title)) {
                            best = r;
                            break;
                        }
                    }
                    return best.path("id").asLong();
                }
            }
            return null;
        }

        JsonNode results = json.readTree(tmdb.searchMovies(title)).path("results");
        for (JsonNode r : results) {
            if (sameTitle(r, title)) return r.path("id").asLong();
        }
        if (anime && results.size() > 0) {
            JsonNode top = results.get(0);
            boolean animated = false;
            for (JsonNode g : top.path("genre_ids")) animated |= g.asInt() == 16;
            if (animated && "ja".equals(top.path("original_language").asString(""))) {
                return top.path("id").asLong();
            }
        }
        return null;
    }

    private static boolean sameTitle(JsonNode r, String title) {
        String want = normalise(title);
        return normalise(r.path("title").asString("")).equals(want)
                || normalise(r.path("original_title").asString("")).equals(want);
    }

    private static String normalise(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
    }


    private void save(User user, ImportItem item, Match m) {
        MovieList entry = new MovieList(user, m.id, m.title, m.posterPath);
        entry.setStatus(item.status());
        entry.setRuntimeMinutes(m.runtime);
        entry.setGenres(m.genres);

        LocalDateTime when = item.when() != null ? item.when() : LocalDateTime.now();
        entry.setAddedAt(when);
        entry.setUpdatedAt(when);

        boolean canReview = item.status() != WatchStatus.PLAN_TO_WATCH;
        if (canReview && (item.score() != null || item.review() != null)) {
            // The pile (liked / mixed / didn't like) comes from the score. Without a score we
            // don't guess: the review still shows on the profile, and they can pick a pile later.
            entry.setVerdict(Verdict.fromScore(item.score()));
            String review = item.review();
            if (review != null && review.length() > 1000) review = review.substring(0, 997) + "...";
            entry.setReview(review);
        }
        movieListRepository.save(entry);

        if (canReview && item.score() != null) {
            Rating rating = ratingRepository.findByUserIdAndMovieId(user.getId(), m.id)
                    .orElseGet(() -> new Rating(user, m.id, item.score()));
            rating.setScore(item.score());
            rating.setRatedAt(when);
            ratingRepository.save(rating);
        }
    }
}
