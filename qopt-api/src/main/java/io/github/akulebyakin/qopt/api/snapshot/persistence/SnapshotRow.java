package io.github.akulebyakin.qopt.api.snapshot.persistence;

import java.time.Instant;

/** A registered database copy as SCR-12 lists it; {@code registeredBy} is the masked name ("A. P.") or null. */
public record SnapshotRow(long id, String fileName, String serverVersion, long sizeBytes, Instant registeredAt,
        String registeredBy) {
}
