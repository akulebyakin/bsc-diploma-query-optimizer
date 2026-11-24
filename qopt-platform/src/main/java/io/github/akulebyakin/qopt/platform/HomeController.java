package io.github.akulebyakin.qopt.platform;

import jakarta.servlet.http.HttpServletRequest;

import io.github.akulebyakin.qopt.platform.web.ServerPages;
import io.github.akulebyakin.qopt.platform.web.Shell;
import io.github.akulebyakin.qopt.platform.web.ShellFactory;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@ServerPages
class HomeController {

    private final ShellFactory shells;

    HomeController(ShellFactory shells) {
        this.shells = shells;
    }

    /** Home of a signed-in user: Problems (SCR-05) of the current project, or SCR-02 Projects when there is none. */
    @GetMapping("/")
    String home(HttpServletRequest request) {
        Shell shell = shells.build(request);
        return shell == null || shell.currentProject() == null ? "redirect:/projects"
                : "redirect:/projects/" + shell.currentProject().id() + "/problems";
    }
}
