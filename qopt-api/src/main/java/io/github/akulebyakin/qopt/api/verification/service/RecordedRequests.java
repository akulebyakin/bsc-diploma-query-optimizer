package io.github.akulebyakin.qopt.api.verification.service;

/**
 * Recorded requests of a suggestion's endpoint that ran its statement, per period ending at the time of reading.
 * Cached per suggestion (ADR 0022, cache {@code recordedRequests}).
 */
public record RecordedRequests(long last24h, long last7d, long last30d) {
}
