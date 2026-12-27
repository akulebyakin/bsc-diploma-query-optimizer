package io.github.akulebyakin.qopt.worker.analysis;

/**
 * One stored statement event as the detector sees it; {@code requestId} is null outside a request.
 *
 * @param batchSize       parameter sets of a JDBC batch, 1 for a single execution (ADR 0050, check C05)
 * @param startedAtMillis start time, epoch milliseconds; 0 if not loaded
 * @param rowsRead        rows the application read; null if not counted (ADR 0086)
 * @param rowsRepeated    of these, rows that the previous run of the same work read too; null if not compared (ADR 0087)
 * @param service         name of the application that sent the statement (ADR 0098); null if not loaded
 */
public record StatementRow(
        long id,
        String requestId,
        String endpoint,
        long durationNanos,
        String sql,
        String fingerprint,
        Location location,
        int batchSize,
        long startedAtMillis,
        Long rowsRead,
        Long rowsRepeated,
        String service) {

    /** Without a start time and rows. */
    public StatementRow(long id, String requestId, String endpoint, long durationNanos, String sql, String fingerprint,
                        Location location, int batchSize) {
        this(id, requestId, endpoint, durationNanos, sql, fingerprint, location, batchSize, 0, null, null, null);
    }

    /** A single execution (batch size 1). */
    public StatementRow(long id, String requestId, String endpoint, long durationNanos, String sql, String fingerprint,
                        Location location) {
        this(id, requestId, endpoint, durationNanos, sql, fingerprint, location, 1);
    }

    /** Code location reported by the collector; all parts may be null. */
    public record Location(String className, String methodName, Integer lineNumber) {

        public static final Location UNKNOWN = new Location(null, null, null);

        public boolean known() {
            return className != null;
        }
    }
}
