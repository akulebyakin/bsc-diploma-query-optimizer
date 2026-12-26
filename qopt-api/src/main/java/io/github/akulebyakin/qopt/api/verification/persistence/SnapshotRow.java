package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;

/** A database copy of the project as the Verify form lists it; {@code registeredBy} is masked. */
public record SnapshotRow(Long id, String fileName, String serverVersion, Long sizeBytes, Instant registeredAt,
        String registeredBy, boolean uploaded) {
}
