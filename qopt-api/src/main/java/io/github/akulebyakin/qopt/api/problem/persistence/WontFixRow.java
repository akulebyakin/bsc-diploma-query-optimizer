package io.github.akulebyakin.qopt.api.problem.persistence;

import java.time.Instant;

/** The mark "Won't fix" of a problem (ADR 0099); {@code markedBy} is masked, null after the user was deleted. */
public record WontFixRow(String reason, Instant markedAt, String markedBy) {
}
