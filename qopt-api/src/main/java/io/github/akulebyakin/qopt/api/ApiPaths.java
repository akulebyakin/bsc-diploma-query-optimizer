package io.github.akulebyakin.qopt.api;

/** URL constants of the API (ADR 0021). */
public final class ApiPaths {

    /** Base path of version 1; additive changes stay in v1, a breaking change creates {@code /api/v2}. */
    public static final String V1 = "/api/v1";

    private ApiPaths() {
    }
}
