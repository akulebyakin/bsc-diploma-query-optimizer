package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;

/**
 * What the connection page (SCR-04) needs about a project: the current key (hint and creation time), the first and
 * the number of received statements, and the number of endpoints seen.
 *
 * @param tokenHint      last four characters of the key; {@code null} for keys created before migration V13
 * @param firstQueryAt   start of the earliest received statement, or {@code null} when nothing arrived yet
 */
public record ConnectionFacts(String tokenHint, Instant tokenCreatedAt, Instant firstQueryAt, long queries,
        long endpoints) {
}
