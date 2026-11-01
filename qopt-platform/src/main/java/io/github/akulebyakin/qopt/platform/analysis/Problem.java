package io.github.akulebyakin.qopt.platform.analysis;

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

    public static final String N_PLUS_ONE = "N_PLUS_ONE";
    public static final String FULL_SCAN = "FULL_SCAN";
    public static final String OPEN = "OPEN";
    /** Not found by the latest run; the problem returns to {@code OPEN} when it is detected again. */
    public static final String NOT_DETECTED = "NOT_DETECTED";

    /** Identity across runs: SHA-256 of type, fingerprint, endpoint and, for a full scan, the table. */
    String key() {
        String table = fullScan == null ? "" : fullScan.schema() + "." + fullScan.table();
        return Fingerprints.sha256(type + "\n" + fingerprint + "\n" + (endpoint == null ? "\u0000" : endpoint) + "\n"
                + table);
    }

    /** US2.1 details. */
    public record NPlusOne(String parentSql, int repeatMax, double repeatMedian, int affectedRequests) {
    }

    /**
     * US2.2 details: the scanned table, its estimated rows ({@code reltuples}), the plan's estimated output rows and
     * the scan filter.
     */
    public record FullScan(String schema, String table, double tableRows, double planRows, String filter) {
    }
}
