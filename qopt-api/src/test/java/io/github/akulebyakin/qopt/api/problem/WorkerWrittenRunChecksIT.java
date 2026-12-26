package io.github.akulebyakin.qopt.api.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisProperties;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisService;
import io.github.akulebyakin.qopt.worker.analysis.checks.CheckProperties;

import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

/**
 * The checks of ADR 0087 from the stored columns to the API: three runs of a job that hold a connection without SQL
 * and read the rows of the run before, analysed by the code of qopt-worker. Needs Docker.
 */
class WorkerWrittenRunChecksIT extends AbstractApiIT {

    static final String PENDING = "select m1_0.id,m1_0.body from messages m1_0 where m1_0.status=?";
    static final ProblemFixtures FIXTURES = new ProblemFixtures();

    static long userId;
    static Project project;

    @BeforeAll
    static void workerAnalysesTheRuns() {
        userId = FIXTURES.user("Nora Developer", "DEVELOPER");
        project = FIXTURES.project("SKIPPED");
        JdbcTemplate db = ApiDatabase.adminJdbc();
        long job = db.queryForObject("INSERT INTO endpoint (project_id, name) VALUES (?, 'JOB Mailer.send') RETURNING id",
                Long.class, project.id());
        long batch = db.queryForObject("""
                INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, collector_version,
                                          dropped_events, statement_count)
                VALUES (?, now(), 1, 'shop', '0.1.0', 0, 3) RETURNING id""", Long.class, project.id());
        db.update("INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql) VALUES (?, ?, ?)",
                project.id(), StatementFingerprint.of(PENDING), StatementFingerprint.normalize(PENDING));
        long text = db.queryForObject("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT project_id, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?, id
                FROM query_fingerprint WHERE project_id = ? AND fingerprint = ? RETURNING id""", Long.class, PENDING,
                PENDING, project.id(), StatementFingerprint.of(PENDING));
        Instant first = Instant.now().minusSeconds(600);
        for (int i = 0; i < 3; i++) {
            Timestamp start = Timestamp.from(first.plusSeconds(60L * i));
            Timestamp idleSince = Timestamp.from(first.plusSeconds(60L * i).plusMillis(6));
            db.update("""
                    INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                               database_ns, statement_count, connection_ns, connection_database_ns,
                                               idle_ns, idle_since)
                    VALUES (?, ?, ?, 'APPLICATION', ?, 2000000000, 5000000, 1, 1900000000, 5000000, 1890000000, ?)""",
                    project.id(), "run-" + i, job, start, idleSince);
            db.update("""
                    INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, request_id,
                                                 code_location_id, started_at, duration_ns, success, rows_read,
                                                 rows_repeated)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 5000000, true, 400, ?)""", project.id(), batch, text, job, "run-" + i,
                    project.locationId(), start, 400);
        }
        AnalysisRepository repository = new AnalysisRepository(new JdbcTemplate(ApiDatabase.workerDataSource()),
                new DataSourceTransactionManager(ApiDatabase.workerDataSource()), JsonMapper.builder().build());
        new AnalysisService(repository, new NoAnalysisDatabase(), new AnalysisProperties(null, null, null, 10, 10_000,
                Duration.ofSeconds(10), Duration.ofSeconds(60), 1000, Duration.ofHours(24)),
                CheckProperties.defaults(), Clock.systemUTC()).analyze(project.id());
    }

    /** The worker without an analysis copy; the checks over the trace need none. */
    private static final class NoAnalysisDatabase implements AnalysisDatabase {

        @Override
        public boolean configured() {
            return false;
        }

        @Override
        public Session open() {
            throw new UnsupportedOperationException("no analysis database in this test");
        }
    }

    private void problem(String type, String title, String unit, int value) throws Exception {
        long id = ApiDatabase.adminJdbc().queryForObject("SELECT id FROM problem WHERE project_id = ? AND type = ?",
                Long.class, project.id(), type);
        mvc.perform(get("/api/v1/problems/{id}", id).with(SignedIn.as(userId, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value(type))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.endpoint").value("JOB Mailer.send"))
                .andExpect(jsonPath("$.measure.unit").value(unit))
                .andExpect(jsonPath("$.measure.value").value(value));
    }

    @Test
    void bothProblemsAreShownWithTheirNumber() throws Exception {
        problem("HELD_CONNECTION", "Connection held without SQL", "MILLISECONDS", 1900);
        problem("ROWS_READ_AGAIN", "Same rows read again from messages", "ROWS", 400);
        assertThat(ApiDatabase.adminJdbc().queryForList("SELECT type FROM problem WHERE project_id = ? ORDER BY 1",
                String.class, project.id())).containsExactly("HELD_CONNECTION", "ROWS_READ_AGAIN");
    }
}
