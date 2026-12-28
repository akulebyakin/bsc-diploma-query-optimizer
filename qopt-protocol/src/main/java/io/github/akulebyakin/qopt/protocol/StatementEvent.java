package io.github.akulebyakin.qopt.protocol;

import java.util.List;
import java.util.Objects;

/**
 * One executed SQL statement. Contains no bind values and no inline literals (US1.4, NFR4).
 *
 * @param requestId            id of the HTTP request that executed the statement; null outside a request
 * @param endpoint             HTTP method and route pattern, e.g. {@code GET /owners/{ownerId}}; null outside a request
 * @param startedAtEpochMillis start time, epoch milliseconds
 * @param durationNanos        execution time measured around the JDBC call
 * @param sql                  statement text with inline literals replaced by {@code ?}
 * @param params               shape of each bind parameter, in parameter order; values are never sent
 * @param location             first application frame of the call stack (US1.2); null if none matched
 * @param batchSize            number of parameter sets for a JDBC batch, 1 otherwise
 * @param success              false if the JDBC call threw
 * @param rowsRead             result rows the application read; null if there is no result set, if it was still open when
 *                             the event was sent, or from a collector that does not count them (ADR 0086)
 * @param rowsRepeated         how many of {@code rowsRead} the previous run of the same background work read as well, with
 *                             the same values; an estimate above 128 rows. Null if there is nothing to compare (ADR 0087)
 * @param transaction          number of the transaction within the request or run, so that statements of one transaction
 *                             have the same; null with auto-commit, outside a request or from an older collector (ADR 0105)
 */
public record StatementEvent(
        String requestId,
        String endpoint,
        long startedAtEpochMillis,
        long durationNanos,
        String sql,
        List<ParamShape> params,
        CodeLocation location,
        int batchSize,
        boolean success,
        Long rowsRead,
        Long rowsRepeated,
        Integer transaction) {

    public StatementEvent {
        Objects.requireNonNull(sql, "sql");
        if (durationNanos < 0) {
            throw new IllegalArgumentException("durationNanos must not be negative");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be at least 1");
        }
        if (rowsRead != null && rowsRead < 0) {
            throw new IllegalArgumentException("rowsRead must not be negative");
        }
        if (rowsRepeated != null && (rowsRead == null || rowsRepeated < 0 || rowsRepeated > rowsRead)) {
            throw new IllegalArgumentException("rowsRepeated must be between 0 and rowsRead");
        }
        if (transaction != null && transaction < 1) {
            throw new IllegalArgumentException("transaction must be at least 1");
        }
        params = List.copyOf(params);
    }

    /** A statement whose rows were not counted. */
    public StatementEvent(String requestId, String endpoint, long startedAtEpochMillis, long durationNanos, String sql,
                          List<ParamShape> params, CodeLocation location, int batchSize, boolean success) {
        this(requestId, endpoint, startedAtEpochMillis, durationNanos, sql, params, location, batchSize, success, null, null, null);
    }

    /** The same statement with the number of rows that were read, and of those read before; null if unknown. */
    public StatementEvent withRows(Long rows, Long repeated) {
        return new StatementEvent(requestId, endpoint, startedAtEpochMillis, durationNanos, sql, params, location,
                batchSize, success, rows, repeated, transaction);
    }

    /** The same statement as part of a transaction; null if unknown. */
    public StatementEvent withTransaction(Integer number) {
        return new StatementEvent(requestId, endpoint, startedAtEpochMillis, durationNanos, sql, params, location,
                batchSize, success, rowsRead, rowsRepeated, number);
    }
}
