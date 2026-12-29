package io.github.akulebyakin.qopt.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** V53 (ADR 0112): statements stored before are in the hourly totals per query. Needs Docker. */
class QueryHourlyMigrationIT extends AbstractMigratedDatabaseIT {

    @Test
    void statementsStoredBeforeAreSummedUpWithTheSourceOfTheirRequest() {
        String url = createPlatformDatabase("qopt_v53_from_v52");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("52").load().migrate();
        JdbcTemplate db = adminJdbcFor(url);
        db.update("INSERT INTO project (name, token_sha256, token_hint) VALUES ('petclinic', decode(repeat('ab', 32),"
                + " 'hex'), 'abab')");
        db.update("INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)"
                + " SELECT id, repeat('f', 64), 'select 1' FROM project");
        db.update("INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)"
                + " SELECT project_id, fingerprint, fingerprint_sql, id FROM query_fingerprint");
        db.update("INSERT INTO endpoint (project_id, name) SELECT id, 'GET /owners' FROM project");
        batch(db, "TESTS", "r1");
        batch(db, "APPLICATION", "r2");

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(db.queryForList("SELECT source FROM ingest_batch ORDER BY id", String.class))
                .containsExactly("TESTS", "APPLICATION");
        assertThat(db.queryForList("""
                SELECT concat_ws(' ', coalesce(e.name, '-'), h.source, h.executions, h.failed, h.duration_ns)
                  FROM query_hourly h LEFT JOIN endpoint e ON e.id = h.endpoint_id""", String.class))
                .containsExactlyInAnyOrder("GET /owners TESTS 1 0 2000", "- TESTS 1 1 3000",
                        "GET /owners APPLICATION 1 0 2000", "- APPLICATION 1 1 3000");
    }

    /** A batch with one statement of a request and one failed statement outside a request. */
    private static void batch(JdbcTemplate db, String source, String request) {
        db.update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, database_ns,
                                           statement_count)
                SELECT project_id, ?, id, ?, '2026-12-01T10:00:00Z', 2000, 1 FROM endpoint""", request, source);
        db.update("""
                WITH b AS (
                    INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, collector_version,
                                              dropped_events, statement_count)
                    SELECT id, now(), 1, 'petclinic', '0.1.0', 0, 2 FROM project RETURNING id, project_id)
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, request_id,
                                             started_at, duration_ns, success)
                SELECT b.project_id, b.id, t.id, CASE WHEN ok THEN e.id END, CASE WHEN ok THEN ? END,
                       '2026-12-01T10:00:00Z', CASE WHEN ok THEN 2000 ELSE 3000 END, ok
                  FROM b, statement_text t, endpoint e, unnest(array[true, false]) ok""", request);
    }
}
