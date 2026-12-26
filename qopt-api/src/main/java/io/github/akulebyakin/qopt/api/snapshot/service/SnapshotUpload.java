package io.github.akulebyakin.qopt.api.snapshot.service;

import java.util.UUID;

/**
 * An unfinished upload (schema {@code SnapshotUpload}).
 *
 * @param offset bytes the server has; the next part starts here
 */
public record SnapshotUpload(UUID id, String fileName, long sizeBytes, long offset, long partBytes) {
}
