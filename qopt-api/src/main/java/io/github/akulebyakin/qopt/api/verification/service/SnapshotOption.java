package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;

/** A database copy the Verify form offers; {@code registeredBy} is masked. */
public record SnapshotOption(long id, String fileName, String serverVersion, long sizeBytes, Instant registeredAt,
        String registeredBy, boolean uploaded) {
}
