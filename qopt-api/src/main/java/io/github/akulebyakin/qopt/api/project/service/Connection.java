package io.github.akulebyakin.qopt.api.project.service;

import java.time.Instant;

/**
 * Connection status of a project (schema {@code ConnectionStatus}, SCR-04).
 *
 * @param receiving    true once any statement arrived
 * @param waitingSince creation time of the current key: the page waits for data sent with it
 */
public record Connection(boolean receiving, Instant waitingSince, Instant firstQueryAt, long queries, long endpoints,
        String tokenHint, Instant tokenCreatedAt) {
}
