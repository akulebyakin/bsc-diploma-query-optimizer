package io.github.akulebyakin.qopt.worker.analysis;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.worker.copy.CopyContainerProperties;
import io.github.akulebyakin.qopt.worker.copy.SnapshotFolder;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Chooses the analysis database of a run (ADR 0005, amendment "wave 3"):
 * <ol>
 *   <li>{@code qopt.analysis.jdbc-url}, when set, for every project: an override for tests and for a copy restored by
 *       hand;</li>
 *   <li>otherwise, with {@code qopt.analysis.restore-snapshot=true} (the worker's default), the project's latest
 *       registered snapshot, restored with {@code qopt-replay} into a fresh container per run;</li>
 *   <li>otherwise none: the run skips the full-scan step and says why.</li>
 * </ol>
 */
@Component
class SnapshotAnalysisCopies implements AnalysisCopies {

    private static final String NONE = "no analysis database configured: ";
    private static final String NEEDED = "; full-scan detection and index recommendations need a copy restored from a"
            + " snapshot";

    private final JdbcAnalysisDatabase configured;
    private final JdbcTemplate jdbc;
    private final SnapshotFolder folder;
    private final CopyContainerProperties container;
    private final AnalysisProperties properties;
    private final boolean restoreSnapshot;

    SnapshotAnalysisCopies(JdbcAnalysisDatabase configured, JdbcTemplate jdbc, SnapshotFolder folder,
                           CopyContainerProperties container, AnalysisProperties properties,
                           @Value("${qopt.analysis.restore-snapshot:true}") boolean restoreSnapshot) {
        this.configured = configured;
        this.jdbc = jdbc;
        this.folder = folder;
        this.container = container;
        this.properties = properties;
        this.restoreSnapshot = restoreSnapshot;
    }

    @Override
    public AnalysisDatabase forProject(long projectId) {
        if (configured.configured()) {
            return configured;
        }
        if (!restoreSnapshot) {
            return configured; // explains the missing qopt.analysis.jdbc-url
        }
        Optional<Snapshot> latest = latestSnapshot(projectId);
        if (latest.isEmpty()) {
            return new UnavailableAnalysisDatabase(NONE + "no database copy is registered for the project" + NEEDED);
        }
        boolean uploaded = latest.get().storedName() != null;
        Optional<Path> dir = uploaded ? folder.uploads() : folder.folder();
        if (dir.isEmpty()) {
            return new UnavailableAnalysisDatabase(NONE + "no folder for database copies is set on the server"
                    + (uploaded ? " (QOPT_SNAPSHOT_UPLOAD_DIR)" : " (QOPT_SNAPSHOT_DIR)") + NEEDED);
        }
        Path base = dir.get().toAbsolutePath().normalize();
        Path file = base.resolve(uploaded ? latest.get().storedName() : latest.get().fileName()).normalize();
        if (!base.equals(file.getParent()) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return new UnavailableAnalysisDatabase(NONE + "database copy file not found: "
                    + latest.get().fileName() + NEEDED);
        }
        return new RestoredAnalysisDatabase(latest.get().id(), file, container.toSettings(),
                properties.statementTimeout());
    }

    private record Snapshot(long id, String fileName, String storedName) {
    }

    private Optional<Snapshot> latestSnapshot(long projectId) {
        List<Snapshot> rows = jdbc.query("""
                SELECT id, file_name, stored_name FROM database_snapshot
                WHERE project_id = ? AND file_deleted_at IS NULL
                ORDER BY registered_at DESC, id DESC LIMIT 1""",
                (rs, n) -> new Snapshot(rs.getLong(1), rs.getString(2), rs.getString(3)), projectId);
        return rows.stream().findFirst();
    }
}
