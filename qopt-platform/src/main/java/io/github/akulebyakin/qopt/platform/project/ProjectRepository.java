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

    Project insert(String name, byte[] tokenSha256) {
        return jdbc.queryForObject(
                "INSERT INTO project (name, token_sha256) VALUES (?, ?) RETURNING id, name, created_at",
                ProjectRepository::mapProject, name, tokenSha256);
    }

    List<Project> findAll() {
        return jdbc.query("SELECT id, name, created_at FROM project ORDER BY name", ProjectRepository::mapProject);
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
