package io.github.akulebyakin.qopt.worker.analysis;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One stored statement event as the detector sees it; {@code requestId} is null outside a request.
 *
 * @param batchSize       parameter sets of a JDBC batch, 1 for a single execution (ADR 0050, check C05)
 * @param startedAtMillis start time, epoch milliseconds; 0 if not loaded
 * @param rowsRead        rows the application read; null if not counted (ADR 0086)
 * @param rowsRepeated    of these, rows that the previous run of the same work read too; null if not compared (ADR 0087)
 * @param transaction     number of the transaction within the request; null with auto-commit or if not reported (ADR 0105)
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
        String service,
        Integer transaction) {

    /** Without a start time and rows. */
    public StatementRow(long id, String requestId, String endpoint, long durationNanos, String sql, String fingerprint,
                        Location location, int batchSize) {
        this(id, requestId, endpoint, durationNanos, sql, fingerprint, location, batchSize, 0, null, null, null, null);
    }

    /** A single execution (batch size 1). */
    public StatementRow(long id, String requestId, String endpoint, long durationNanos, String sql, String fingerprint,
                        Location location) {
        this(id, requestId, endpoint, durationNanos, sql, fingerprint, location, 1);
    }

    /**
     * True if the statements were sent in transactions of their own, so that nothing can batch them: no transaction
     * holds {@code threshold} of them. False if a transaction is not known.
     */
    public static boolean inSeparateTransactions(List<StatementRow> statements, int threshold) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (StatementRow row : statements) {
            if (row.transaction() == null) {
                return false;
            }
            counts.merge(row.transaction(), 1, Integer::sum);
        }
        return counts.size() > 1 && Collections.max(counts.values()) < threshold;
    }

    /** Code location reported by the collector; all parts may be null. */
    public record Location(String className, String methodName, Integer lineNumber) {

        public static final Location UNKNOWN = new Location(null, null, null);

        public boolean known() {
            return className != null;
        }
    }
}
