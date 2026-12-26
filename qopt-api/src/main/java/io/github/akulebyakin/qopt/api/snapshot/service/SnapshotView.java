package io.github.akulebyakin.qopt.api.snapshot.service;

import java.time.Instant;

/**
 * A registered database copy (schema {@code Snapshot}).
 *
 * @param registeredBy masked name or null
 * @param uploaded     true for a file uploaded through the web interface, false for a file of the server folder
 */
public record SnapshotView(long id, String fileName, String serverVersion, long sizeBytes, Instant registeredAt,
        String registeredBy, boolean uploaded) {
}
