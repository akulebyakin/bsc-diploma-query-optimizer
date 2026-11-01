package io.github.akulebyakin.qopt.platform.analysis;

/**
 * A detected problem as stored and listed (US5.1 data). {@code id} is null before it is stored. Exactly one of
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
