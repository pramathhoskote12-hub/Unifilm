package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * The Friends page (requests, friends, picks from friends) and the small API the
 * "Add friend" buttons call.
 */
@Controller
public class FriendController {

    private final UserRepository userRepository;
    private final FriendService friendService;
    private final RecommendationService recommendations;

    public FriendController(UserRepository userRepository, FriendService friendService,
                            RecommendationService recommendations) {
        this.userRepository = userRepository;
        this.friendService = friendService;
        this.recommendations = recommendations;
    }

    @GetMapping("/friends")
    public String friendsPage(HttpSession session, Model model) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) return "redirect:/login";

        RecommendationService.Picks picks = recommendations.forUser(me, 12);
        model.addAttribute("incoming", friendService.incoming(me));
        model.addAttribute("outgoing", friendService.outgoing(me));
        model.addAttribute("friendMatches", picks.friends());
        model.addAttribute("moviePicks", picks.movies());
        model.addAttribute("animePicks", picks.anime());
        return "friends";
    }

    /**
     * action is one of:
     *   request - send a request (or accept theirs, if they already asked)
     *   accept  - accept their request
     *   decline - decline their request / cancel mine / unfriend
     */
    @PostMapping("/api/friends/{action}")
    @ResponseBody
    public ResponseEntity<Map<String, String>> act(
            @PathVariable String action,
            @RequestParam String username,
            HttpSession session
    ) {
        User me = CurrentUserAdvice.findCurrentUser(session, userRepository);
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Log in first."));
        }
        User other = userRepository.findByUsernameIgnoreCase(username.trim())
                .filter(u -> u.getPasswordHash() != null)
                .orElse(null);
        if (other == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Nobody here is called \"" + username.trim() + "\"."));
        }
        if (other.getId().equals(me.getId())) {
            return ResponseEntity.badRequest().body(Map.of("error", "That's you!", "state", FriendService.SELF));
        }

        String state = switch (action) {
            case "request" -> friendService.request(me, other);
            case "accept" -> friendService.accept(me, other);
            case "decline", "cancel", "remove" -> friendService.remove(me, other);
            default -> null;
        };
        if (state == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown action."));
        }
        return ResponseEntity.ok(Map.of("state", state, "username", other.getUsername()));
    }
}
