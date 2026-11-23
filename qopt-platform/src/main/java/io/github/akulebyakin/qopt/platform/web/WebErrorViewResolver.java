package io.github.akulebyakin.qopt.platform.web;

import java.util.Map;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.webmvc.autoconfigure.error.ErrorViewResolver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.ModelAndView;

/** Errors that reach the servlet container's error dispatch (for example from a filter) use the same SCR-14 pages. */
@Component
public class WebErrorViewResolver implements ErrorViewResolver {

    private final ErrorPageRenderer pages;

    WebErrorViewResolver(ErrorPageRenderer pages) {
        this.pages = pages;
    }

    @Override
    public ModelAndView resolveErrorView(HttpServletRequest request, HttpStatus status, Map<String, Object> model) {
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (uri != null && uri.toString().startsWith(request.getContextPath() + "/api/")) {
            return null;
        }
        Throwable cause = (Throwable) request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
        return new ModelAndView(ErrorPageRenderer.viewName(request, status.value()),
                pages.model(request, status.value(), cause), status);
    }
}
