package io.github.akulebyakin.qopt.api.verification.persistence;

/**
 * Recorded executions of a suggestion's statement, per period ending now.
 *
 * @param last24h executions in the last 24 hours
 * @param last7d  executions in the last 7 days
 * @param last30d executions in the last 30 days
 */
public record WorkloadCounts(long last24h, long last7d, long last30d) {
}
