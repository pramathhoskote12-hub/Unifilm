package com.unifilm;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Talks to The Movie Database (TMDB). Every method returns TMDB's JSON as-is,
 * so the browser can read it directly.
 */
@Service
public class TmdbService {

    private static final int MAX_ATTEMPTS = 3;

    // Trending changes slowly, so keep it for 30 minutes instead of asking TMDB on every page load.
    private static final long TRENDING_CACHE_MS = 30 * 60 * 1000;

    @Value("${tmdb.api.token}")
    private String token;

    @Value("${tmdb.api.base-url}")
    private String baseUrl;

    private final RestTemplate restTemplate = new RestTemplate();

    private String trendingCache;
    private long trendingCachedAt;


    public String searchMovies(String query) {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/search/movie")
                .queryParam("query", query)
                .queryParam("language", "en-US")
                .queryParam("include_adult", false));
    }


    public String getMovieDetails(long movieId) {
        return get(UriComponentsBuilder
                .fromUriString(baseUrl + "/movie/" + movieId)
                .queryParam("language", "en-US"));
    }


    /** Movies trending on TMDB this week. */
    public synchronized String trendingThisWeek() {
        long now = System.currentTimeMillis();
        if (trendingCache == null || now - trendingCachedAt > TRENDING_CACHE_MS) {
            trendingCache = get(UriComponentsBuilder
                    .fromUriString(baseUrl + "/trending/movie/week")
                    .queryParam("language", "en-US"));
            trendingCachedAt = now;
        }
        return trendingCache;
    }


    /** Sends the request, trying again a couple of times if TMDB or the network hiccups. */
    private String get(UriComponentsBuilder uri) {

        String url = uri.build().toUriString();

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
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
