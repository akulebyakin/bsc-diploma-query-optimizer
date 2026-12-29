package io.github.akulebyakin.qopt.api.live;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;

/** Operation {@code getRunQueries} on PostgreSQL: order, repeats, rare queries and the choice of runs (ADR 0101). */
class RunQueriesIT extends AbstractApiIT {

    private static final String OWNER = "select * from owners where id = ?";
    private static final String PETS = "select * from pets where owner_id = ?";
    private static final String VETS = "select * from vets where id = ?";
    private static final String LISTENER = "KAFKA VisitListener.onVisit";

    final PlatformFixtures fixtures = new PlatformFixtures();
    final Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    long developer;
    long project;
    long batch;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
        batch = fixtures.admin().queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, now(), now(), 1, 'petclinic', '0.14.0', 0, 1) RETURNING id""", Long.class, project);
        // three runs of 40, 50 and 400 ms: one owner, then its pets one by one; the slowest also reads a vet
        ownerRun("short", 40, 2, 60, "APPLICATION");
        ownerRun("middle", 50, 3, 50, "APPLICATION");
        ownerRun("long", 400, 4, 40, "TESTS");
        statement("long", LISTENER, VETS, 300, 8, 1L, null);
    }

    @Test
    void theTypicalRunListsItsQueriesInOrderWithRepeatsAsOneEntry() throws Exception {
        queries(LISTENER, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(3))
                .andExpect(jsonPath("$.recorded[*].choice").value(contains("TYPICAL", "SLOWEST")))
                .andExpect(jsonPath("$.recorded[0].durationMs").value(50.0))
                .andExpect(jsonPath("$.recorded[0].omittedQueries").value(0))
                .andExpect(jsonPath("$.recorded[0].queries[*].query").value(contains(OWNER, PETS)))
                .andExpect(jsonPath("$.recorded[0].queries[0].placeInCode").value("VisitListener.onVisit:41"))
                .andExpect(jsonPath("$.recorded[0].queries[0].bars").value(hasSize(1)))
                .andExpect(jsonPath("$.recorded[0].queries[0].bars[0].startMs").value(1.0))
                .andExpect(jsonPath("$.recorded[0].queries[0].bars[0].endMs").value(3.0))
                .andExpect(jsonPath("$.recorded[0].queries[1].executions").value(3))
                .andExpect(jsonPath("$.recorded[0].queries[1].durationMs").value(6.0))
                .andExpect(jsonPath("$.recorded[0].queries[1].rowsRead").value(5.0))
                .andExpect(jsonPath("$.recorded[0].queries[1].bars[*].startMs").value(contains(5.0, 10.0, 15.0)));
    }

    @Test
    void theSlowestRunIsThatOfThePeriodAndSource() throws Exception {
        queries(LISTENER, "")
                .andExpect(jsonPath("$.recorded[1].durationMs").value(400.0))
                .andExpect(jsonPath("$.recorded[1].queries[*].query").value(contains(OWNER, PETS, VETS)))
                .andExpect(jsonPath("$.recorded[1].queries[2].placeInCode").doesNotExist());
        queries(LISTENER, "&source=APPLICATION")
                .andExpect(jsonPath("$.runs").value(2))
                .andExpect(jsonPath("$.recorded[1].durationMs").value(50.0));
        // over a day: found through the hourly totals
        ownerRun("old", 900, 1, 3 * 24 * 60, "APPLICATION");
        fixtures.admin().query("SELECT rebuild_endpoint_hourly(?)", rs -> { }, project);
        queries(LISTENER, "&period=7d").andExpect(jsonPath("$.recorded[1].durationMs").value(900.0));
        queries(LISTENER, "&period=24h").andExpect(jsonPath("$.recorded[1].durationMs").value(400.0));
    }

    @Test
    void theLastRunsAreListedWithTheirTimeTheNewestFirst() throws Exception {
        queries(LISTENER, "")
                .andExpect(jsonPath("$.latest[*].durationMs").value(contains(400.0, 50.0, 40.0)))
                .andExpect(jsonPath("$.latest[0].startedAt").exists())
                .andExpect(jsonPath("$.latest[0].databaseMs").exists())
                .andExpect(jsonPath("$.latest[0].queries").exists());
        queries(LISTENER, "&source=APPLICATION")
                .andExpect(jsonPath("$.latest[*].durationMs").value(contains(50.0, 40.0)));
    }

    @Test
    void theAverageIsOverAllRunsAndTellsWhatIsRare() throws Exception {
        queries(LISTENER, "")
                .andExpect(jsonPath("$.average[*].query").value(contains(OWNER, PETS, VETS)))
                .andExpect(jsonPath("$.average[1].executions").value(3.0))
                .andExpect(jsonPath("$.average[1].shareOfRuns").value(1.0))
                .andExpect(jsonPath("$.average[1].durationMs").value(6.0))
                .andExpect(jsonPath("$.average[2].shareOfRuns").value(0.333))
                .andExpect(jsonPath("$.average[2].executions").value(1.0))
                // 8 ms in one of three runs
                .andExpect(jsonPath("$.average[2].durationMs").value(2.667))
                .andExpect(jsonPath("$.average[2].rowsRead").value(1.0));
    }

    @Test
    void executionsTooCloseToDrawAreOneBar() throws Exception {
        run("chatty", "GET /chatty", 4_000L, 30, "APPLICATION");
        for (int i = 0; i < 50; i++) {
            statement("chatty", "GET /chatty", PETS, 100 + i, 1, null, null);
        }
        // parts of 10 ms
        queries("GET /chatty", "")
                .andExpect(jsonPath("$.recorded[0].queries[0].executions").value(50))
                .andExpect(jsonPath("$.recorded[0].queries[0].durationMs").value(50.0))
                .andExpect(jsonPath("$.recorded[0].queries[0].rowsRead").doesNotExist())
                .andExpect(jsonPath("$.recorded[0].queries[0].bars").value(hasSize(5)))
                .andExpect(jsonPath("$.recorded[0].queries[0].bars[0].endMs").value(110.0));
    }

    @Test
    void workWithoutADurationIsOrderedByItsDatabaseTime() throws Exception {
        run("thread", "OTHER ReportThread.run", null, 30, "APPLICATION");
        statement("thread", "OTHER ReportThread.run", OWNER, 0, 2, 1L, null);
        queries("OTHER ReportThread.run", "&period=7d")
                .andExpect(jsonPath("$.recorded").value(hasSize(2)))
                .andExpect(jsonPath("$.recorded[1].durationMs").doesNotExist())
                .andExpect(jsonPath("$.recorded[1].queries").value(hasSize(1)));
    }

    @Test
    void anEndpointWithoutRunsIsEmptyAndWrongValuesAreRefused() throws Exception {
        queries("GET /nothing", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(0))
                .andExpect(jsonPath("$.average").value(hasSize(0)))
                .andExpect(jsonPath("$.recorded").value(hasSize(0)));
        queries(LISTENER, "&period=2w").andExpect(status().isUnprocessableContent());
        queries(LISTENER, "&source=CI").andExpect(status().isUnprocessableContent());
        mvc.perform(get("/api/v1/projects/{id}/live/queries", project)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER))).andExpect(status().isUnprocessableContent());
        project = 987_654_321L;
        queries(LISTENER, "").andExpect(status().isNotFound());
    }

    private ResultActions queries(String endpoint, String more) throws Exception {
        var request = get("/api/v1/projects/{id}/live/queries", project).param("endpoint", endpoint)
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER));
        for (String pair : more.split("&")) {
            if (!pair.isEmpty()) {
                request.param(pair.split("=")[0], pair.split("=")[1]);
            }
        }
        return mvc.perform(request);
    }

    private void ownerRun(String id, long durationMs, int pets, int minutesAgo, String source) {
        run(id, LISTENER, durationMs, minutesAgo, source);
        statement(id, LISTENER, OWNER, 1, 2, 1L, 41);
        for (int i = 0; i < pets; i++) {
            statement(id, LISTENER, PETS, 5 + 5 * i, 2, 5L, 44);
        }
    }

    private void run(String id, String endpoint, Long durationMs, int minutesAgo, String source) {
        fixtures.admin().update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                           database_ns, statement_count)
                VALUES (?, ?, ?, ?, ?, ?, 1000000, 1)""", project, id, endpoint(endpoint), source,
                Timestamp.from(now.minus(minutesAgo, ChronoUnit.MINUTES)),
                durationMs == null ? null : durationMs * 1_000_000);
    }

    private void statement(String run, String endpoint, String sql, int atMs, int durationMs, Long rows, Integer line) {
        fixtures.admin().update("""
                WITH fp AS (
                    INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                    VALUES (?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?)
                    ON CONFLICT ON CONSTRAINT query_fingerprint_uq
                    DO UPDATE SET fingerprint_sql = EXCLUDED.fingerprint_sql RETURNING id)
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT ?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?, id FROM fp
                ON CONFLICT DO NOTHING""", project, sql, sql, project, sql, sql);
        Long place = line == null ? null : fixtures.admin().queryForObject("""
                INSERT INTO code_location (project_id, class_name, method_name, line_number)
                VALUES (?, 'org.example.VisitListener', 'onVisit', ?)
                ON CONFLICT ON CONSTRAINT code_location_uq DO UPDATE SET line_number = EXCLUDED.line_number
                RETURNING id""", Long.class, project, line);
        fixtures.admin().update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id,
                                             request_id, started_at, duration_ns, params, batch_size, success, rows_read)
                SELECT ?, ?, t.id, ?, ?, r.request_id, r.started_at + make_interval(secs => ? / 1000.0), ?, '[]', 1,
                       true, ?
                  FROM statement_text t, request_event r
                 WHERE t.project_id = ? AND t.normalized_sql = ? AND r.project_id = ? AND r.request_id = ?""",
                project, batch, endpoint(endpoint), place, atMs, durationMs * 1_000_000L, rows, project, sql, project,
                run);
    }

    private long endpoint(String name) {
        return fixtures.admin().queryForObject("""
                INSERT INTO endpoint (project_id, name) VALUES (?, ?)
                ON CONFLICT ON CONSTRAINT endpoint_name_uq DO UPDATE SET name = EXCLUDED.name RETURNING id""",
                Long.class, project, name);
    }
}
