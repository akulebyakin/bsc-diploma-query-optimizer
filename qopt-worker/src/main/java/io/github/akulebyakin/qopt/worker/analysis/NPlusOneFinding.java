package io.github.akulebyakin.qopt.worker.analysis;

import java.util.Locale;
import java.util.Map;

/**
 * One N+1 problem: a repeated statement of one endpoint aggregated over the requests in which it reached the threshold.
 *
 * @param calls              repeated statements over all affected requests
 * @param repeatMax          largest repeat count in one request
 * @param repeatMedian       median repeat count over the affected requests
 * @param durationNanos      time of the repeated statements in the affected requests
 * @param shareOfEndpointTime {@code durationNanos} divided by the time of all statements of the endpoint
 * @param parentsByTable     by first table (lower case): the statement on it that most often ran nearest before the
 *                           repeats; aggregate queries are left out, they return no ids
 * @param ownTransactions    the repeats ran in transactions of their own, so no batch can join them (ADR 0105)
 */
public record NPlusOneFinding(
        String endpoint,
        String fingerprint,
        String sql,
        String parentFingerprint,
        String parentSql,
        long calls,
        int repeatMax,
        double repeatMedian,
        int affectedRequests,
        long durationNanos,
        double shareOfEndpointTime,
        StatementRow.Location location,
        Map<String, Parent> parentsByTable,
        boolean ownTransactions) {

    /** A statement that ran before the repeats. */
    public record Parent(String fingerprint, String sql) {
    }

    public NPlusOneFinding {
        parentsByTable = Map.copyOf(parentsByTable);
    }

    /** With repeats in one transaction, or in unknown ones. */
    public NPlusOneFinding(String endpoint, String fingerprint, String sql, String parentFingerprint, String parentSql,
                           long calls, int repeatMax, double repeatMedian, int affectedRequests, long durationNanos,
                           double shareOfEndpointTime, StatementRow.Location location,
                           Map<String, Parent> parentsByTable) {
        this(endpoint, fingerprint, sql, parentFingerprint, parentSql, calls, repeatMax, repeatMedian,
                affectedRequests, durationNanos, shareOfEndpointTime, location, parentsByTable, false);
    }

    /**
     * The finding with the statement on {@code table} as its parent: the foreign key of the repeated statement
     * references that table, so its rows carry the ids. Unchanged when no such statement ran before the repeats.
     */
    public NPlusOneFinding withParentOn(String table) {
        Parent parent = parentsByTable.get(table.toLowerCase(Locale.ROOT));
        return parent == null ? this : new NPlusOneFinding(endpoint, fingerprint, sql, parent.fingerprint(),
                parent.sql(), calls, repeatMax, repeatMedian, affectedRequests, durationNanos, shareOfEndpointTime,
                location, parentsByTable, ownTransactions);
    }

    /** The finding without a parent statement: the rows are read by their own id, not for a parent (ADR 0098). */
    public NPlusOneFinding withoutParent() {
        return new NPlusOneFinding(endpoint, fingerprint, sql, null, null, calls, repeatMax, repeatMedian,
                affectedRequests, durationNanos, shareOfEndpointTime, location, parentsByTable, ownTransactions);
    }
}
