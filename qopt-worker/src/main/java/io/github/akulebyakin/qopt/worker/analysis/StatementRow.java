package io.github.akulebyakin.qopt.worker.analysis;

/** One stored statement event as the detector sees it; {@code requestId} is null outside a request. */
public record StatementRow(
        long id,
        String requestId,
        String endpoint,
        long durationNanos,
        String sql,
        String fingerprint,
        Location location) {

    /** Code location reported by the collector; all parts may be null. */
    public record Location(String className, String methodName, Integer lineNumber) {

        public static final Location UNKNOWN = new Location(null, null, null);

        public boolean known() {
            return className != null;
        }
    }
}
