package io.github.akulebyakin.qopt.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The Java step V7_1 of the workload normalisation (GitHub issue #45) on a database at V6 that holds statements in
 * the old wide form: every distinct SQL text gets one {@code statement_text}, texts that differ only in whitespace,
 * case or IN-list length share one {@code query_fingerprint}, and every statement is linked to its text. More than
 * one JDBC batch (500 rows) of texts is used. Needs Docker.
 */
class WorkloadDataMigrationIT extends AbstractMigratedDatabaseIT {

    private static final int GENERATED_TEXTS = 600;

    @Test
    void databaseAtV6WithStatementsMigratesToSharedTextsAndFingerprints() throws Exception {
        String url = createPlatformDatabase("qopt_v71_from_v6");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("6").load().migrate();
        JdbcTemplate old = adminJdbcFor(url);
        old.update("INSERT INTO project (name, token_sha256) VALUES ('petclinic', decode(repeat('ab', 32), 'hex'))");
        long project = old.queryForObject("SELECT id FROM project", Long.class);
        long batch = old.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, now(), now(), 1, 'petclinic', '0.1.0', 0, 0) RETURNING id""", Long.class, project);
        List<String> sameFingerprint = List.of(
                "select * from visits where pet_id in (?, ?)",
                "SELECT * FROM visits WHERE pet_id IN (?, ?, ?)",
                "select *  from visits where pet_id in (?)");
        for (String sql : sameFingerprint) {
            insertStatement(old, project, batch, sql);
            insertStatement(old, project, batch, sql); // a repeated statement shares the text
        }
        old.update("""
                INSERT INTO statement_event (project_id, batch_id, request_id, endpoint, started_at, duration_ns,
                    normalized_sql, params, batch_size, success)
                SELECT ?, ?, 'req-' || g, 'GET /owners', now() - g * interval '1 second', 1000,
                       'select * from owners where id = ? and ' || g || ' = ?', '[]'::jsonb, 1, true
                FROM generate_series(1, ?) g""", project, batch, GENERATED_TEXTS);
        int statements = old.queryForObject("SELECT count(*) FROM statement_event", Integer.class);

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(old.queryForObject("SELECT count(*) FROM statement_event", Integer.class)).isEqualTo(statements);
        assertThat(old.queryForObject("SELECT count(*) FROM statement_event WHERE statement_text_id IS NULL",
                Integer.class)).isZero();
        assertThat(old.queryForObject("SELECT count(*) FROM statement_text", Integer.class))
                .isEqualTo(sameFingerprint.size() + GENERATED_TEXTS);
        assertThat(old.queryForObject("SELECT count(*) FROM query_fingerprint", Integer.class))
                .isEqualTo(1 + GENERATED_TEXTS);
        Map<String, Object> visits = old.queryForMap("""
                SELECT f.fingerprint, f.fingerprint_sql, count(t.id) AS texts
                FROM query_fingerprint f JOIN statement_text t ON t.fingerprint_id = f.id
                WHERE f.fingerprint_sql LIKE '%visits%' GROUP BY f.id""");
        assertThat(visits).containsEntry("fingerprint_sql", "select * from visits where pet_id in (?)")
                .containsEntry("fingerprint", sha256("select * from visits where pet_id in (?)"))
                .containsEntry("texts", 3L);
        // a Java migration has no checksum (ADR 0028): Flyway cannot see the frozen copy that replaced the call
        assertThat(old.queryForObject("SELECT checksum FROM flyway_schema_history WHERE version = '7.1'",
                Integer.class)).isNull();
        assertThat(old.queryForObject("""
                SELECT count(*) FROM statement_text WHERE sql_sha256 <> encode(sha256(convert_to(normalized_sql,
                'UTF8')), 'hex')""", Integer.class)).isZero();
    }

    private static void insertStatement(JdbcTemplate db, long project, long batch, String sql) {
        db.update("""
                INSERT INTO statement_event (project_id, batch_id, request_id, endpoint, started_at, duration_ns,
                    normalized_sql, params, batch_size, success)
                VALUES (?, ?, 'req-visits', 'GET /owners', now(), 1000, ?, '[]'::jsonb, 1, true)""",
                project, batch, sql);
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
