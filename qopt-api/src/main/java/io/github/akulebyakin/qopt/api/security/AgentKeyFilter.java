package io.github.akulebyakin.qopt.api.security;

import java.io.IOException;

import io.github.akulebyakin.qopt.api.agent.service.AgentKeyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Signs in the caller of the MCP endpoint by its agent key ({@code Authorization: Bearer qak_...}, ADR 0063). A
 * missing, unknown, revoked or expired key leaves the request anonymous, and the chain answers 401.
 */
class AgentKeyFilter extends OncePerRequestFilter {

    private static final String BEARER = "bearer ";

    private final AgentKeyService keys;

    AgentKeyFilter(AgentKeyService keys) {
        this.keys = keys;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization != null && authorization.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            keys.authenticate(authorization.substring(BEARER.length()).strip()).ifPresent(principal -> {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new AgentKeyAuthentication(principal));
                SecurityContextHolder.setContext(context);
            });
        }
        chain.doFilter(request, response);
    }
}
