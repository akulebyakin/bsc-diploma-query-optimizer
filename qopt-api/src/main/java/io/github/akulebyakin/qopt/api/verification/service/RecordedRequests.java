package io.github.akulebyakin.qopt.api.verification.service;

/**
 * Recorded executions of a suggestion's statement, in requests and in background runs, per period ending at the time of reading.
 * Cached per suggestion (ADR 0022, cache {@code recordedRequests}).
 */
public record RecordedRequests(long last24h, long last7d, long last30d) {
}
