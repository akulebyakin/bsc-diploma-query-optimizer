package io.github.akulebyakin.qopt.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** V55 (ADR 0114): a fixed problem keeps the numbers of the version that had the fix. Needs Docker. */
class FixedNumbersMigrationIT extends AbstractMigratedDatabaseIT {

    @Test
    void aMixOfTwoVersionsIsCountedAgainForTheFirstOne() {
        String url = createPlatformDatabase("qopt_v55_from_v54");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("54").load().migrate();
        JdbcTemplate db = adminJdbcFor(url);
        db.update("INSERT INTO project (name, token_sha256, token_hint) VALUES ('petclinic', decode(repeat('ab', 32),"
                + " 'hex'), 'abab')");
        db.update("INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)"
                + " SELECT id, repeat('f', 64), 'select 1' FROM project");
        db.update("INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)"
                + " SELECT project_id, fingerprint, fingerprint_sql, id FROM query_fingerprint");
        db.update("INSERT INTO endpoint (project_id, name) SELECT project.id, e.name FROM project,"
                + " unnest(array['POST /import', 'GET /owners', 'GET /old']) AS e(name)");
        // the fix came with the start at 10:00 and was gone after the one at 12:00; somebody looked at 13:00
        start(db, "10:00");
        start(db, "12:00");
        request(db, "POST /import", "r1", "10:30", 1);
        request(db, "POST /import", "r2", "12:30", 12);
        request(db, "GET /owners", "r3", "10:30", 1);
        fixed(db, "POST /import", "13:00", 2, 13);
        fixed(db, "GET /owners", "11:00", 5, 9);
        fixed(db, "GET /old", "13:00", 2, 13);

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(db.queryForList("""
                SELECT concat_ws(' ', e.name, i.after_requests, i.after_statements, i.after_executions,
                                 i.after_duration_ns)
                  FROM fix_plan_item i JOIN problem p ON p.id = i.problem_id JOIN endpoint e ON e.id = p.endpoint_id
                 ORDER BY i.id""", String.class))
                .as("a mix; seen before the second start; its requests are gone")
                .containsExactly("POST /import 1 1 1 1000", "GET /owners 5 9 9 9000", "GET /old 2 13 13 13000");
    }

    private static void start(JdbcTemplate db, String time) {
        db.update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,"
                + " entity_count, report) SELECT id, CAST(? AS timestamptz), now(), 'app', '1', 0, '{}' FROM project",
                at(time));
    }

    private static void request(JdbcTemplate db, String endpoint, String request, String time, int statements) {
        db.update("""
                WITH b AS (
                    INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, collector_version,
                                              dropped_events, statement_count)
                    SELECT id, now(), 1, 'petclinic', '0.1.0', 0, ? FROM project RETURNING id, project_id)
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, request_id,
                                             started_at, duration_ns, success)
                SELECT b.project_id, b.id, t.id, e.id, ?, CAST(? AS timestamptz), 1000, true
                  FROM b, statement_text t, endpoint e, generate_series(1, ?) WHERE e.name = ?""",
                statements, request, at(time), statements, endpoint);
    }

    private static void fixed(JdbcTemplate db, String endpoint, String time, int requests, int statements) {
        db.update("INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id)"
                + " SELECT e.project_id, lpad(e.id::text, 64, '0'), 'WRITE_ONE_BY_ONE', f.id, e.id"
                + " FROM endpoint e, query_fingerprint f WHERE e.name = ?", endpoint);
        db.update("""
                INSERT INTO fix_plan_item (project_id, problem_id, code_changed_at, before_requests, before_statements,
                                           before_executions, before_duration_ns, fixed_at, after_requests,
                                           after_statements, after_executions, after_duration_ns)
                SELECT project_id, id, CAST(? AS timestamptz), 1, 12, 12, 12000, CAST(? AS timestamptz), ?, ?, ?, ?
                  FROM problem ORDER BY id DESC LIMIT 1""",
                at("09:00"), at(time), requests, statements, statements, statements * 1000L);
    }

    private static String at(String time) {
        return "2026-12-29T" + time + ":00Z";
    }
}
