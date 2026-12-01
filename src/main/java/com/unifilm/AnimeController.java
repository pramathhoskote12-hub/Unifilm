package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Anime series via the MyAnimeList API: the /anime page (search + my anime list)
 * and the JSON endpoints it calls.
 */
@Controller
public class AnimeController {

    private final MalService mal;
    private final UserRepository userRepository;
    private final AnimeEntryRepository animeLists;

    public AnimeController(MalService mal, UserRepository userRepository, AnimeEntryRepository animeLists) {
        this.mal = mal;
        this.userRepository = userRepository;
        this.animeLists = animeLists;
    }

    @GetMapping("/anime")
    public String animePage(HttpSession session, Model model) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        model.addAttribute("malReady", mal.isConfigured());
        model.addAttribute("statuses", WatchStatus.values());
        model.addAttribute("myAnime", me == null ? List.of() : sorted(animeLists.findByUserId(me.getId())));
        return "anime";
    }

    @GetMapping("/api/anime/search")
    @ResponseBody
    public Map<String, Object> search(@RequestParam("q") String query, HttpSession session) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        Map<Long, AnimeEntry> mine = new HashMap<>();
        if (me != null) animeLists.findByUserId(me.getId()).forEach(a -> mine.put(a.getMalId(), a));

        List<Map<String, Object>> results = new ArrayList<>();
        for (MalService.Anime a : mal.search(query, 20)) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", a.id());
            r.put("title", a.title());
            r.put("english", a.englishTitle());
            r.put("image", a.imageUrl());
            r.put("type", MalService.mediaTypeLabel(a.mediaType()));
            r.put("episodes", a.episodes());
            r.put("year", a.year());
            r.put("mean", a.mean());
            r.put("genres", a.genres());
            AnimeEntry e = mine.get(a.id());
            r.put("myStatus", e == null ? null : e.getStatus().name());
            r.put("myScore", e == null ? null : e.getScore());
            results.add(r);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("results", results);
        out.put("loggedIn", me != null);
        return out;
    }

    /** Add a series to my list, or change its status / score / favourite. */
    @PostMapping("/api/anime/save")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> save(
            @RequestParam long malId,
            @RequestParam(required = false) WatchStatus status,
            @RequestParam(required = false) Integer score,
            @RequestParam(required = false) Boolean favorite,
            HttpSession session
    ) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Log in to keep a list."));
        }

        AnimeEntry entry = animeLists.findByUserIdAndMalId(me.getId(), malId).orElse(null);
        boolean added = entry == null;
        if (added) {
            // Title, picture etc. come from MAL itself, not from the browser.
            MalService.Anime a = mal.details(malId).orElse(null);
            if (a == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "MyAnimeList doesn't know that anime."));
            }
            entry = new AnimeEntry(me, malId);
            entry.setTitle(cut(a.title(), 255));
            entry.setEnglishTitle(cut(a.englishTitle(), 255));
            entry.setImageUrl(cut(a.imageUrl(), 500));
            entry.setMediaType(a.mediaType());
            entry.setEpisodes(a.episodes());
            entry.setStartYear(a.year());
            entry.setGenres(cut(String.join(", ", a.genres()), 500));
        }

        if (status != null) entry.setStatus(status);
        if (favorite != null) entry.setFavorite(favorite);
        if (score != null) entry.setScore(score >= 1 && score <= 10 ? score : null);
        // Nobody can score what they haven't started.
        if (entry.getStatus() == WatchStatus.PLAN_TO_WATCH) entry.setScore(null);

        entry.setUpdatedAt(LocalDateTime.now());
        animeLists.save(entry);
        me.setLastActiveAt(LocalDateTime.now());
        userRepository.save(me);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("result", added ? "added" : "updated");
        out.put("status", entry.getStatus().name());
        out.put("score", entry.getScore());
        return ResponseEntity.ok(out);
    }

    @PostMapping("/api/anime/remove")
    @ResponseBody
    public ResponseEntity<Map<String, String>> remove(@RequestParam long malId, HttpSession session) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Log in first."));
        }
        animeLists.findByUserIdAndMalId(me.getId(), malId).ifPresent(animeLists::delete);
        return ResponseEntity.ok(Map.of("result", "removed"));
    }

    static List<AnimeEntry> sorted(List<AnimeEntry> list) {
        return list.stream()
                .sorted(Comparator.comparing(AnimeEntry::getUpdatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private static String cut(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }
}
