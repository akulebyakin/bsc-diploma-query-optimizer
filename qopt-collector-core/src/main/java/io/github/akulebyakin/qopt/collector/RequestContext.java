package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.RequestEvent;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Per-thread holder of the current HTTP request or run of background work (ADR 0086): a random id, the endpoint or
 * name of the work, and the sampling decision.
 *
 * <p>The web integration of a starter calls {@link #begin} when a request enters, {@link #setRoutePattern} once the
 * framework has matched a route, and {@link #finish} (or {@link #detach} for an asynchronous request) in a
 * {@code finally} block. Statements executed on other threads
 * (async processing, thread pools) are not linked to the request; they are collected as outside a request.
 * All methods are fail-open.
 */
public final class RequestContext {

    /** Endpoint suffix used until a route pattern is known (e.g. a statement in a filter or an unmapped URL). */
    public static final String UNMATCHED = "[unmatched]";

    /** Endpoint suffix of the SQL that a run of background work did on the threads of a pool (ADR 0098). */
    static final String POOL = " [pool]";

    /** Methods reported as they are; anything else becomes {@code OTHER}, so the endpoint length stays bounded. */
    private static final Set<String> KNOWN_METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "CONNECT");

    /** Longest name of a run; the platform rejects a batch with a longer one. */
    private static final int MAX_NAME = 480;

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
            CURRENT.set(new Info(newRequestId(), method, method + " " + UNMATCHED, sampled, false));
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
        }
    }

    /**
     * Starts a run of background work on the current thread, e.g. {@code JOB InvoiceJob.sendPending} (ADR 0086).
     * A run inside a request or another run belongs to that one; one that begins a task of a pool replaces it.
     *
     * @return true if the run was started; only that caller may end it
     */
    static boolean beginUnit(WorkKind kind, String name, boolean sampled) {
        try {
            Info current = CURRENT.get();
            if (current != null && !(current.poolTask && current.statements.get() == 0)) {
                return false;
            }
            CURRENT.set(new Info(newRequestId(), kind.name(), unitName(kind, name), sampled, true));
            return true;
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
            return false;
        }
    }

    /** Starts the part of {@code run} that this thread of a pool does; null if the thread has a run of its own. */
    static Info beginPoolTask(Info run) {
        try {
            if (CURRENT.get() != null) {
                return null; // e.g. CallerRunsPolicy: the task runs inside the job itself
            }
            String endpoint = run.endpoint;
            Info task = new Info(newRequestId(), run.method, endpoint.endsWith(POOL) ? endpoint : endpoint + POOL,
                    run.sampled, true);
            task.poolTask = true;
            CURRENT.set(task);
            return task;
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
            return null;
        }
    }

    static String unitName(WorkKind kind, String name) {
        return kind.name() + " " + (name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name);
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

    /** Marks the request as one for a static file: it is reported only if it runs SQL. */
    public static void markStaticResource() {
        Info info = CURRENT.get();
        if (info != null) {
            info.staticResource = true;
        }
    }

    /**
     * Ends the request on the current thread and returns its measurement (ADR 0076), or null if there is nothing to
     * report: no request, an unsampled one, or a static file, unmatched URL or task of a pool without SQL.
     */
    public static RequestEvent finish() {
        return detach().get();
    }

    /**
     * Ends the request on the current thread; the returned supplier measures it when called. For asynchronous
     * requests, which are complete only later and on another thread. See {@link #finish} for a null result.
     */
    public static Supplier<RequestEvent> detach() {
        Info info = CURRENT.get();
        CURRENT.remove();
        return () -> info == null ? null : info.measure();
    }

    /** Ends the request on the current thread without a measurement. */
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
        HexFormat hex = HexFormat.of();
        return hex.toHexDigits(random.nextLong()) + hex.toHexDigits(random.nextLong());
    }

    /** State of one request; the endpoint changes once the route pattern is known. */
    static final class Info {
        final String requestId;
        final String method;
        final boolean sampled;
        /** Whether this is a run of background work and not a request. */
        final boolean background;
        final long startedAtMillis = System.currentTimeMillis();
        final long startNanos = System.nanoTime();
        final AtomicLong databaseNanos = new AtomicLong();
        final AtomicInteger statements = new AtomicInteger();
        final HeldConnections connections = new HeldConnections();
        volatile String endpoint;
        volatile boolean staticResource;
        volatile boolean poolTask;
        volatile KnownLocations.Step lastStep;

        Info(String requestId, String method, String endpoint, boolean sampled, boolean background) {
            this.requestId = requestId;
            this.method = method;
            this.endpoint = endpoint;
            this.sampled = sampled;
            this.background = background;
        }

        void addDatabaseTime(long nanos, int executed) {
            databaseNanos.addAndGet(nanos);
            statements.addAndGet(executed);
            connections.worked(nanos);
        }

        RequestEvent measure() {
            try {
                boolean noRoute = staticResource || poolTask || endpoint.endsWith(UNMATCHED);
                if (!sampled || (noRoute && statements.get() == 0)) {
                    return null;
                }
                long duration = Math.max(0, System.nanoTime() - startNanos);
                return new RequestEvent(requestId, endpoint, startedAtMillis, duration,
                        Math.min(duration, databaseNanos.get()), statements.get(), connections.mostIdle());
            } catch (RuntimeException e) {
                CollectorDiagnostics.internalError(e);
                return null;
            }
        }
    }
}
