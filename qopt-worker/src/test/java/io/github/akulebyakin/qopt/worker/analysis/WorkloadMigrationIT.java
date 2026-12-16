package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Normalized workload tables (V7, GitHub issue #45) end to end: a database at V6 with statements in the old wide form
 * migrates to the newest version and gives the same analysis result (problems and recommendations) as the same
 * batches stored the way qopt-ingest stores them today. Uses the PetClinic analysis copy, so the full-scan step runs
 * too. Moved from the retired qopt-platform in step B11; {@code WorkloadDataMigrationIT} (qopt-migrate) checks the
 * rows V7.1 writes, this test checks that the analysis cannot tell the two apart. Needs Docker.
 */
class WorkloadMigrationIT extends AbstractWorkerIT {

    static final String ANALYSIS_URL = createDatabase("petclinic_copy_mig",
            "/petclinic/schema.sql", "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void analysisDatabase(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractWorkerIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractWorkerIT::databasePassword);
    }

    @Autowired
    AnalysisService analysis;

    @Autowired
    AnalysisCopies copies;

    @Autowired
    AnalysisProperties properties;

    private static List<EventBatch> spikeBatches() {
        SpikeBatches s = SpikeBatches.start();
        return List.of(SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2),
                SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3),
                SpikeBatches.ownerPage(s, "req-owner"),
                SpikeBatches.outsideRequest(s));
    }

    @Test
    void databaseAtV6MigratesAndGivesTheSameAnalysisResult() {
        // reference: the batches stored as qopt-ingest stores them and analysed by the current code
        long projectId = fixtures.project("petclinic");
        for (EventBatch batch : spikeBatches()) {
            fixtures.batch(projectId, batch);
        }
        analysis.analyze(projectId).orElseThrow();
        AnalysisRepository reference = readModelAsOwner();
        List<String> expectedProblems = problems(reference, projectId);
        List<String> expectedRecommendations = recommendations(reference, projectId);
        // N+1, two full scans and the chatty owner list (CHATTY_REQUEST, ADR 0050)
        assertThat(expectedProblems).hasSize(4);

        // a separate database at V6 with the same batches stored the way V3/V4 stored them
        String url = createPlatformDatabase("qopt_from_v6");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("6").load().migrate();
        JdbcTemplate old = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), url,
                DB_ADMIN_USER, DB_ADMIN_PASSWORD));
        old.update("INSERT INTO project (name, token_sha256) VALUES ('petclinic', decode(repeat('ab', 32), 'hex'))");
        long oldProject = old.queryForObject("SELECT id FROM project", Long.class);
        boolean first = true;
        for (EventBatch batch : spikeBatches()) {
            storeTheOldWay(old, oldProject, batch, first);
            first = false;
        }
        long oldStatements = old.queryForObject("SELECT count(*) FROM statement_event", Long.class);

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(old.queryForObject("SELECT count(*) FROM statement_event", Long.class)).isEqualTo(oldStatements);
        // shared values stored once
        assertThat(old.queryForObject("SELECT count(*) FROM statement_text", Integer.class))
                .isEqualTo(adminJdbc.queryForObject("SELECT count(*) FROM statement_text", Integer.class));
        assertThat(old.queryForObject("SELECT count(*) FROM endpoint", Integer.class)).isEqualTo(2);
        AnalysisRepository migrated = new AnalysisRepository(old,
                new DataSourceTransactionManager(old.getDataSource()), json);
        new AnalysisService(migrated, copies, properties, Clock.systemUTC()).analyze(oldProject).orElseThrow();
        assertThat(problems(migrated, oldProject)).isEqualTo(expectedProblems);
        assertThat(recommendations(migrated, oldProject)).isEqualTo(expectedRecommendations);
    }

    /** V3/V4 form: one wide row per statement; the first batch leaves the fingerprint empty, as before V4. */
    private void storeTheOldWay(JdbcTemplate db, long projectId, EventBatch batch, boolean withoutFingerprint) {
        long batchId = db.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, now(), ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, projectId,
                new Timestamp(batch.sentAtEpochMillis()), batch.protocolVersion(), batch.appName(),
                batch.collectorVersion(), batch.droppedEvents(), batch.statements().size());
        for (StatementEvent s : batch.statements()) {
            CodeLocation l = s.location();
            db.update("""
                    INSERT INTO statement_event (project_id, batch_id, request_id, endpoint, started_at, duration_ns,
                        normalized_sql, params, location_class, location_method, location_line, batch_size,
                        success, fingerprint)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)""",
                    projectId, batchId, s.requestId(), s.endpoint(), new Timestamp(s.startedAtEpochMillis()),
                    s.durationNanos(), s.sql(), json.writeValueAsString(s.params()), l == null ? null : l.className(),
                    l == null ? null : l.methodName(), l == null ? null : l.lineNumber(), s.batchSize(), s.success(),
                    withoutFingerprint ? null : StatementFingerprint.of(s.sql()));
        }
    }

    /** Everything of a problem except its database id (ids differ between the two databases). */
    private static List<String> problems(AnalysisRepository repo, long projectId) {
        return repo.problems(projectId, null, null, null).stream()
                .map(p -> new Problem(null, p.type(), p.status(), p.endpoint(), p.fingerprint(), p.statementSql(),
                        p.calls(), p.totalDurationNanos(), p.shareOfEndpointTime(), p.location(), p.nPlusOne(),
                        p.fullScan(), p.generic()).toString())
                .sorted().toList();
    }

    private static List<String> recommendations(AnalysisRepository repo, long projectId) {
        return repo.recommendations(projectId, null, null, null).stream()
                .map(r -> new Recommendation(null, null, r.kind(), r.status(), r.summary(), r.indexDdl(),
                        r.beforeSql(), r.afterSqlTemplate(), r.afterSqlNote(), r.parentSql(), r.childTable(),
                        r.fkColumn(), r.parentTable(), r.association(), r.batchSize(), r.ormChanges()).toString())
                .sorted().toList();
    }
}
