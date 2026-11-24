package io.github.akulebyakin.qopt.platform.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;

import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * SCR-13 Users (UX specification 5.10, US7.2). Only administrators reach these addresses ({@code /admin/**} in
 * {@code SecurityConfig}); everyone else gets SCR-14 "Access denied" and does not see the sidebar item.
 */
@Controller
@ServerPages
class UsersController {

    /** Same rule as the sign-in form (V-02) and the {@code user_account.email} check. */
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final int MAX_EMAIL = 254;
    private static final int MAX_NAME = 200;

    private final UserAdminService users;
    private final MessageSource messages;

    UsersController(UserAdminService users, MessageSource messages) {
        this.users = users;
        this.messages = messages;
    }

    private String msg(String id, Object... args) {
        return messages.getMessage("msg." + id, args, Locale.ENGLISH);
    }

    private static long viewer(Authentication auth) {
        return auth.getPrincipal() instanceof PlatformUser u ? u.id() : 0;
    }

    private void page(Authentication auth, Model model) {
        model.addAttribute("users", users.list(viewer(auth)));
        model.addAttribute("allRoles", PlatformRole.values());
        model.addAttribute("minPassword", UserAdminService.MIN_PASSWORD_LENGTH);
    }

    @GetMapping("/admin/users")
    String list(Authentication auth, Model model) {
        page(auth, model);
        return "users";
    }

    private static List<PlatformRole> roles(List<String> codes) {
        List<PlatformRole> roles = new ArrayList<>();
        if (codes != null) {
            for (String c : codes) {
                for (PlatformRole r : PlatformRole.values()) {
                    if (r.name().equals(c) && !roles.contains(r)) {
                        roles.add(r);
                    }
                }
            }
        }
        return roles;
    }

    @PostMapping("/admin/users")
    String create(@RequestParam(required = false) String email, @RequestParam(required = false) String fullName,
                  @RequestParam(name = "roles", required = false) List<String> roleCodes,
                  @RequestParam(required = false) String password, Authentication auth,
                  HttpServletResponse response, Model model, RedirectAttributes flash) {
        String e = email == null ? "" : email.strip();
        String n = fullName == null ? "" : fullName.strip();
        List<PlatformRole> roles = roles(roleCodes);
        Map<String, String> errors = new LinkedHashMap<>();
        if (e.isEmpty()) {
            errors.put("email", msg("V-01"));
        } else if (e.length() > MAX_EMAIL || !EMAIL.matcher(e).matches()) {
            errors.put("email", msg("V-02"));
        }
        if (n.isEmpty() || n.length() > MAX_NAME) {
            errors.put("fullName", msg("V-13"));
        }
        if (roles.isEmpty()) {
            errors.put("roles", msg("V-14"));
        }
        if (password == null || password.length() < UserAdminService.MIN_PASSWORD_LENGTH) {
            errors.put("password", msg("V-15"));
        }
        if (errors.isEmpty()) {
            try {
                users.create(e, n, roles, password);
                return "redirect:/admin/users";
            } catch (UserAdminService.DuplicateEmailException ex) {
                errors.put("email", msg("ERR-16"));
            }
        }
        response.setStatus(errors.containsKey("email") && errors.get("email").equals(msg("ERR-16"))
                ? HttpStatus.CONFLICT.value() : HttpStatus.BAD_REQUEST.value());
        page(auth, model);
        model.addAttribute("dialog", "add");
        model.addAttribute("errors", errors);
        model.addAttribute("form", Map.of("email", email == null ? "" : email, "fullName",
                fullName == null ? "" : fullName, "roles", roles.stream().map(Enum::name).toList()));
        return "users";
    }

    @PostMapping("/admin/users/{id}/roles")
    String setRoles(@PathVariable long id, @RequestParam(name = "roles", required = false) List<String> roleCodes,
                    RedirectAttributes flash) {
        List<PlatformRole> roles = roles(roleCodes);
        if (roles.isEmpty()) {
            flash.addFlashAttribute("rolesError", msg("V-14"));
            flash.addFlashAttribute("rolesFor", id);
            return "redirect:/admin/users";
        }
        users.setRoles(id, roles);
        return "redirect:/admin/users";
    }

    @PostMapping("/admin/users/{id}/deactivate")
    String deactivate(@PathVariable long id, Authentication auth, RedirectAttributes flash) {
        try {
            users.setActive(id, false, viewer(auth));
        } catch (UserAdminService.SelfDeactivationException e) {
            flash.addFlashAttribute("pageError", msg("I-09"));
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/admin/users/{id}/activate")
    String activate(@PathVariable long id, Authentication auth) {
        users.setActive(id, true, viewer(auth));
        return "redirect:/admin/users";
    }
}
