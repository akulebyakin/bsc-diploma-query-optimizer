package io.github.akulebyakin.qopt.platform.analysis;

/**
 * One N+1 problem: a repeated statement of one endpoint aggregated over the requests in which it reached the threshold.
 *
 * @param calls              repeated statements over all affected requests
 * @param repeatMax          largest repeat count in one request
 * @param repeatMedian       median repeat count over the affected requests
 * @param durationNanos      time of the repeated statements in the affected requests
 * @param shareOfEndpointTime {@code durationNanos} divided by the time of all statements of the endpoint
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
        StatementRow.Location location) {
}
