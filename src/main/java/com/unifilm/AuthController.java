package com.unifilm;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.regex.Pattern;

@Controller
public class AuthController {

    private static final Pattern EMAIL =
            Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Pattern USERNAME =
            Pattern.compile("^[A-Za-z0-9_.]{3,20}$");

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AuthController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }


    /* ---------- SIGN UP ---------- */

    @GetMapping("/signup")
    public String signupPage() {
        return "signup";
    }

    @PostMapping("/signup")
    public String signup(
            @RequestParam String username,
            @RequestParam String email,
            @RequestParam String password,
            @RequestParam String confirmPassword,
            HttpServletRequest request,
            Model model
    ) {
        username = username.trim();
        email = email.trim().toLowerCase();

        String error = null;

        if (!USERNAME.matcher(username).matches()) {
            error = "Username must be 3-20 characters: letters, numbers, _ or .";
        } else if (!EMAIL.matcher(email).matches()) {
            error = "Please enter a valid email address.";
        } else if (password.length() < 8) {
            error = "Password must be at least 8 characters.";
        } else if (!password.equals(confirmPassword)) {
            error = "Passwords do not match.";
        } else if (userRepository.existsByUsernameIgnoreCase(username)) {
            error = "That username is already taken.";
        } else if (userRepository.existsByEmailIgnoreCase(email)) {
            error = "An account with that email already exists.";
        }

        if (error != null) {
            model.addAttribute("error", error);
            model.addAttribute("username", username);
            model.addAttribute("email", email);
            return "signup";
        }

        User user = new User(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        userRepository.save(user);

        logIn(request, user);
        return "redirect:/";
    }


    /* ---------- LOG IN ---------- */

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @PostMapping("/login")
    public String login(
            @RequestParam String login,
            @RequestParam String password,
            HttpServletRequest request,
            Model model
    ) {
        // "login" can be either the email or the username.
        String id = login.trim();

        User user = (id.contains("@")
                        ? userRepository.findByEmailIgnoreCase(id)
                        : userRepository.findByUsernameIgnoreCase(id))
                .filter(u -> u.getPasswordHash() != null
                        && passwordEncoder.matches(password, u.getPasswordHash()))
                .orElse(null);

        if (user == null) {
            model.addAttribute("error", "Wrong username/email or password.");
            model.addAttribute("login", login);
            return "login";
        }

        logIn(request, user);
        return "redirect:/";
    }


    /* ---------- LOG OUT ---------- */

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/";
    }


    // Start a fresh session for the user (prevents session fixation).
    private void logIn(HttpServletRequest request, User user) {
        user.setLastActiveAt(java.time.LocalDateTime.now());
        userRepository.save(user);

        HttpSession old = request.getSession(false);
        if (old != null) {
            old.invalidate();
        }
        request.getSession(true)
                .setAttribute(CurrentUserAdvice.SESSION_USER_ID, user.getId());
    }
}
