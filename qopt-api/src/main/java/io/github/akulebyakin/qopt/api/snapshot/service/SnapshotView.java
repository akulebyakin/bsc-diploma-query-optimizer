package io.github.akulebyakin.qopt.api.snapshot.service;

import java.time.Instant;

/** A registered database copy (schema {@code Snapshot}); {@code registeredBy} is a masked name or null. */
public record SnapshotView(long id, String fileName, String serverVersion, long sizeBytes, Instant registeredAt,
        String registeredBy) {
}
