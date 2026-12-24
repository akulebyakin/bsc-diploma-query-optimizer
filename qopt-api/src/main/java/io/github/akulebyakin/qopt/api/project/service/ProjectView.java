package io.github.akulebyakin.qopt.api.project.service;

import java.time.Instant;

/**
 * A project as the service hands it out (schema {@code ProjectSummary}); {@code canManage} for its owner and for
 * administrators, who replace its key and choose its members.
 */
public record ProjectView(long id, String name, Instant registeredAt, long queriesLast24h, long openProblems,
        boolean hasSnapshot, ConnectionState connection, Instant lastDataAt, boolean canManage) {
}
