package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;

/**
 * One project with the figures of the project list (SCR-02): statements received in the last 24 hours, open problems
 * whether a database copy is registered and the contact times of its collector (ADR 0060). Read in one query for all
 * projects ({@link ProjectReads#overview(long, boolean)}); {@code owned} when the asking user registered it.
 */
public record ProjectOverview(long id, String name, Instant registeredAt, long queriesLast24h, long openProblems,
        boolean hasSnapshot, Instant lastSeenAt, Instant lastDataAt, Instant lastRejectedAt, boolean owned) {
}
