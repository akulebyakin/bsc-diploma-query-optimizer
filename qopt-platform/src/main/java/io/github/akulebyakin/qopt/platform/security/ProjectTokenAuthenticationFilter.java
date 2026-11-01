package io.github.akulebyakin.qopt.platform.security;

import java.io.IOException;
import java.util.List;
import java.util.OptionalLong;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.protocol.Protocol;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates ingest requests by {@code Authorization: Bearer <project token>} (US7.1). Requests without a
 * valid token stay unauthenticated and are answered with 401 by the ingest filter chain before any body is read.
 * The token is never logged.
 */
class ProjectTokenAuthenticationFilter extends OncePerRequestFilter {

    static final String ROLE_COLLECTOR = "ROLE_COLLECTOR";

    private final ProjectService projects;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    ProjectTokenAuthenticationFilter(ProjectService projects) {
        this.projects = projects;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(Protocol.AUTHORIZATION_HEADER);
        if (header != null && header.regionMatches(true, 0, Protocol.BEARER_PREFIX, 0, Protocol.BEARER_PREFIX.length())) {
            String token = header.substring(Protocol.BEARER_PREFIX.length()).strip();
            OptionalLong projectId = projects.authenticate(token);
            if (projectId.isPresent()) {
                var authentication = UsernamePasswordAuthenticationToken.authenticated(
                        new ProjectPrincipal(projectId.getAsLong()), null,
                        List.of(new SimpleGrantedAuthority(ROLE_COLLECTOR)));
                SecurityContext context = contextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                contextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }
}
