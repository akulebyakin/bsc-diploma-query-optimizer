package io.github.akulebyakin.qopt.api.project.service;

import java.time.Instant;

/**
 * Connection status of a project (schema {@code ConnectionStatus}, SCR-04).
 *
 * @param state        derived from the contact times (ADR 0060)
 * @param waitingSince creation time of the current key: the page waits for data sent with it
 */
public record Connection(ConnectionState state, Instant waitingSince, Instant firstQueryAt, long queries,
        long endpoints, String tokenHint, Instant tokenCreatedAt, Instant lastSeenAt, Instant lastDataAt,
        int rejectedRequests, String replacedKeyHint) {
}
