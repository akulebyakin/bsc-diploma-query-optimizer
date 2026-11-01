package io.github.akulebyakin.qopt.platform.security;

/** Authenticated collector of one project, set by {@link ProjectTokenAuthenticationFilter}. */
public record ProjectPrincipal(long projectId) {
}
