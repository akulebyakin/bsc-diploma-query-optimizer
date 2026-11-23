package io.github.akulebyakin.qopt.platform;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class HomeController {

    /** Home of a signed-in user: SCR-02 Projects until the Problems page (SCR-05, issue #60) exists. */
    @GetMapping("/")
    String home() {
        return "redirect:/projects";
    }
}
