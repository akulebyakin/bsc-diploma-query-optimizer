package io.github.akulebyakin.qopt.worker.analysis;

/**
 * One stored statement event as the detector sees it; {@code requestId} is null outside a request.
 *
 * @param batchSize parameter sets of a JDBC batch, 1 for a single execution (ADR 0050, check C05)
 */
public record StatementRow(
        long id,
        String requestId,
        String endpoint,
        long durationNanos,
        String sql,
        String fingerprint,
        Location location,
        int batchSize) {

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
