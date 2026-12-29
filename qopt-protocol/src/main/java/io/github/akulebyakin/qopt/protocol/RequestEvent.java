package io.github.akulebyakin.qopt.protocol;

import java.util.Objects;

/**
 * One finished HTTP request with its total time and the time spent in the database (ADR 0076). Reported for requests
 * without SQL as well. It carries the route pattern only: no URL, no parameters, no user.
 *
 * @param requestId            id of the request, the same as in its {@link StatementEvent}s
 * @param endpoint             HTTP method and route pattern, e.g. {@code GET /owners/{ownerId}}
 * @param startedAtEpochMillis start time, epoch milliseconds
 * @param durationNanos        time from entering the first filter to the completed response
 * @param databaseNanos        time in JDBC calls on the request thread, part of {@code durationNanos}
 * @param statements           number of SQL statements on the request thread
 * @param connection           use of a database connection; null if none was held long enough to tell, or from a
 *                             collector before ADR 0087
 * @param outcome              how it ended; null unless the application reports outcomes (ADR 0113)
 */
public record RequestEvent(
        String requestId,
        String endpoint,
        long startedAtEpochMillis,
        long durationNanos,
        long databaseNanos,
        int statements,
        ConnectionUse connection,
        RunOutcome outcome) {

    public RequestEvent {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(endpoint, "endpoint");
        if (durationNanos < 0 || databaseNanos < 0) {
            throw new IllegalArgumentException("durationNanos and databaseNanos must not be negative");
        }
        if (statements < 0) {
            throw new IllegalArgumentException("statements must not be negative");
        }
    }

    /** A request that does not say how it ended. */
    public RequestEvent(String requestId, String endpoint, long startedAtEpochMillis, long durationNanos,
                        long databaseNanos, int statements, ConnectionUse connection) {
        this(requestId, endpoint, startedAtEpochMillis, durationNanos, databaseNanos, statements, connection, null);
    }

    /** The same request with its outcome. */
    public RequestEvent withOutcome(RunOutcome how) {
        return new RequestEvent(requestId, endpoint, startedAtEpochMillis, durationNanos, databaseNanos, statements,
                connection, how);
    }

    /** A request that says nothing about its connection. */
    public RequestEvent(String requestId, String endpoint, long startedAtEpochMillis, long durationNanos,
                        long databaseNanos, int statements) {
        this(requestId, endpoint, startedAtEpochMillis, durationNanos, databaseNanos, statements, null, null);
    }
}
