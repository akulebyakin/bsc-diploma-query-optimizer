package io.github.akulebyakin.qopt.platform.project;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ProjectRepository {

    private final JdbcTemplate jdbc;

    ProjectRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Project insert(String name, byte[] tokenSha256, String tokenHint, Long createdByUserId) {
        return jdbc.queryForObject("""
                INSERT INTO project (name, token_sha256, token_hint, created_by_user_id) VALUES (?, ?, ?, ?)
                RETURNING id, name, created_at""",
                ProjectRepository::mapProject, name, tokenSha256, tokenHint, createdByUserId);
    }

    /** Replaces the access key; returns false if the project does not exist. */
    boolean replaceToken(long projectId, byte[] tokenSha256, String tokenHint) {
        return jdbc.update("""
                UPDATE project SET token_sha256 = ?, token_hint = ?, token_created_at = now(), updated_at = now()
                WHERE id = ?""", tokenSha256, tokenHint, projectId) == 1;
    }

    Optional<Project> find(long projectId) {
        return jdbc.query("SELECT id, name, created_at FROM project WHERE id = ?", ProjectRepository::mapProject,
                projectId).stream().findFirst();
    }

    Optional<ProjectService.KeyInfo> keyInfo(long projectId) {
        return jdbc.query("SELECT token_hint, token_created_at FROM project WHERE id = ?",
                (rs, n) -> new ProjectService.KeyInfo(rs.getString(1), rs.getTimestamp(2).toInstant()), projectId)
                .stream().findFirst();
    }

    List<ProjectService.Overview> overview() {
        return jdbc.query("""
                SELECT p.id, p.name, p.created_at,
                       (SELECT count(*) FROM statement_event e
                        WHERE e.project_id = p.id AND e.started_at >= now() - interval '24 hours') AS queries,
                       (SELECT count(*) FROM problem pr WHERE pr.project_id = p.id AND pr.status = 'OPEN') AS open
                FROM project p ORDER BY lower(p.name)""",
                (rs, n) -> new ProjectService.Overview(mapProject(rs, n), rs.getLong("queries"), rs.getLong("open")));
    }

    ProjectService.Arrival arrival(long projectId) {
        return jdbc.queryForObject("""
                SELECT count(*), count(DISTINCT endpoint_id) FROM statement_event WHERE project_id = ?""",
                (rs, n) -> new ProjectService.Arrival(rs.getLong(1), rs.getLong(2)), projectId);
    }

    List<Project> findAll() {
        return jdbc.query("SELECT id, name, created_at FROM project ORDER BY lower(name)", ProjectRepository::mapProject);
    }

    /** Project id and stored digest for a token digest; the caller re-checks the digest in constant time. */
    Optional<StoredToken> findByTokenSha256(byte[] tokenSha256) {
        return jdbc.query("SELECT id, token_sha256 FROM project WHERE token_sha256 = ?",
                (rs, n) -> new StoredToken(rs.getLong("id"), rs.getBytes("token_sha256")), tokenSha256)
                .stream().findFirst();
    }

    record StoredToken(long projectId, byte[] tokenSha256) {
    }

    private static Project mapProject(ResultSet rs, int rowNum) throws SQLException {
        Timestamp createdAt = rs.getTimestamp("created_at");
        return new Project(rs.getLong("id"), rs.getString("name"), createdAt.toInstant());
    }
}
