package io.github.akulebyakin.qopt.commons.observability;

import java.util.Locale;
import java.util.Optional;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;

/**
 * Trace IDs as users and operators see them (ADR 0023). The full trace ID (32 hexadecimal digits, W3C trace context)
 * goes into every log line and into the {@value #TRACE_ID_HEADER} response header. Problem Details carry a short
 * {@code reference}: the first eight digits in upper case, grouped as {@code 7F3A-21C9}, which is what the user reads
 * out from the error page. Its lower-case form without the dash is a prefix of the trace ID, so a log search for
 * {@code 7f3a21c9} finds the request.
 */
public final class TraceReferences {

    /** Response header with the full trace ID of the request. */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    private static final int REFERENCE_DIGITS = 8;

    private TraceReferences() {
    }

    /** Trace ID of the current span, if a tracer is present and a span is in scope. */
    public static Optional<String> currentTraceId(Tracer tracer) {
        if (tracer == null) {
            return Optional.empty();
        }
        Span span = tracer.currentSpan();
        if (span == null) {
            return Optional.empty();
        }
        String traceId = span.context().traceId();
        return traceId == null || traceId.isBlank() ? Optional.empty() : Optional.of(traceId);
    }

    /**
     * Short reference of a trace ID ({@code 7F3A-21C9}); empty when the trace ID is shorter than eight characters or
     * not hexadecimal.
     */
    public static Optional<String> shortReference(String traceId) {
        if (traceId == null || traceId.length() < REFERENCE_DIGITS) {
            return Optional.empty();
        }
        String head = traceId.substring(0, REFERENCE_DIGITS).toUpperCase(Locale.ROOT);
        if (!head.chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
            return Optional.empty();
        }
        return Optional.of(head.substring(0, 4) + "-" + head.substring(4));
    }
}
