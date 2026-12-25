package io.github.akulebyakin.qopt.api.snapshot.persistence;

import java.time.Instant;

/**
 * A registered database copy as SCR-12 lists it.
 *
 * @param registeredBy masked name ("A. P.") or null
 * @param storedName   name of an uploaded file in the upload folder, null for a file of the server folder
 */
public record SnapshotRow(long id, String fileName, String serverVersion, long sizeBytes, Instant registeredAt,
        String registeredBy, String storedName) {
}
