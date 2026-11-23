package io.github.akulebyakin.qopt.platform.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Adds the app shell to the model of every page controller (sidebar, project switcher, account menu). */
@ControllerAdvice(annotations = org.springframework.stereotype.Controller.class)
class ShellAdvice {

    private final ShellFactory shells;

    ShellAdvice(ShellFactory shells) {
        this.shells = shells;
    }

    @ModelAttribute("shell")
    Shell shell(HttpServletRequest request) {
        if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            return null;
        }
        // htmx requests for a part of the page (HX-Target) render no sidebar, so they do not need the shell; a
        // database failure then reaches the page's own error state (ERR-11) instead of the 500 page
        if (request.getHeader("HX-Request") != null && request.getHeader("HX-Target") != null) {
            return null;
        }
        return shells.build(request);
    }
}
