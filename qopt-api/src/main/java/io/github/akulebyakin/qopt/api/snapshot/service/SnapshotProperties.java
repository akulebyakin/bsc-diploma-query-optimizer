package io.github.akulebyakin.qopt.api.snapshot.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Settings of the database copies ({@code qopt.snapshots.*}, ADR 0010, ADR 0078).
 *
 * @param dir           folder on the server with the {@code pg_dump -Fc} files an operator puts there, mounted
 *                      read-only into this service and the worker ({@code QOPT_SNAPSHOT_DIR}); empty = none
 * @param hostDir       the same folder as the operator sees it on the host ({@code QOPT_SNAPSHOT_HOST_DIR}), shown on
 *                      the page; empty = {@code dir}
 * @param uploadDir     folder for the files uploaded through the web interface, writable here and read-only in the
 *                      worker ({@code QOPT_SNAPSHOT_UPLOAD_DIR}); empty = uploads are off
 * @param maxUploadSize largest file that may be uploaded
 * @param partSize      size of one part of an upload; small enough to pass the proxy's 60 s limit on a slow link
 * @param minFreeSpace  disk space an upload must leave free, for the database and the restored copies
 * @param uploadTtl     an unfinished upload is removed after this time without a new part
 */
@ConfigurationProperties("qopt.snapshots")
public record SnapshotProperties(String dir, String hostDir, String uploadDir,
        @DefaultValue("2GB") DataSize maxUploadSize, @DefaultValue("8MB") DataSize partSize,
        @DefaultValue("5GB") DataSize minFreeSpace, @DefaultValue("24h") Duration uploadTtl) {

    public SnapshotProperties {
        dir = dir == null ? "" : dir.strip();
        hostDir = hostDir == null || hostDir.isBlank() ? dir : hostDir.strip();
        uploadDir = uploadDir == null ? "" : uploadDir.strip();
        if (maxUploadSize.toBytes() <= 0 || partSize.toBytes() <= 0) {
            throw new IllegalArgumentException("qopt.snapshots.max-upload-size and part-size must be positive");
        }
    }

    /** The folder, or empty when none is configured. */
    public Optional<Path> folder() {
        return dir.isEmpty() ? Optional.empty() : Optional.of(Path.of(dir));
    }

    /** The folder of the uploaded files, or empty when uploads are off. */
    public Optional<Path> uploadFolder() {
        return uploadDir.isEmpty() ? Optional.empty() : Optional.of(Path.of(uploadDir));
    }
}
