package io.github.akulebyakin.qopt.commons.reference;

import java.util.Set;

/**
 * Kind of work of an endpoint (ADR 0086), told by the first word of its name. The same rule as the computed column
 * {@code endpoint.kind} (V38); EndpointKindTest and DatabaseRulesIT check both with the same names.
 */
public enum EndpointKind {
    HTTP, ACTIVITY, JOB, LISTENER, ASYNC, OTHER;

    private static final Set<String> LISTENERS = Set.of("KAFKA", "RABBIT", "JMS");

    /** The kind of an endpoint name; {@link #HTTP} for null, the unit of statements before ADR 0086. */
    public static EndpointKind of(String endpoint) {
        int space = endpoint == null ? -1 : endpoint.indexOf(' ');
        if (space < 0) {
            return HTTP;
        }
        String word = endpoint.substring(0, space);
        if (LISTENERS.contains(word)) {
            return LISTENER;
        }
        return switch (word) {
            case "ACTIVITY" -> ACTIVITY;
            case "JOB" -> JOB;
            case "ASYNC" -> ASYNC;
            // "OTHER /route" and "OTHER [unmatched]" are requests with an unusual HTTP method
            case "OTHER" -> endpoint.matches("OTHER [^/\\[].*") ? OTHER : HTTP;
            default -> HTTP;
        };
    }

    /** Word for one execution in texts: a request of HTTP, a run of background work. */
    public String unit() {
        return this == HTTP ? "request" : "run";
    }

    /** {@link #unit()} of an endpoint name. */
    public static String unitOf(String endpoint) {
        return of(endpoint).unit();
    }
}
