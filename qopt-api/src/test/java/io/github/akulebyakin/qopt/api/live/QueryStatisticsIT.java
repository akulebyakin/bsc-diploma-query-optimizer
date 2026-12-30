package io.github.akulebyakin.qopt.api.live;

import static org.hamcrest.Matchers.both;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures.Suggestion;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Operation {@code getQueryStatistics} on PostgreSQL: origins, order, filters and both tables (ADR 0112). */
class QueryStatisticsIT extends AbstractApiIT {

    private static final String OWNERS = "select * from owners where last_name = ?";
    private static final String VISITS = "select * from visits where id = ?";
    private static final String INVOICE = "insert into invoices values (?)";
    private static final String PING = "select 1";

    final PlatformFixtures fixtures = new PlatformFixtures();
    long developer;
    long project;
    long batch;
    long tests;
    Suggestion problem;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
        problem = fixtures.suggestion(project, OWNERS);
        batch = batch("APPLICATION");
        tests = batch("TESTS");
        // 10, 20, ..., 200 ms: 2100 ms in total
        statements(batch, problem.endpoint(), OWNERS, "2 minutes", 20, "g * 10000000", true, "g");
        statements(batch, "KAFKA VisitListener.onVisit", VISITS, "2 minutes", 30, "2000000", true, "1");
        statements(tests, "KAFKA VisitListener.onVisit", VISITS, "2 minutes", 10, "2000000", false, "NULL");
        statements(batch, "ACTIVITY Billing/CreateInvoice", INVOICE, "2 minutes", 1, "300000000", true, "NULL");
        statements(batch, null, PING, "2 minutes", 1, "1000000", true, "1");
        rebuild();
    }

    @Test
    void theOriginsShareTheWholeTime() throws Exception {
        for (String period : new String[] {"5m", "24h", "7d", "all"}) {
            statistics("?period=" + period)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total.executions").value(62))
                    .andExpect(jsonPath("$.total.failed").value(10))
                    .andExpect(jsonPath("$.total.totalMs").value(2481.0))
                    .andExpect(jsonPath("$.total.meanMs").value(closeTo(2481 / 62.0, 0.001)))
                    .andExpect(jsonPath("$.total.maxMs").value(300.0))
                    .andExpect(jsonPath("$.series[0].executions").value(62))
                    .andExpect(jsonPath("$.series[0].failed").value(10))
                    .andExpect(jsonPath("$.origins[*].origin").value(contains("HTTP", "TEMPORAL", "KAFKA", "OTHER")))
                    .andExpect(jsonPath("$.origins[*].figures.totalMs").value(contains(2100.0, 300.0, 80.0, 1.0)))
                    // the 19th of 20 executions; the histogram keeps the ends of each bucket
                    .andExpect(jsonPath("$.origins[0].figures.p95Ms").value(closeTo(190, 5)))
                    .andExpect(jsonPath("$.origins[2].series[0].totalMs").value(80.0))
                    .andExpect(jsonPath("$.origins[2].endpoints[*].name").value(contains("KAFKA VisitListener.onVisit")))
                    .andExpect(jsonPath("$.origins[2].endpoints[0].figures.failed").value(10))
                    .andExpect(jsonPath("$.origins[3].endpoints[0].name").doesNotExist());
        }
    }

    @Test
    void aQueryHasItsFiguresPlaceAndProblem() throws Exception {
        statistics("?period=1h")
                .andExpect(jsonPath("$.omittedQueries").value(0))
                .andExpect(jsonPath("$.queries[*].query").value(contains(OWNERS, INVOICE, VISITS, PING)))
                .andExpect(jsonPath("$.queries[0].origin").value("HTTP"))
                .andExpect(jsonPath("$.queries[0].endpoint").value(problem.endpoint()))
                .andExpect(jsonPath("$.queries[0].placeInCode").value("Dao.read:41"))
                .andExpect(jsonPath("$.queries[0].figures.executions").value(20))
                .andExpect(jsonPath("$.queries[0].figures.meanMs").value(105.0))
                .andExpect(jsonPath("$.queries[0].rowsRead").value(10.5))
                .andExpect(jsonPath("$.queries[0].problems").value(hasSize(1)))
                .andExpect(jsonPath("$.queries[0].problems[0].id").value(problem.problemId()))
                .andExpect(jsonPath("$.queries[1].rowsRead").doesNotExist())
                .andExpect(jsonPath("$.queries[1].problems").value(hasSize(0)))
                // counted for 30 of 40 executions
                .andExpect(jsonPath("$.queries[2].rowsRead").value(1.0))
                .andExpect(jsonPath("$.queries[3].endpoint").doesNotExist())
                .andExpect(jsonPath("$.queries[3].placeInCode").doesNotExist());
    }

    @Test
    void theOrderAndTheFiltersOfTheQueries() throws Exception {
        statistics("?sort=SLOWEST").andExpect(jsonPath("$.queries[*].query").value(contains(INVOICE, OWNERS, VISITS, PING)));
        statistics("?sort=FREQUENT").andExpect(jsonPath("$.queries[0].query").value(VISITS));
        statistics("?origin=KAFKA")
                .andExpect(jsonPath("$.queries[*].query").value(contains(VISITS)))
                // the whole stays, so that the part can be compared with it
                .andExpect(jsonPath("$.origins").value(hasSize(4)));
        statistics("?origin=OTHER").andExpect(jsonPath("$.queries[*].query").value(contains(PING)));
        statistics("?origin=JOB").andExpect(jsonPath("$.queries").value(hasSize(0)))
                .andExpect(jsonPath("$.omittedQueries").value(0));
        statistics("?endpoint=" + problem.endpoint()).andExpect(jsonPath("$.queries[*].query").value(contains(OWNERS)));
        statistics("?source=TESTS").andExpect(jsonPath("$.total.executions").value(10));
        statistics("?source=TESTS&period=5m").andExpect(jsonPath("$.total.executions").value(10));
        for (String wrong : new String[] {"period=2w", "source=CI", "origin=LISTENER", "sort=NAME"}) {
            statistics("?" + wrong).andExpect(status().isUnprocessableContent());
        }
    }

    @Test
    void aLongListIsCutAndSaysHowMuchIsMissing() throws Exception {
        for (int i = 0; i < 52; i++) {
            statements(batch, "JOB Report.run", "select " + (char) ('a' + i % 26) + i + " from t", "3 days", 1, "1000",
                    true, "1");
        }
        rebuild();
        statistics("?period=7d&origin=JOB").andExpect(jsonPath("$.queries").value(hasSize(50)))
                .andExpect(jsonPath("$.omittedQueries").value(2));
        statistics("?period=24h&origin=JOB").andExpect(jsonPath("$.queries").value(hasSize(0)));
    }

    @Test
    void theLastMinuteOrTheOneBeforeTheLastExecutionHasSingleExecutions() throws Exception {
        // nothing in the last minute: the one that ends with the last execution
        statistics("?period=24h")
                .andExpect(jsonPath("$.latest.executions").value(62))
                .andExpect(jsonPath("$.latest.shown").value(hasSize(62)));
        statements(batch, "JOB Report.run", PING, "10 seconds", 1, "7000000", false, "1");
        rebuild();
        statistics("?period=24h")
                .andExpect(jsonPath("$.latest.executions").value(1))
                .andExpect(jsonPath("$.latest.shown[0].durationMs").value(7.0))
                .andExpect(jsonPath("$.latest.shown[0].failed").value(true))
                .andExpect(jsonPath("$.latest.shown[0].queryIndex").value(0))
                .andExpect(jsonPath("$.latest.queries[0].query").value(PING))
                .andExpect(jsonPath("$.latest.queries[0].origin").value("JOB"))
                .andExpect(jsonPath("$.latest.queries[0].endpoint").value("JOB Report.run"));
        statistics("?origin=KAFKA&source=TESTS").andExpect(jsonPath("$.latest.executions").value(10))
                .andExpect(jsonPath("$.latest.queries[*].query").value(contains(VISITS)));
        statistics("?origin=OTHER").andExpect(jsonPath("$.latest.queries[0].endpoint").doesNotExist());
        statistics("?origin=RABBIT").andExpect(jsonPath("$.latest.shown").value(hasSize(0)));
    }

    @Test
    void aBusyMinuteIsASampleWithEverySlowExecution() throws Exception {
        statements(batch, "JOB Report.run", PING, "20 seconds", 3000, "1000000 + g", true, "1");
        statements(batch, "JOB Report.run", INVOICE, "20 seconds", 1, "900000000", true, "1");
        statistics("?origin=JOB")
                .andExpect(jsonPath("$.latest.executions").value(3001))
                .andExpect(jsonPath("$.latest.shown.length()").value(both(greaterThan(300)).and(lessThan(600))))
                .andExpect(jsonPath("$.latest.shown[?(@.durationMs == 900.0)]").value(hasSize(1)));
    }

    /** ADR 0113: from the single requests and from the hourly totals. */
    @Test
    void outcomesOfRunsAndTheKafkaLag() throws Exception {
        statistics("").andExpect(jsonPath("$.runs").value(hasSize(0))).andExpect(jsonPath("$.queues").value(hasSize(0)));
        run("h1", "GET /pay", "APPLICATION", "false, 200, NULL, NULL");
        run("h2", "GET /pay", "APPLICATION", "true, 503, NULL, NULL");
        run("h3", "GET /pay", "TESTS", "true, 500, NULL, NULL");
        run("h4", "GET /pay", "APPLICATION", "NULL, NULL, NULL, NULL");
        run("a1", "ACTIVITY Billing/Send", "APPLICATION", "false, NULL, 2, 40000000");
        run("a2", "ACTIVITY Billing/Send", "APPLICATION", "false, NULL, 1, 20000000");
        lag("orders", 30, "1 minute");
        lag("mail", 2, "1 minute");
        lag("old", 99, "10 minutes");
        fixtures.admin().query("SELECT rebuild_endpoint_hourly(?)", rs -> { }, project);
        for (String period : new String[] {"5m", "24h"}) {
            statistics("?period=" + period)
                    .andExpect(jsonPath("$.runs[*].origin").value(contains("HTTP", "TEMPORAL")))
                    .andExpect(jsonPath("$.runs[*].runs").value(contains(3, 2)))
                    .andExpect(jsonPath("$.runs[*].failed").value(contains(2, 0)))
                    .andExpect(jsonPath("$.runs[*].retried").value(contains(0, 1)))
                    .andExpect(jsonPath("$.runs[0].meanWaitMs").doesNotExist())
                    .andExpect(jsonPath("$.runs[1].meanWaitMs").value(30.0))
                    .andExpect(jsonPath("$.queues[*].topic").value(contains("orders", "mail")))
                    .andExpect(jsonPath("$.queues[0].messages").value(30));
            statistics("?source=APPLICATION&period=" + period).andExpect(jsonPath("$.runs[0].failed").value(1));
        }
        mvc.perform(get("/api/v1/projects/" + project + "/live/analytics?period=24h")
                        .with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.endpoints[?(@.name == 'GET /pay')].failedRequests").value(contains(2)))
                .andExpect(jsonPath("$.endpoints[?(@.name == 'ACTIVITY Billing/Send')].failedRequests").value(contains(0)));
    }

    /** @param outcome values of failed, http_status, attempt and waited_ns */
    private void run(String id, String endpoint, String source, String outcome) {
        fixtures.admin().update("INSERT INTO endpoint (project_id, name) VALUES (?, ?) ON CONFLICT DO NOTHING", project,
                endpoint);
        fixtures.admin().update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                           database_ns, statement_count, failed, http_status, attempt, waited_ns)
                SELECT project_id, ?, id, ?, now() - interval '2 minutes', 5000000, 0, 0, %s
                  FROM endpoint WHERE project_id = ? AND name = ?""".formatted(outcome), id, source, project, endpoint);
    }

    private void lag(String topic, long messages, String age) {
        fixtures.admin().update("INSERT INTO kafka_lag VALUES (?, 'billing', ?, ?, now() - interval '" + age + "')",
                project, topic, messages);
    }

    @Test
    void aProjectWithoutStatementsAnswersEmpty() throws Exception {
        project = fixtures.project();
        statistics("").andExpect(status().isOk())
                .andExpect(jsonPath("$.total.executions").value(0))
                .andExpect(jsonPath("$.total.meanMs").doesNotExist())
                .andExpect(jsonPath("$.origins").value(hasSize(0)))
                .andExpect(jsonPath("$.queries").value(hasSize(0)))
                .andExpect(jsonPath("$.latest.shown").value(hasSize(0)));
        project = 987_654_321L;
        statistics("").andExpect(status().isNotFound());
    }

    private ResultActions statistics(String query) throws Exception {
        return mvc.perform(get("/api/v1/projects/" + project + "/live/query-statistics" + query)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    private void rebuild() {
        fixtures.admin().query("SELECT rebuild_query_hourly(?)", rs -> { }, project);
    }

    private long batch(String source) {
        return fixtures.admin().queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count, source)
                VALUES (?, now(), now(), 1, 'petclinic', '0.14.0', 0, 1, ?) RETURNING id""", Long.class, project,
                source);
    }

    /** {@code count} executions as the ingest service stores them; a statement outside any work has no place. */
    private void statements(long batchId, String endpoint, String sql, String age, int count, String durationNs,
            boolean success, String rows) {
        fixtures.admin().update("INSERT INTO endpoint (project_id, name) SELECT ?, n FROM (VALUES (?)) v (n)"
                + " WHERE n IS NOT NULL ON CONFLICT DO NOTHING", project, endpoint);
        fixtures.admin().update("INSERT INTO code_location (project_id, class_name, method_name, line_number)"
                + " VALUES (?, 'org.example.Dao', 'read', 41) ON CONFLICT DO NOTHING", project);
        fixtures.admin().update("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                SELECT ?, encode(sha256(q::bytea), 'hex'), q FROM (VALUES (?)) v (q)
                 WHERE NOT EXISTS (SELECT 1 FROM statement_text WHERE project_id = ? AND normalized_sql = q)
                ON CONFLICT DO NOTHING""", project, sql, project);
        fixtures.admin().update("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT project_id, fingerprint, fingerprint_sql, id FROM query_fingerprint f
                 WHERE project_id = ? AND fingerprint_sql = ?
                   AND NOT EXISTS (SELECT 1 FROM statement_text t WHERE t.fingerprint_id = f.id)""", project, sql);
        fixtures.admin().update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id,
                                             started_at, duration_ns, success, rows_read)
                SELECT t.project_id, ?, t.id, e.id, CASE WHEN e.id IS NOT NULL THEN l.id END,
                       now() - interval '%s', %s, ?, %s
                  FROM statement_text t
                  JOIN code_location l ON l.project_id = t.project_id AND l.class_name = 'org.example.Dao'
                  LEFT JOIN endpoint e ON e.project_id = t.project_id AND e.name = ?
                 CROSS JOIN generate_series(1, ?) AS g
                 WHERE t.project_id = ? AND t.normalized_sql = ?""".formatted(age, durationNs, rows), batchId, success,
                endpoint, count, project, sql);
    }
}
