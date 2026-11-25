package io.github.akulebyakin.qopt.platform.verification;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.Objects;

/** Registered database snapshots ({@code database_snapshot}, ADR 0005): a {@code pg_dump} file per project. */
@Repository
public class SnapshotRepository {

    private final JdbcTemplate jdbc;

    SnapshotRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Registers a snapshot file and returns its id. The same file (same SHA-256) can be registered once per project;
     * a second registration fails with a unique violation.
     *
     * @param serverVersion major or major.minor version of the server the dump came from, e.g. {@code 18.0}
     * @param userId        user who registered it, or null
     */
    public long register(long projectId, String fileName, String sha256, long sizeBytes, String serverVersion,
                         Long userId) {
        return Objects.requireNonNull(jdbc.queryForObject("""
                INSERT INTO database_snapshot (project_id, file_name, file_sha256, size_bytes, server_version,
                                               registered_by_user_id)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                projectId, fileName, sha256, sizeBytes, serverVersion, userId), "INSERT ... RETURNING id returned no row");
    }
}
