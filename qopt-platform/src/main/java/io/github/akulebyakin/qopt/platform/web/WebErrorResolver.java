package io.github.akulebyakin.qopt.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Error pages of the web interface for exceptions raised while handling a page request: unknown address (404),
 * access denied inside a controller (403) and unexpected errors (500 with a logged reference). Requests under
 * {@code /api/} and Spring's own client errors (400, 405, ...) keep the default handling.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class WebErrorResolver implements HandlerExceptionResolver {

    private final ErrorPageRenderer pages;

    WebErrorResolver(ErrorPageRenderer pages) {
        this.pages = pages;
    }

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response, Object handler,
                                         Exception ex) {
        if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            return null;
        }
        int status;
        if (ex instanceof NoResourceFoundException || ex instanceof NoHandlerFoundException) {
            status = 404;
        } else if (ex instanceof AccessDeniedException) {
            status = 403;
        } else if (ex instanceof ResponseStatusException rse
                && (rse.getStatusCode().value() == 403 || rse.getStatusCode().value() == 404)) {
            status = rse.getStatusCode().value();
        } else if (ex instanceof ErrorResponse) {
            return null;
        } else {
            status = 500;
        }
        ModelAndView mav = new ModelAndView(ErrorPageRenderer.viewName(request, status),
                pages.model(request, status, status >= 500 ? ex : null));
        mav.setStatus(org.springframework.http.HttpStatusCode.valueOf(status));
        if (request.getHeader("HX-Request") != null) {
            response.setHeader("X-Qo-Error-Fragment", "true");
        }
        return mav;
    }
}
