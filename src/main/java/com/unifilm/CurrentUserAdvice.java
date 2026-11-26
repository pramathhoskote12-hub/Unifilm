package com.unifilm;

import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Makes the logged-in user available to every page as "currentUser".
 */
@ControllerAdvice
public class CurrentUserAdvice {

    public static final String SESSION_USER_ID = "userId";

    private final UserRepository userRepository;

    public CurrentUserAdvice(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @ModelAttribute("currentUser")
    public User currentUser(HttpSession session) {
        return findCurrentUser(session, userRepository);
    }

    public static User findCurrentUser(HttpSession session, UserRepository userRepository) {
        Object id = session.getAttribute(SESSION_USER_ID);
        if (id instanceof Long userId) {
            return userRepository.findById(userId).orElse(null);
        }
        return null;
    }
}
