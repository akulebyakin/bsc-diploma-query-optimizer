package io.github.akulebyakin.qopt.platform.web;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;

import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Project settings: SCR-04 Connection (UX specification 5.4) and SCR-12 Database copies (5.10, ADR 0010).
 * Creating a new key needs Administrator, adding a database copy needs DBA (section 3.3); both are checked here.
 */
@Controller
@ServerPages
class ProjectSettingsController {

    /** After this long without data the status card shows the checklist I-04. */
    static final Duration HELP_AFTER = Duration.ofSeconds(60);

    private final ProjectService projects;
    private final SnapshotService snapshots;
    private final MessageSource messages;
    private final Labels labels;

    ProjectSettingsController(ProjectService projects, SnapshotService snapshots, MessageSource messages,
                              Labels labels) {
        this.labels = labels;
        this.projects = projects;
        this.snapshots = snapshots;
        this.messages = messages;
    }

    private String msg(String id, Object... args) {
        return messages.getMessage("msg." + id, args, Locale.ENGLISH);
    }

    private static boolean has(Authentication auth, String role) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
    }

    private Project project(long projectId, HttpSession session) {
        Project p = projects.find(projectId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (session != null) {
            session.setAttribute(ShellFactory.CURRENT_PROJECT, projectId);
        }
        return p;
    }

    // ------------------------------------------------------------------ SCR-04 Connection

    private void connection(Project p, HttpServletRequest request, Authentication auth, Model model) {
        model.addAttribute("project", p);
        model.addAttribute("projectId", p.id());
        model.addAttribute("tab", "connection");
        model.addAttribute("key", projects.keyInfo(p.id()).orElse(null));
        model.addAttribute("admin", has(auth, "ADMINISTRATOR"));
        model.addAttribute("collectorUrl", ServletUriComponentsBuilder.fromContextPath(request).build().toUriString());
        model.addAttribute("since", Instant.now().toEpochMilli());
        status(p, Instant.now().toEpochMilli(), model);
    }

    private void status(Project p, long since, Model model) {
        ProjectService.Arrival arrival = projects.arrival(p.id());
        model.addAttribute("arrival", arrival);
        model.addAttribute("received", arrival.statements() > 0);
        model.addAttribute("waitedLong",
                Duration.between(Instant.ofEpochMilli(since), Instant.now()).compareTo(HELP_AFTER) >= 0);
        model.addAttribute("since", since);
        model.addAttribute("statusUrl", "/projects/" + p.id() + "/settings/connection/status?since=" + since);
    }

    @GetMapping("/projects/{projectId}/settings/connection")
    String connectionPage(@PathVariable long projectId, HttpServletRequest request, HttpSession session,
                          Authentication auth, Model model) {
        connection(project(projectId, session), request, auth, model);
        return "settings-connection";
    }

    /** Status card, asked by htmx every 5 seconds until the first statements arrive. */
    @GetMapping("/projects/{projectId}/settings/connection/status")
    String connectionStatus(@PathVariable long projectId, @RequestParam long since, Model model) {
        Project p = project(projectId, null);
        model.addAttribute("project", p);
        model.addAttribute("projectId", projectId);
        status(p, since, model);
        return "settings-connection :: status";
    }

    /** "Create new key" (C-02): the old key stops working at once; the new key is shown once (SCR-03 key state). */
    @PostMapping("/projects/{projectId}/settings/connection/key")
    String newKey(@PathVariable long projectId, HttpServletRequest request, HttpServletResponse response,
                  HttpSession session, Authentication auth, Model model) {
        if (!has(auth, "ADMINISTRATOR")) {
            throw new AccessDeniedException("creating a key needs Administrator");
        }
        Project p = project(projectId, session);
        String token = projects.replaceToken(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        response.setHeader("Cache-Control", "no-store");
        connection(p, request, auth, model);
        model.addAttribute("newToken", token);
        return "settings-connection";
    }

    // ------------------------------------------------------------------ SCR-12 Database copies

    private void copies(Project p, Authentication auth, Model model) {
        model.addAttribute("project", p);
        model.addAttribute("projectId", p.id());
        model.addAttribute("tab", "copies");
        model.addAttribute("copies", snapshots.list(p.id()));
        model.addAttribute("dba", has(auth, "DBA"));
        model.addAttribute("configured", snapshots.folder().isPresent());
    }

    @GetMapping("/projects/{projectId}/settings/database-copies")
    String copiesPage(@PathVariable long projectId, HttpSession session, Authentication auth, Model model) {
        copies(project(projectId, session), auth, model);
        return "settings-copies";
    }

    @PostMapping("/projects/{projectId}/settings/database-copies")
    String addCopy(@PathVariable long projectId, @RequestParam(name = "fileName", required = false) String fileName,
                   HttpSession session, Authentication auth, HttpServletResponse response, Model model,
                   RedirectAttributes flash) {
        if (!has(auth, "DBA")) {
            throw new AccessDeniedException("adding a database copy needs DBA");
        }
        Project p = project(projectId, session);
        try {
            Long userId = auth.getPrincipal() instanceof PlatformUser u ? u.id() : null;
            snapshots.add(projectId, fileName, userId);
            return "redirect:/projects/" + projectId + "/settings/database-copies";
        } catch (SnapshotService.Rejected e) {
            Object[] args = e.args();
            if ("ERR-14".equals(e.messageId()) && args.length == 2 && args[1] instanceof Instant at) {
                args = new Object[] {args[0], labels.date(at)};
            }
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            copies(p, auth, model);
            model.addAttribute("fileError", msg(e.messageId(), args));
            model.addAttribute("fileName", fileName);
            return "settings-copies";
        }
    }
}
