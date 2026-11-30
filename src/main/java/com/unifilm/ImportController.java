package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/**
 * "Bring your list" page: import from Letterboxd or MyAnimeList.
 */
@Controller
public class ImportController {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_-]{2,32}$");
    private static final int MAL_PAGE = 300;      // MAL hands out the list 300 entries at a time
    private static final int MAL_MAX_PAGES = 20;

    private final ImportService importService;
    private final UserRepository userRepository;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public ImportController(ImportService importService, UserRepository userRepository) {
        this.importService = importService;
        this.userRepository = userRepository;
    }


    @GetMapping("/import")
    public String importPage(HttpSession session) {
        return me(session) == null ? "redirect:/login" : "import";
    }


    /* ---------- LETTERBOXD ---------- */

    @PostMapping("/api/import/letterboxd/file")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> letterboxdFile(@RequestParam("file") MultipartFile file, HttpSession session)
            throws Exception {
        User me = me(session);
        if (me == null) return login();
        if (file.isEmpty()) return bad("Pick your Letterboxd export file first.");

        String name = file.getOriginalFilename();
        byte[] bytes = file.getBytes();
        return started(importService.start(me, "Letterboxd",
                () -> ListImportParsers.letterboxdExport(name, bytes)));
    }

    @PostMapping("/api/import/letterboxd/user")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> letterboxdUser(@RequestParam String username, HttpSession session) {
        User me = me(session);
        if (me == null) return login();
        String user = username.trim().replaceFirst("^@", "");
        if (!USERNAME.matcher(user).matches()) return bad("That doesn't look like a Letterboxd username.");

        return started(importService.start(me, "Letterboxd", () -> {
            HttpResponse<String> res = fetch("https://letterboxd.com/" + user + "/rss/");
            if (res.statusCode() == 404) {
                throw new IllegalArgumentException("Letterboxd doesn't know a user called \"" + user + "\".");
            }
            if (res.statusCode() != 200 || !res.body().contains("<rss")) {
                throw new IllegalArgumentException("Letterboxd didn't let us read that profile right now. Try the export file instead.");
            }
            return ListImportParsers.letterboxdRss(res.body());
        }));
    }


    /* ---------- MYANIMELIST ---------- */

    @PostMapping("/api/import/mal/file")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> malFile(@RequestParam("file") MultipartFile file, HttpSession session)
            throws Exception {
        User me = me(session);
        if (me == null) return login();
        if (file.isEmpty()) return bad("Pick your MyAnimeList export file first.");

        byte[] bytes = file.getBytes();
        return started(importService.start(me, "MyAnimeList", () -> ListImportParsers.malExport(bytes)));
    }

    @PostMapping("/api/import/mal/user")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> malUser(@RequestParam String username, HttpSession session) {
        User me = me(session);
        if (me == null) return login();
        String user = username.trim();
        if (!USERNAME.matcher(user).matches()) return bad("That doesn't look like a MyAnimeList username.");

        return started(importService.start(me, "MyAnimeList", () -> {
            List<JsonNode> pages = new ArrayList<>();
            for (int page = 0; page < MAL_MAX_PAGES; page++) {
                HttpResponse<String> res = fetch("https://myanimelist.net/animelist/" + user
                        + "/load.json?status=7&offset=" + page * MAL_PAGE);
                if (res.statusCode() == 400 || res.statusCode() == 404) {
                    throw new IllegalArgumentException("MyAnimeList doesn't know \"" + user
                            + "\", or their list is private. A private list can still be imported with the export file.");
                }
                if (res.statusCode() == 401 || res.statusCode() == 403) {
                    throw new IllegalArgumentException("That MyAnimeList list is private. Use the export file instead.");
                }
                if (res.statusCode() != 200) {
                    throw new IllegalArgumentException("MyAnimeList isn't answering right now. Try again in a bit.");
                }
                JsonNode entries = json.readTree(res.body());
                if (!entries.isArray() || entries.isEmpty()) break;
                pages.add(entries);
                if (entries.size() < MAL_PAGE) break;
                Thread.sleep(400);   // be polite between pages
            }
            return ListImportParsers.malJson(pages);
        }));
    }


    /* ---------- PROGRESS ---------- */

    @GetMapping("/api/import/jobs/{id}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> progress(@PathVariable String id, HttpSession session) {
        User me = me(session);
        if (me == null) return login();
        ImportService.Job j = importService.job(id, me.getId());
        if (j == null) return ResponseEntity.notFound().build();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("source", j.source);
        out.put("state", j.state);
        out.put("message", j.message);
        out.put("total", j.total);
        out.put("done", j.done);
        out.put("added", j.added);
        out.put("alreadyOnList", j.alreadyOnList);
        out.put("skippedNotMovies", j.skippedNotMovies);
        synchronized (j.notFound) {
            out.put("notFound", new ArrayList<>(j.notFound));
        }
        out.put("profileUrl", "/u/" + me.getUsername() + "#list");
        return ResponseEntity.ok(out);
    }


    /* ---------- helpers ---------- */

    private HttpResponse<String> fetch(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "UniFilm list import (student project)")
                .header("Accept", "application/json, application/rss+xml, text/xml, */*")
                .GET()
                .build();
        Exception last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return http.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (java.io.IOException e) {
                last = e;
                Thread.sleep(500L * attempt);
            }
        }
        throw last;
    }

    private User me(HttpSession session) {
        return CurrentUserAdvice.findCurrentUser(session, userRepository);
    }

    private static ResponseEntity<Map<String, Object>> started(ImportService.Job job) {
        return ResponseEntity.ok(Map.of("jobId", job.id));
    }

    private static ResponseEntity<Map<String, Object>> bad(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    private static ResponseEntity<Map<String, Object>> login() {
        return ResponseEntity.status(401).body(Map.of("error", "Log in first."));
    }
}
