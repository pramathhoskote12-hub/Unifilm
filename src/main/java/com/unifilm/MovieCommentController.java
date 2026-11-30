package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Posting and deleting comments in the three piles on a movie page.
 * Reading them happens in {@link HomeController#movieReviews}, together with list reviews.
 */
@RestController
public class MovieCommentController {

    // Stops someone from flooding a page: at most this many comments a minute.
    private static final int PER_MINUTE = 5;

    private final MovieCommentRepository comments;
    private final UserRepository userRepository;

    public MovieCommentController(MovieCommentRepository comments, UserRepository userRepository) {
        this.comments = comments;
        this.userRepository = userRepository;
    }

    @PostMapping("/api/movies/{movieId}/comments")
    public ResponseEntity<Map<String, Object>> post(
            @PathVariable long movieId,
            @RequestParam Verdict verdict,
            @RequestParam String text,
            HttpSession session
    ) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Log in to post."));
        }

        String clean = text.trim();
        if (clean.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Write something first."));
        }
        if (clean.length() > MovieComment.MAX_LENGTH) {
            return ResponseEntity.badRequest().body(Map.of("error", "That's over 1000 characters. Trim it a little?"));
        }
        if (comments.countByUserIdAndCreatedAtAfter(me.getId(), LocalDateTime.now().minusMinutes(1)) >= PER_MINUTE) {
            return ResponseEntity.status(429).body(Map.of("error", "Slow down a little. Try again in a minute."));
        }

        MovieComment saved = comments.save(new MovieComment(me, movieId, verdict, clean));
        me.setLastActiveAt(LocalDateTime.now());
        userRepository.save(me);

        return ResponseEntity.ok(Map.of("id", saved.getId()));
    }

    @PostMapping("/api/comments/{id}/delete")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable long id, HttpSession session) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Log in first."));
        }
        MovieComment c = comments.findById(id).orElse(null);
        if (c == null) {
            return ResponseEntity.notFound().build();
        }
        if (!c.getUser().getId().equals(me.getId())) {
            return ResponseEntity.status(403).body(Map.of("error", "You can only delete your own comments."));
        }
        comments.delete(c);
        return ResponseEntity.ok(Map.of("deleted", true));
    }
}
