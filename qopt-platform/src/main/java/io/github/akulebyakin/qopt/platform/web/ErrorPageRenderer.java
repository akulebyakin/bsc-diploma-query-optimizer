package io.github.akulebyakin.qopt.platform.web;

import java.io.IOException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.View;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;

/**
 * SCR-14 system pages (UX specification 5.10, NFR5): 403 Access denied (ERR-17), 404 Not found (ERR-18) and
 * 500 Something went wrong (ERR-19). A 500 page shows a short reference that is also written to the log with the
 * exception, so an administrator can find the cause; the page never shows a stack trace. htmx requests get only the
 * error banner (header {@code X-Qo-Error-Fragment}) so the page around it and the user's input stay.
 */
@Component
public class ErrorPageRenderer {

    private static final Logger log = LoggerFactory.getLogger(ErrorPageRenderer.class);

    private final ThymeleafViewResolver views;
    private final ShellFactory shells;

    public ErrorPageRenderer(ThymeleafViewResolver views, ShellFactory shells) {
        this.views = views;
        this.shells = shells;
    }

    /** Model and view name for an error page; for 5xx a reference is created and logged. */
    public Map<String, Object> model(HttpServletRequest request, int status, Throwable cause) {
        Map<String, Object> model = new HashMap<>();
        model.put("status", status);
        model.put("shell", shells.build(request));
        if (status >= 500) {
            String reference = newReference();
            model.put("reference", reference);
            log.error("Request {} {} failed; reference {}", request.getMethod(), request.getRequestURI(), reference, cause);
        }
        return model;
    }

    public static String viewName(HttpServletRequest request, int status) {
        if (request.getHeader("HX-Request") != null) {
            return "error/fragment";
        }
        if (status == 403 || status == 404) {
            return "error/" + status;
        }
        return "error/500";
    }

    public void render(HttpServletRequest request, HttpServletResponse response, int status, Throwable cause)
            throws IOException {
        try {
            View view = views.resolveViewName(viewName(request, status), Locale.ENGLISH);
            if (view == null) {
                throw new IllegalStateException("no view for status " + status);
            }
            response.setStatus(status);
            if (request.getHeader("HX-Request") != null) {
                response.setHeader("X-Qo-Error-Fragment", "true");
            }
            view.render(model(request, status, cause), request, response);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            log.error("Could not render the error page for status {}", status, e);
            response.sendError(status);
        }
    }

    static String newReference() {
        String hex = HexFormat.of().withUpperCase().toHexDigits(ThreadLocalRandom.current().nextInt());
        return hex.substring(0, 4) + "-" + hex.substring(4);
    }
}
