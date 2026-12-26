package io.github.akulebyakin.qopt.worker.copy;

import java.nio.file.Path;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The folders with the registered {@code pg_dump -Fc} files, both mounted read-only into the worker: the one an
 * operator fills ({@code qopt.snapshots.dir}, ADR 0010) and the one with the files uploaded through the web interface
 * ({@code qopt.snapshots.upload-dir}, ADR 0078). The worker never registers files; it only reads the ones the API
 * registered.
 */
@Component
public class SnapshotFolder {

    private final String folder;
    private final String uploads;

    @Autowired
    public SnapshotFolder(@Value("${qopt.snapshots.dir:}") String folder,
                          @Value("${qopt.snapshots.upload-dir:}") String uploads) {
        this.folder = folder == null ? "" : folder.strip();
        this.uploads = uploads == null ? "" : uploads.strip();
    }

    public SnapshotFolder(String folder) {
        this(folder, "");
    }

    /** The configured folder, or empty when none is set on this server. */
    public Optional<Path> folder() {
        return folder.isEmpty() ? Optional.empty() : Optional.of(Path.of(folder));
    }

    /** The folder of the uploaded files, or empty when none is set on this server. */
    public Optional<Path> uploads() {
        return uploads.isEmpty() ? Optional.empty() : Optional.of(Path.of(uploads));
    }
}
