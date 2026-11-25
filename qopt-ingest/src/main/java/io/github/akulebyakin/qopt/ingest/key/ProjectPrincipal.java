package io.github.akulebyakin.qopt.ingest.key;

/** Authenticated collector of one project, set by {@link ProjectTokenAuthenticationFilter}. */
public record ProjectPrincipal(long projectId) {
}
