package io.github.akulebyakin.qopt.platform.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * Sends a guest to SCR-01. When the browser still sent a session that has expired, the page shows I-02 ("Your
 * session has ended..."); the original request is saved by Spring Security, so the user returns to it after
 * signing in. htmx requests get 401 with {@code HX-Redirect}, because a redirect inside an htmx swap would put the
 * sign-in page into a part of the current page.
 */
class WebAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final String loginPage;

    WebAuthenticationEntryPoint(String loginPage) {
        this.loginPage = loginPage;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        boolean expired = request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid();
        String target = request.getContextPath() + loginPage + (expired ? "?expired" : "");
        if (request.getHeader("HX-Request") != null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader("HX-Redirect", request.getContextPath() + loginPage + "?expired");
            return;
        }
        response.sendRedirect(target);
    }
}
