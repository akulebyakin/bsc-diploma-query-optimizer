package io.github.akulebyakin.qopt.collector;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Per-thread holder of the current HTTP request: a random request id, the endpoint and the sampling decision.
 *
 * <p>The web integration of a starter calls {@link #begin} when a request enters, {@link #setRoutePattern} once the
 * framework has matched a route, and {@link #end} in a {@code finally} block. Statements executed on other threads
 * (async processing, thread pools) are not linked to the request; they are collected as outside a request.
 * All methods are fail-open.
 */
public final class RequestContext {

    /** Endpoint suffix used until a route pattern is known (e.g. a statement in a filter or an unmapped URL). */
    public static final String UNMATCHED = "[unmatched]";

    /** Methods reported as they are; anything else becomes {@code OTHER}, so the endpoint length stays bounded. */
    private static final Set<String> KNOWN_METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "CONNECT");

    private static final ThreadLocal<Info> CURRENT = new ThreadLocal<>();

    private RequestContext() {
    }

    /**
     * Starts a request on the current thread.
     *
     * @param httpMethod HTTP method, e.g. {@code GET}
     * @param sampled    decision of the {@link Sampler}; statements of an unsampled request are not collected
     */
    public static void begin(String httpMethod, boolean sampled) {
        try {
            String method = httpMethod != null && KNOWN_METHODS.contains(httpMethod) ? httpMethod : "OTHER";
            CURRENT.set(new Info(newRequestId(), method, method + " " + UNMATCHED, sampled));
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
        }
    }

    /** Sets the matched route pattern, e.g. {@code /owners/{ownerId}}; the endpoint becomes method plus pattern. */
    public static void setRoutePattern(String pattern) {
        try {
            Info info = CURRENT.get();
            if (info != null && pattern != null && !pattern.isEmpty()) {
                info.endpoint = info.method + " " + pattern;
            }
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
        }
    }

    /** Ends the request on the current thread. */
    public static void end() {
        CURRENT.remove();
    }

    /** True if a request has begun on the current thread (used to ignore nested dispatches). */
    public static boolean isActive() {
        return CURRENT.get() != null;
    }

    /** Current request, or null outside a request. */
    static Info current() {
        return CURRENT.get();
    }

    private static String newRequestId() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return String.format("%016x%016x", random.nextLong(), random.nextLong());
    }

    /** State of one request; the endpoint changes once the route pattern is known. */
    static final class Info {
        final String requestId;
        final String method;
        final boolean sampled;
        volatile String endpoint;

        Info(String requestId, String method, String endpoint, boolean sampled) {
            this.requestId = requestId;
            this.method = method;
            this.endpoint = endpoint;
            this.sampled = sampled;
        }
    }
}
