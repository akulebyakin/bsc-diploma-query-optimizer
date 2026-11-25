package io.github.akulebyakin.qopt.api.snapshot.service;

import java.nio.file.Path;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the database copies ({@code qopt.snapshots.*}, ADR 0010).
 *
 * @param dir folder on the server with the {@code pg_dump -Fc} files, mounted read-only into this service and the
 *            worker ({@code QOPT_SNAPSHOT_DIR}); empty = adding copies is not set up (I-10)
 */
@ConfigurationProperties("qopt.snapshots")
public record SnapshotProperties(String dir) {

    public SnapshotProperties {
        dir = dir == null ? "" : dir.strip();
    }

    /** The folder, or empty when none is configured. */
    public Optional<Path> folder() {
        return dir.isEmpty() ? Optional.empty() : Optional.of(Path.of(dir));
    }
}
