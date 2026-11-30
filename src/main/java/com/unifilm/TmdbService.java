package com.unifilm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Talks to The Movie Database (TMDB). Every method returns TMDB's JSON as-is,
 * so the browser can read it directly.
 *
 * Some networks (several Indian ISPs among them) randomly reset connections to
 * api.themoviedb.org, so requests are retried a few times and answers are cached.
 * On a normal server network the first try almost always works.
 */
@Service
public class TmdbService {

    private static final Logger LOG = LoggerFactory.getLogger(TmdbService.class);

    private static final int MAX_ATTEMPTS = 6;
    private static final long DETAILS_TTL_MS = 6 * 60 * 60 * 1000L;   // movie details barely change
    private static final long LIST_TTL_MS = 30 * 60 * 1000L;          // search + trending
    private static final int CACHE_SIZE = 500;

    @Value("${tmdb.api.token}")
    private String token;

    @Value("${tmdb.api.base-url}")
    private String baseUrl;

    private final RestTemplate restTemplate;

    // Small "least recently used" cache: URL -> answer.
    private final Map<String, Cached> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    private record Cached(String body, long expiresAt) {
    }

    public TmdbService() {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restTemplate = new RestTemplate(factory);
    }


    public String searchMovies(String query) {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/search/movie")
                .queryParam("query", query)
                .queryParam("language", "en-US")
                .queryParam("include_adult", false), LIST_TTL_MS);
    }


    /** Search with a page number (20 results per page). */
    public String searchMovies(String query, Integer year, int page) {
        UriComponentsBuilder uri = UriComponentsBuilder
                .fromUriString(baseUrl + "/search/movie")
                .queryParam("query", query)
                .queryParam("language", "en-US")
                .queryParam("include_adult", false)
                .queryParam("page", page);
        if (year != null) uri.queryParam("primary_release_year", year);
        return get(uri, LIST_TTL_MS);
    }


    /** Trailers, teasers and clips for a movie. */
    public String videos(long movieId) {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/movie/" + movieId + "/videos")
                .queryParam("language", "en-US"), DETAILS_TTL_MS);
    }


    /** TMDB's list of movie genres (id + name). */
    public String genres() {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/genre/movie/list")
                .queryParam("language", "en-US"), DETAILS_TTL_MS);
    }


    /**
     * Browse movies by filters. Any argument can be null.
     * sort is one of TMDB's sort_by values; the controller only lets known ones through.
     */
    public String discover(Integer genre, Integer yearFrom, Integer yearTo, Double minRating, String sort, int page) {
        UriComponentsBuilder uri = UriComponentsBuilder
                .fromUriString(baseUrl + "/discover/movie")
                .queryParam("language", "en-US")
                .queryParam("include_adult", false)
                .queryParam("sort_by", sort)
                .queryParam("page", page);
        if (genre != null) uri.queryParam("with_genres", genre);
        if (yearFrom != null) uri.queryParam("primary_release_date.gte", yearFrom + "-01-01");
        if (yearTo != null) uri.queryParam("primary_release_date.lte", yearTo + "-12-31");
        if (minRating != null) uri.queryParam("vote_average.gte", minRating);
        // Without this, "highest rated" is full of films with three votes, and
        // "newest" is full of announced films nobody has seen yet.
        int minVotes = sort.startsWith("vote_average") || minRating != null ? 200
                : sort.startsWith("primary_release_date.desc") ? 10 : 0;
        if (minVotes > 0) uri.queryParam("vote_count.gte", minVotes);
        if (sort.startsWith("primary_release_date.desc") && yearTo == null) {
            uri.queryParam("primary_release_date.lte", java.time.LocalDate.now().toString());
        }
        return get(uri, LIST_TTL_MS);
    }


    /** Search limited to one release year (used when importing lists). */
    public String searchMovies(String query, int year) {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/search/movie")
                .queryParam("query", query)
                .queryParam("primary_release_year", year)
                .queryParam("language", "en-US")
                .queryParam("include_adult", false), LIST_TTL_MS);
    }


    public String getMovieDetails(long movieId) {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/movie/" + movieId)
                .queryParam("language", "en-US"), DETAILS_TTL_MS);
    }


    /** Movies trending on TMDB this week. */
    public String trendingThisWeek() {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/trending/movie/week")
                .queryParam("language", "en-US"), LIST_TTL_MS);
    }


    /** Returns a cached answer if there is a fresh one, otherwise asks TMDB (with retries). */
    private String get(UriComponentsBuilder uri, long ttlMs) {

        String url = uri.build().toUriString();
        long now = System.currentTimeMillis();

        synchronized (cache) {
            Cached hit = cache.get(url);
            if (hit != null && hit.expiresAt() > now) {
                return hit.body();
            }
        }

        String body = fetchWithRetries(url);

        synchronized (cache) {
            cache.put(url, new Cached(body, now + ttlMs));
        }
        return body;
    }


    private String fetchWithRetries(String url) {

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        for (int attempt = 1; ; attempt++) {
            try {
                return restTemplate.exchange(url, HttpMethod.GET, entity, String.class).getBody();
            } catch (HttpClientErrorException e) {
                // 4xx (bad token, unknown movie): retrying won't help.
                throw e;
            } catch (RuntimeException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw e;
                }
                LOG.debug("TMDB attempt {} failed ({}), retrying", attempt, e.getMessage());
                try {
                    Thread.sleep(200L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
