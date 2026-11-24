package io.github.akulebyakin.qopt.platform.web;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.context.MessageSource;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * SCR-01 Sign in (UX specification 5.2). The form posts to Spring Security's form login on {@code /login}; failures
 * come back as {@code ?error=<message ids>} (V-01, V-02, V-03, ERR-01, ERR-02), sign-out as {@code ?logout} (I-01)
 * and an expired session as {@code ?expired} (I-02).
 */
@Controller
@ServerPages
class LoginController {

    static final String EMAIL_ATTRIBUTE = "qopt.login.email";
    private static final List<String> KNOWN = List.of("V-01", "V-02", "V-03", "ERR-01", "ERR-02");

    /** Banner of SCR-01: tone and the message split into title and text (5.11). */
    record Banner(String tone, String title, String text) {
    }

    private final MessageSource messages;

    LoginController(MessageSource messages) {
        this.messages = messages;
    }

    private String msg(String key) {
        return messages.getMessage("msg." + key, null, Locale.ENGLISH);
    }

    private Banner banner(String tone, String id) {
        return id == null ? null : new Banner(tone, msg(id + ".title"), msg(id + ".text"));
    }

    @GetMapping("/login")
    String login(@RequestParam(name = "error", required = false) String errorParam,
                 @RequestParam(name = "logout", required = false) String logout,
                 @RequestParam(name = "expired", required = false) String expired,
                 HttpServletRequest request, Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            return "redirect:/";
        }
        List<String> codes = errorParam == null ? List.of()
                : Arrays.stream(errorParam.split(",")).map(String::strip).filter(KNOWN::contains).toList();
        String error = codes.contains("ERR-02") ? "ERR-02" : codes.contains("ERR-01") ? "ERR-01" : null;
        String info = !codes.isEmpty() ? null : logout != null ? "I-01" : expired != null ? "I-02" : null;
        model.addAttribute("banner", error != null ? banner("error", error) : banner("info", info));
        String emailCode = codes.contains("V-01") ? "V-01" : codes.contains("V-02") ? "V-02" : null;
        model.addAttribute("emailError", emailCode == null ? null : msg(emailCode));
        model.addAttribute("passwordError", codes.contains("V-03") ? msg("V-03") : null);
        HttpSession session = request.getSession(false);
        String email = "";
        if (session != null && session.getAttribute(EMAIL_ATTRIBUTE) instanceof String typed) {
            email = typed;
            session.removeAttribute(EMAIL_ATTRIBUTE);
        }
        model.addAttribute("email", email);
        return "login";
    }
}
