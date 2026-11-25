package io.github.akulebyakin.qopt.worker.copy;

import java.nio.file.Path;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The folder with the registered {@code pg_dump -Fc} files ({@code qopt.snapshots.dir}, ADR 0010), mounted read-only
 * into the worker. The worker never registers files; it only reads the ones the API registered.
 */
@Component
public class SnapshotFolder {

    private final String folder;

    public SnapshotFolder(@Value("${qopt.snapshots.dir:}") String folder) {
        this.folder = folder == null ? "" : folder.strip();
    }

    /** The configured folder, or empty when none is set on this server. */
    public Optional<Path> folder() {
        return folder.isEmpty() ? Optional.empty() : Optional.of(Path.of(folder));
    }
}
