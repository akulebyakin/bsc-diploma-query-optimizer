package io.github.akulebyakin.qopt.api.verification.persistence;

/**
 * Recorded requests of a suggestion's endpoint that ran its statement, per period ending now.
 *
 * @param last24h requests in the last 24 hours
 * @param last7d  requests in the last 7 days
 * @param last30d requests in the last 30 days
 */
public record WorkloadCounts(long last24h, long last7d, long last30d) {
}
