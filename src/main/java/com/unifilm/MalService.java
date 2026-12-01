package com.unifilm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * Talks to the official MyAnimeList API (api.myanimelist.net/v2).
 *
 * Read-only lookups (search, details) only need the app's Client ID, sent in the
 * X-MAL-CLIENT-ID header. The ID comes from config (mal.client-id, i.e. the
 * MAL_CLIENT_ID environment variable or secrets.properties), never from code.
 */
@Service
public class MalService {

    private static final Logger LOG = LoggerFactory.getLogger(MalService.class);

    private static final String BASE = "https://api.myanimelist.net/v2";
    private static final String FIELDS =
            "id,title,main_picture,alternative_titles,start_season,media_type,num_episodes,mean,genres,status";
    private static final long TTL_MS = 30 * 60 * 1000L;
    private static final int CACHE_SIZE = 300;
    private static final String DOWN = "MyAnimeList isn't answering right now. Try again in a bit.";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Value("${mal.client-id:}")
    private String clientId;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private record Cached(JsonNode body, long expiresAt) {
    }

    // Small "least recently used" cache: path -> answer.
    private final Map<String, Cached> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    /** Thrown with a message that is safe to show to the user. */
    public static class MalException extends RuntimeException {
        public MalException(String message) {
            super(message);
        }
    }

    private static class NotFound extends RuntimeException {
    }

    public boolean isConfigured() {
        return clientId != null && !clientId.isBlank();
    }

    /** Up to `limit` anime matching the text. MAL wants at least 3 characters. */
    public List<Anime> search(String query, int limit) {
        String q = query == null ? "" : query.trim();
        if (q.length() < 3) return List.of();
        if (q.length() > 64) q = q.substring(0, 64);
        JsonNode root = get("/anime?q=" + URLEncoder.encode(q, StandardCharsets.UTF_8)
                + "&limit=" + Math.max(1, Math.min(limit, 30)) + "&fields=" + FIELDS);
        List<Anime> out = new ArrayList<>();
        for (JsonNode item : root.path("data")) {
            out.add(toAnime(item.path("node")));
        }
        return out;
    }

    /** One anime by its MAL id, or empty if MAL doesn't know it. */
    public Optional<Anime> details(long malId) {
        try {
            return Optional.of(toAnime(get("/anime/" + malId + "?fields=" + FIELDS)));
        } catch (NotFound e) {
            return Optional.empty();
        }
    }

    private JsonNode get(String path) {
        if (!isConfigured()) {
            throw new MalException("Anime search isn't set up yet: this site needs a MyAnimeList client ID.");
        }
        long now = System.currentTimeMillis();
        synchronized (cache) {
            Cached hit = cache.get(path);
            if (hit != null && hit.expiresAt() > now) return hit.body();
        }

        HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + path))
                .timeout(Duration.ofSeconds(10))
                .header("X-MAL-CLIENT-ID", clientId.trim())
                .header("Accept", "application/json")
                .GET().build();

        HttpResponse<String> res = null;
        for (int attempt = 1; res == null; attempt++) {
            try {
                res = http.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new MalException(DOWN);
            } catch (Exception e) {
                LOG.debug("MAL attempt {} failed: {}", attempt, e.getMessage());
                if (attempt >= 3) throw new MalException(DOWN);
            }
        }

        int code = res.statusCode();
        if (code == 404) throw new NotFound();
        if (code == 401 || code == 403) {
            LOG.warn("MyAnimeList rejected the client ID (HTTP {})", code);
            throw new MalException("MyAnimeList turned down this site's client ID. Check mal.client-id.");
        }
        if (code != 200) {
            LOG.warn("MyAnimeList answered HTTP {} for {}", code, path);
            throw new MalException(DOWN);
        }

        JsonNode body = JSON.readTree(res.body());
        synchronized (cache) {
            cache.put(path, new Cached(body, now + TTL_MS));
        }
        return body;
    }

    private static Anime toAnime(JsonNode n) {
        JsonNode pic = n.path("main_picture");
        String image = pic.path("large").asString(pic.path("medium").asString(""));
        String english = n.path("alternative_titles").path("en").asString("").trim();
        String title = n.path("title").asString("").trim();
        int year = n.path("start_season").path("year").asInt(0);
        int eps = n.path("num_episodes").asInt(0);
        double mean = n.path("mean").asDouble(0);
        List<String> genres = new ArrayList<>();
        for (JsonNode g : n.path("genres")) {
            String name = g.path("name").asString("");
            if (!name.isBlank()) genres.add(name);
        }
        return new Anime(
                n.path("id").asLong(),
                title,
                english.isEmpty() || english.equalsIgnoreCase(title) ? null : english,
                image.isEmpty() ? null : image,
                n.path("media_type").asString(""),
                eps == 0 ? null : eps,
                year == 0 ? null : year,
                mean == 0 ? null : mean,
                genres);
    }

    public static String mediaTypeLabel(String type) {
        if (type == null || type.isBlank()) return "";
        return switch (type) {
            case "tv" -> "TV";
            case "movie" -> "Movie";
            case "ova" -> "OVA";
            case "ona" -> "ONA";
            case "special" -> "Special";
            case "tv_special" -> "TV special";
            case "music" -> "Music";
            default -> type.substring(0, 1).toUpperCase() + type.substring(1).replace('_', ' ');
        };
    }

    /** What we keep from MAL's answer. */
    public record Anime(
            long id, String title, String englishTitle, String imageUrl, String mediaType,
            Integer episodes, Integer year, Double mean, List<String> genres
    ) {
    }
}
