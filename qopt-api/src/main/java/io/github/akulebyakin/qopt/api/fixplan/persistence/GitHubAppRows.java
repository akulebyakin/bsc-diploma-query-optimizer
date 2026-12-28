package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.sql.Types;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Statements on {@code github_app}, which has one row at most (V48, ADR 0102). */
@Repository
public class GitHubAppRows {

    private final JdbcClient jdbc;

    public GitHubAppRows(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<GitHubAppRow> app() {
        return jdbc.sql("SELECT app_id, slug, client_id, client_secret_encrypted, private_key_encrypted FROM github_app")
                .query((rs, n) -> new GitHubAppRow(rs.getLong("app_id"), rs.getString("slug"),
                        rs.getString("client_id"), rs.getBytes("client_secret_encrypted"),
                        rs.getBytes("private_key_encrypted"))).optional();
    }

    /** Saves the App, or replaces it by another one. */
    public void save(GitHubAppRow app, Long userId) {
        jdbc.sql("""
                INSERT INTO github_app (app_id, slug, client_id, client_secret_encrypted, private_key_encrypted,
                                        created_by_user_id)
                VALUES (:app, :slug, :client, :secret, :key, :user)
                ON CONFLICT (id) DO UPDATE SET app_id = EXCLUDED.app_id, slug = EXCLUDED.slug,
                    client_id = EXCLUDED.client_id, client_secret_encrypted = EXCLUDED.client_secret_encrypted,
                    private_key_encrypted = EXCLUDED.private_key_encrypted,
                    created_by_user_id = EXCLUDED.created_by_user_id, created_at = now()""")
                .param("app", app.appId()).param("slug", app.slug()).param("client", app.clientId())
                .param("secret", app.clientSecretEncrypted(), Types.BINARY)
                .param("key", app.privateKeyEncrypted(), Types.BINARY).param("user", userId, Types.BIGINT).update();
    }
}
