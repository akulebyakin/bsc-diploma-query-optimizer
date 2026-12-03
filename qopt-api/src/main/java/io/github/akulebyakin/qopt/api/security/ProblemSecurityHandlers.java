package io.github.akulebyakin.qopt.api.security;

import java.net.URI;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Refusals of the security filter chains as Problem Details (ADR 0021): 401 {@code UNAUTHENTICATED} without a valid
 * sign-in or token, 403 {@code ACCOUNT_DEACTIVATED} for a valid token of a deactivated account, 403 {@code FORBIDDEN}
 * when the signed-in user lacks the right or a state-changing request has no valid CSRF token. These responses are written before Spring
 * MVC runs, so they cannot use {@code ApiExceptionHandler}; both share {@link ProblemFactory}.
 */
@Component
public class ProblemSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ProblemFactory problems;
    private final JsonMapper json;

    public ProblemSecurityHandlers(ProblemFactory problems, JsonMapper json) {
        this.problems = problems;
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        ErrorCode code = authException instanceof AccountRefusedException refused
                ? refused.code() : ErrorCode.UNAUTHENTICATED;
        write(response, problems.create(code, null));
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        write(response, problems.create(ErrorCode.FORBIDDEN, null));
    }

    private void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        URI type = problem.getType();
        if (type != null) {
            body.put("type", type.toString());
        }
        body.put("title", problem.getTitle());
        body.put("status", problem.getStatus());
        Map<String, Object> properties = problem.getProperties();
        if (properties != null) {
            body.putAll(properties);
        }
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), body);
    }
}
