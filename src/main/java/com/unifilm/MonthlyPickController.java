package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;

/**
 * The film club's monthly pick: members vote for the movie they want screened.
 */
@RestController
@RequestMapping("/api/monthly-pick")
public class MonthlyPickController {

    private final MonthlyVoteRepository voteRepository;
    private final UserRepository userRepository;

    public MonthlyPickController(MonthlyVoteRepository voteRepository, UserRepository userRepository) {
        this.voteRepository = voteRepository;
        this.userRepository = userRepository;
    }


    /** Standings for this month, plus what the current user voted for. */
    @GetMapping
    public Map<String, Object> standings(HttpSession session) {

        YearMonth month = YearMonth.now();
        List<MonthlyVote> votes = voteRepository.findByMonth(month.toString());

        // Count votes per movie. Ties go to the movie that got its first vote earlier.
        Map<Long, Tally> tallies = new LinkedHashMap<>();
        votes.stream()
                .sorted(Comparator.comparing(MonthlyVote::getVotedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(v -> tallies.computeIfAbsent(v.getMovieId(), id -> new Tally(v)).votes++);

        List<Map<String, Object>> top = tallies.values().stream()
                .sorted(Comparator.comparingInt((Tally t) -> t.votes).reversed())
                .limit(3)
                .map(Tally::toMap)
                .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("month", month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        out.put("daysLeft", month.lengthOfMonth() - LocalDate.now().getDayOfMonth());
        out.put("totalVotes", votes.size());
        out.put("top", top);
        out.put("loggedIn", false);
        out.put("myVote", null);

        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me != null) {
            out.put("loggedIn", true);
            voteRepository.findByUserIdAndMonth(me.getId(), month.toString()).ifPresent(v -> {
                Map<String, Object> mine = new LinkedHashMap<>();
                mine.put("movieId", v.getMovieId());
                mine.put("title", v.getTitle());
                out.put("myVote", mine);
            });
        }
        return out;
    }


    /** Cast or change your vote for this month. */
    @PostMapping("/vote")
    public ResponseEntity<String> vote(
            @RequestParam Long movieId,
            @RequestParam String title,
            @RequestParam(required = false) String posterPath,
            HttpSession session
    ) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(401).body("login");
        }
        if (title.isBlank() || title.length() > 255) {
            return ResponseEntity.badRequest().body("bad title");
        }

        String month = YearMonth.now().toString();
        MonthlyVote vote = voteRepository.findByUserIdAndMonth(me.getId(), month)
                .orElseGet(() -> new MonthlyVote(me, month));

        vote.setMovieId(movieId);
        vote.setTitle(title.trim());
        vote.setPosterPath(posterPath == null || posterPath.isBlank() ? null : posterPath);
        vote.setVotedAt(LocalDateTime.now());
        voteRepository.save(vote);

        return ResponseEntity.ok("voted");
    }


    /** Take your vote back. */
    @PostMapping("/unvote")
    public ResponseEntity<String> unvote(HttpSession session) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(401).body("login");
        }
        voteRepository.findByUserIdAndMonth(me.getId(), YearMonth.now().toString())
                .ifPresent(voteRepository::delete);
        return ResponseEntity.ok("removed");
    }


    private static final class Tally {
        final Long movieId;
        final String title;
        final String posterPath;
        int votes;

        Tally(MonthlyVote first) {
            this.movieId = first.getMovieId();
            this.title = first.getTitle();
            this.posterPath = first.getPosterPath();
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("movieId", movieId);
            m.put("title", title);
            m.put("posterPath", posterPath);
            m.put("votes", votes);
            return m;
        }
    }
}
