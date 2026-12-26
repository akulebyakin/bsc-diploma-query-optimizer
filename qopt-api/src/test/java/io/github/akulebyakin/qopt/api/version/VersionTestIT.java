package io.github.akulebyakin.qopt.api.version;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Operations {@code listVersionTests} and {@code getVersionTests} on PostgreSQL (ADR 0091). */
class VersionTestIT extends AbstractApiIT {

    private static final String RESULT = "/version-tests/result?before=1.4.0&after=1.5.0";
    private static final String LINES = "select * from order_line where order_id in (?,?)";
    private static final String CUSTOMERS = "select * from customer where id = ?";

    final PlatformFixtures fixtures = new PlatformFixtures();
    long developer;
    long project;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
    }

    @Test
    void listsTheNewestTestOfEachScenarioAnotherResultFirst() throws Exception {
        test("GET /orders", "All orders", "FASTER", 0.5, "3 hours", LINES);
        test("GET /orders", "All orders", "NO_DIFFERENCE", 1, "2 hours", LINES);
        test("GET /orders", "One customer", "DIFFERENT_RESULT", 0.2, "2 hours", LINES);
        test("JOB InvoiceJob.sendPending", null, "INCONCLUSIVE", 1.04, "3 hours", LINES);
        test("JOB InvoiceJob.sendPending", null, "SLOWER", 1.8, "1 hour", LINES);

        read(RESULT).andExpect(status().isOk())
                .andExpect(jsonPath("$.evidence").value("VERIFIED_IN_A_TEST"))
                .andExpect(jsonPath("$.tests[*].outcome").value(contains("DIFFERENT_RESULT", "SLOWER", "NO_DIFFERENCE")))
                .andExpect(jsonPath("$.tests[0].scenario").value("One customer"))
                .andExpect(jsonPath("$.tests[0].differentFields").value(contains("response total")))
                .andExpect(jsonPath("$.tests[1].scenario").doesNotExist())
                .andExpect(jsonPath("$.tests[1].time.ratio").value(1.8))
                .andExpect(jsonPath("$.tests[1].before.rowsReadPerRun").value(12.0))
                .andExpect(jsonPath("$.tests[1].after.rowsReadPerRun").doesNotExist())
                .andExpect(jsonPath("$.tests[1].changedStatements[0].after").value(9));
        read("/version-tests").andExpect(jsonPath("$.items").value(hasSize(1)))
                .andExpect(jsonPath("$.items[0].before").value("1.4.0"))
                .andExpect(jsonPath("$.items[0].scenarios").value(3));
    }

    @Test
    void namesTheRecordedWorkThatUsesAChangedQueryUntested() throws Exception {
        test("GET /orders", null, "SLOWER", 1.8, "1 hour", LINES);
        test("GET /orders/{id}", null, "SLOWER", 1.8, "1 hour", LINES);
        recorded(project, "GET /orders", LINES);
        recorded(project, "GET /orders/{id}", LINES);
        // the same query with a longer list
        recorded(project, "POST /orders/{id}/ship", "select * from order_line where order_id in (?,?,?,?)");
        recorded(project, "KAFKA PaymentListener.onPaid", LINES);
        recorded(project, "KAFKA PaymentListener.onPaid", LINES);
        recorded(project, "GET /customers", CUSTOMERS);
        recorded(project, null, LINES);
        recorded(fixtures.project(), "GET /other-project", LINES);

        read(RESULT).andExpect(jsonPath("$.notTested").value(contains("KAFKA PaymentListener.onPaid",
                "POST /orders/{id}/ship")));
    }

    @Test
    void aQueryThatOnlyAnOlderTestChangedDoesNotCount() throws Exception {
        test("GET /orders", null, "SLOWER", 1.8, "2 hours", CUSTOMERS);
        test("GET /orders", null, "SLOWER", 1.8, "1 hour", LINES);
        recorded(project, "GET /customers", CUSTOMERS);

        read(RESULT).andExpect(jsonPath("$.notTested").value(hasSize(0)));
    }

    @Test
    void versionsWithoutTestsAndUnknownProjects() throws Exception {
        read(RESULT).andExpect(status().isOk()).andExpect(jsonPath("$.tests").value(hasSize(0)))
                .andExpect(jsonPath("$.notTested").value(hasSize(0)));
        read("/version-tests").andExpect(jsonPath("$.items").value(hasSize(0)));
        read("/version-tests/result?before=1.4.0").andExpect(status().is4xxClientError());
        project = 987_654_321L;
        read(RESULT).andExpect(status().isNotFound());
        read("/version-tests").andExpect(status().isNotFound());
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(URI.create("/api/v1/projects/" + project + path))
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    /** A test as the ingest service stores it. */
    private void test(String measure, String scenario, String outcome, double ratio, String age, String changed) {
        String report = """
                {"protocolVersion": 1, "time": {"ratio": %s, "ciLower": 0.1, "ciUpper": 2},
                 "differentFields": %s, "notCompared": [],
                 "before": {"runs": 20, "statementsPerRun": 1, "databaseMs": 2, "responseMs": 3, "rowsReadPerRun": 12},
                 "after": {"runs": 20, "statementsPerRun": 9, "databaseMs": 2, "responseMs": 3, "rowsReadPerRun": null},
                 "changedStatements": [{"sql": "%s", "before": 0, "after": 9}]}""".formatted(ratio,
                "DIFFERENT_RESULT".equals(outcome) ? "[\"response total\"]" : "[]", changed);
        fixtures.admin().update("""
                INSERT INTO version_test (project_id, tested_at, before_version, after_version, measure, scenario,
                                          outcome, changed_fingerprints, report)
                VALUES (?, now() - ?::interval, '1.4.0', '1.5.0', ?, ?, ?, ARRAY[?], ?::jsonb)""", project, age, measure,
                scenario, outcome, StatementFingerprint.of(changed), report);
    }

    /** One execution of a statement in the project, as the ingest service stores it. */
    private void recorded(long owner, String work, String sql) {
        JdbcTemplate db = fixtures.admin();
        Long endpoint = null;
        if (work != null) {
            db.update("INSERT INTO endpoint (project_id, name) VALUES (?, ?) ON CONFLICT DO NOTHING", owner, work);
            endpoint = db.queryForObject("SELECT id FROM endpoint WHERE project_id = ? AND name = ?", Long.class, owner,
                    work);
        }
        String fingerprintSql = StatementFingerprint.normalize(sql);
        db.update("INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql) VALUES (?, ?, ?) "
                + "ON CONFLICT DO NOTHING", owner, StatementFingerprint.of(sql), fingerprintSql);
        db.update("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT ?, ?, ?, id FROM query_fingerprint WHERE project_id = ? AND fingerprint = ?
                ON CONFLICT DO NOTHING""", owner, StatementFingerprint.sha256(sql), sql, owner,
                StatementFingerprint.of(sql));
        Long batch = db.queryForObject("""
                INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, collector_version,
                                          dropped_events, statement_count)
                VALUES (?, now(), 1, 'shop', '1', 0, 1) RETURNING id""", Long.class, owner);
        db.update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, started_at,
                                             duration_ns, success)
                SELECT ?, ?, id, ?, now(), 1000, true FROM statement_text WHERE project_id = ? AND sql_sha256 = ?""",
                owner, batch, endpoint, owner, StatementFingerprint.sha256(sql));
    }
}
