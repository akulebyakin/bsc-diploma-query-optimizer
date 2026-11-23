package io.github.akulebyakin.qopt.platform.project;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.akulebyakin.qopt.platform.web.ShellFactory;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Admin page for project registration (US7.1). The token is rendered once in the POST response, never stored. */
@Controller
class ProjectPageController {

    private final ProjectService projects;

    ProjectPageController(ProjectService projects) {
        this.projects = projects;
    }

    @GetMapping("/projects")
    String list(Model model) {
        model.addAttribute("projects", projects.list());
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
    String register(@RequestParam("name") String name, Model model, HttpServletResponse response) {
        try {
            RegisteredProject registered = projects.register(name);
            model.addAttribute("registered", registered);
            response.setHeader("Cache-Control", "no-store");
        } catch (IllegalArgumentException | DuplicateProjectNameException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("name", name);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        }
        model.addAttribute("projects", projects.list());
        return "projects";
    }
}
