package io.github.akulebyakin.qopt.worker.analysis;

import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

/**
 * A detected problem as stored and listed (US5.1 data). {@code id} is null before it is stored and stays the same
 * across runs ({@link #key()}). Exactly one of
 * {@code nPlusOne} and {@code fullScan} is set, matching {@code type}.
 *
 * @param shareOfEndpointTime time of the problem's statements divided by the time of all statements of the endpoint
 */
public record Problem(
        Long id,
        String type,
        String status,
        String endpoint,
        String fingerprint,
        String statementSql,
        long calls,
        long totalDurationNanos,
        double shareOfEndpointTime,
        StatementRow.Location location,
        NPlusOne nPlusOne,
        FullScan fullScan) {

    public static final String N_PLUS_ONE = ProblemType.N_PLUS_ONE.name();
    public static final String FULL_SCAN = ProblemType.FULL_SCAN.name();
    public static final String OPEN = ProblemStatus.OPEN.name();
    /** Not found by the latest run; the problem returns to {@code OPEN} when it is detected again. */
    public static final String NOT_DETECTED = ProblemStatus.NOT_DETECTED.name();

    /** Identity across runs: SHA-256 of type, fingerprint, endpoint and, for a full scan, the table. */
    String key() {
        String table = fullScan == null ? "" : fullScan.schema() + "." + fullScan.table();
        return StatementFingerprint.sha256(type + "\n" + fingerprint + "\n"
                + (endpoint == null ? "\u0000" : endpoint) + "\n" + table);
    }

    /** US2.1 details. */
    public record NPlusOne(String parentSql, int repeatMax, double repeatMedian, int affectedRequests) {
    }

    /**
     * US2.2 details: the scanned table, its estimated rows ({@code reltuples}), the plan's estimated output rows and
     * the scan filter.
     *
     * @param noSuggestionReason why no index was proposed for this scan (V21); null when one was proposed
     */
    public record FullScan(String schema, String table, double tableRows, double planRows, String filter,
                           String noSuggestionReason) {

        /** With an index suggestion, or read before V21. */
        public FullScan(String schema, String table, double tableRows, double planRows, String filter) {
            this(schema, table, tableRows, planRows, filter, null);
        }
    }
}
