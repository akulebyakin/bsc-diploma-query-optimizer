package io.github.akulebyakin.qopt.platform.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.akulebyakin.qopt.platform.web.ErrorPageRenderer;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

/**
 * 403 for signed-in users is the SCR-14 page "Access denied" (ERR-17), rendered here directly so that the page is the
 * same in the servlet container and in MockMvc tests. A missing or stale CSRF token of a guest (for example the
 * sign-in form left open until the session ended) sends the guest back to SCR-01 with I-02 instead.
 */
class WebAccessDeniedHandler implements AccessDeniedHandler {

    private final ErrorPageRenderer errorPages;
    private final String loginPage;

    WebAccessDeniedHandler(ErrorPageRenderer errorPages, String loginPage) {
        this.errorPages = errorPages;
        this.loginPage = loginPage;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean guest = auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated();
        if (ex instanceof CsrfException && guest) {
            response.sendRedirect(request.getContextPath() + loginPage + "?expired");
            return;
        }
        errorPages.render(request, response, HttpServletResponse.SC_FORBIDDEN, null);
    }
}
