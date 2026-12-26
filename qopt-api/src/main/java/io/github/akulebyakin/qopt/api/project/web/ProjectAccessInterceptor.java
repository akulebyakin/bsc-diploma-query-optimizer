package io.github.akulebyakin.qopt.api.project.web;

import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.NumberUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Checks before every controller method that the caller may open the project its path names (ADR 0073): one place for
 * all operations, so a new one is closed by default. A path variable that is neither a part of a project nor listed in
 * {@link #OTHER_VARIABLES} is refused. The order of errors stays 401, 403, 404: a caller whose role does not allow the
 * operation passes here and is refused by {@link Allowed}.
 */
@Component
public class ProjectAccessInterceptor implements HandlerInterceptor {

    /**
     * Path variables that do not name a part of a project. Conversations and keys belong to a user, and their services
     * check the project; {@code userId} is for administrators or follows a {@code projectId}, as {@code snapshotId},
     * {@code uploadId} and {@code fixId} do.
     */
    static final Set<String> OTHER_VARIABLES = Set.of("conversationId", "messageId", "keyId", "userId", "slotId",
            "snapshotId", "uploadId", "fixId");

    private final ProjectAccess access;

    public ProjectAccessInterceptor(ProjectAccess access) {
        this.access = access;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // the end of a stream is dispatched again; its request was checked when it came in
        if (request.getDispatcherType() == DispatcherType.ASYNC || !(handler instanceof HandlerMethod method)) {
            return true;
        }
        Allowed allowed = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), Allowed.class);
        if (allowed != null && !roleAllows(allowed)) {
            return true;
        }
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables) {
            variables.forEach((name, value) -> check(name.toString(), value.toString()));
        }
        return true;
    }

    private void check(String name, String value) {
        if (OTHER_VARIABLES.contains(name)) {
            return;
        }
        if (!ProjectAccess.variables().contains(name)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "no access rule for path variable " + name);
        }
        long id;
        try {
            // the conversion of Spring MVC's own path variables: what fails here never reaches the controller
            id = NumberUtils.parseNumber(value, Long.class);
        } catch (IllegalArgumentException e) {
            return;
        }
        access.require(name, id);
    }

    private static boolean roleAllows(Allowed allowed) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated() && allowed.value().allows(
                authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }
}
