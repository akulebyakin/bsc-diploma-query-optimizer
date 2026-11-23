package io.github.akulebyakin.qopt.platform.web;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Builds the {@link Shell} for the signed-in user; {@code null} for guests (SCR-01 and system pages of guests). */
@Component
public class ShellFactory {

    /** Session attribute with the id of the project the user worked on last (the switcher keeps it). */
    public static final String CURRENT_PROJECT = "qopt.currentProjectId";

    private final ProjectService projects;

    public ShellFactory(ProjectService projects) {
        this.projects = projects;
    }

    public Shell build(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof PlatformUser user)) {
            return null;
        }
        List<Project> all = projects.list();
        HttpSession session = request.getSession(false);
        Object currentId = session == null ? null : session.getAttribute(CURRENT_PROJECT);
        Project current = all.stream()
                .filter(p -> currentId != null && currentId.equals(p.id()))
                .findFirst()
                .orElse(all.isEmpty() ? null : all.getFirst());
        List<String> roles = user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .toList();
        String roleLabels = roles.stream().map(ShellFactory::label).collect(Collectors.joining(", "));
        String masked = user.maskedName();
        String initials = masked.replaceAll("[^\\p{L}]", "");
        return new Shell(masked, initials.isEmpty() ? "?" : initials, roleLabels,
                roles.contains("ADMINISTRATOR"), all, current);
    }

    static String label(String role) {
        return switch (role) {
            case "DEVELOPER" -> "Developer";
            case "TECH_LEAD" -> "Tech lead";
            case "DBA" -> "DBA";
            case "ADMINISTRATOR" -> "Administrator";
            default -> role.toLowerCase(Locale.ROOT);
        };
    }
}
