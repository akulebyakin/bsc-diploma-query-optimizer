package io.github.akulebyakin.qopt.platform.project;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.akulebyakin.qopt.platform.web.ServerPages;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.web.ShellFactory;

import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * SCR-02 Projects and SCR-03 Register project (UX specification 5.3, 5.10; US7.1). The access key is rendered once,
 * in the response of the registration, with {@code Cache-Control: no-store}; it is never stored, logged or shown again
 * (ADR 0007).
 */
@Controller
@ServerPages
class ProjectPageController {

    private final ProjectService projects;
    private final MessageSource messages;

    ProjectPageController(ProjectService projects, MessageSource messages) {
        this.projects = projects;
        this.messages = messages;
    }

    private String msg(String id, Object... args) {
        return messages.getMessage("msg." + id, args, Locale.ENGLISH);
    }

    private static boolean admin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMINISTRATOR".equals(a.getAuthority()));
    }

    private void page(Authentication auth, Model model) {
        model.addAttribute("rows", projects.overview());
        model.addAttribute("admin", admin(auth));
        model.addAttribute("maxName", ProjectService.MAX_NAME_LENGTH);
    }

    @GetMapping("/projects")
    String list(Authentication auth, Model model) {
        page(auth, model);
        return "projects";
    }

    /** Project switcher: remembers the chosen project for this session and opens the project's home. */
    @GetMapping("/projects/{id}/select")
    String select(@PathVariable long id, HttpSession session) {
        if (projects.list().stream().anyMatch(p -> p.id() == id)) {
            session.setAttribute(ShellFactory.CURRENT_PROJECT, id);
        }
        return "redirect:/";
    }

    @PostMapping("/projects")
    String register(@RequestParam(name = "name", required = false) String name, Authentication auth, Model model,
                    HttpServletRequest request, HttpServletResponse response) {
        String trimmed = name == null ? "" : name.strip();
        String error = trimmed.isEmpty() ? msg("V-04")
                : trimmed.length() > ProjectService.MAX_NAME_LENGTH ? msg("V-05", trimmed.length()) : null;
        if (error == null) {
            try {
                Long userId = auth.getPrincipal() instanceof PlatformUser u ? u.id() : null;
                RegisteredProject registered = projects.register(trimmed, userId);
                response.setHeader("Cache-Control", "no-store");
                model.addAttribute("registered", registered);
                model.addAttribute("collectorUrl",
                        ServletUriComponentsBuilder.fromContextPath(request).build().toUriString());
                page(auth, model);
                return "projects";
            } catch (DuplicateProjectNameException e) {
                error = msg("ERR-03", trimmed);
                response.setStatus(HttpStatus.CONFLICT.value());
            }
        } else {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
        }
        model.addAttribute("nameError", error);
        model.addAttribute("name", name);
        page(auth, model);
        return "projects";
    }
}
