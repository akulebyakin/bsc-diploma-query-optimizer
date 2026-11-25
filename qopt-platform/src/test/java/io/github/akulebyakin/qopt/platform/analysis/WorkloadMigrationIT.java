package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisProperties;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisService;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Normalized workload tables (V7, GitHub issue #45): a database at V6 with statements in the old wide form migrates
 * to the latest version and gives the same analysis result (problems and recommendations) as the same batches
 * ingested by the current code; parallel ingests of batches with shared SQL create no duplicate shared rows.
 * Uses the PetClinic analysis copy, so the full-scan step runs too. Needs Docker.
 */
class WorkloadMigrationIT extends AbstractPostgresIT {

    static final String ANALYSIS_URL = createDatabase("petclinic_copy_mig",
            "/petclinic/schema.sql", "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void analysisDatabase(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractPostgresIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractPostgresIT::databasePassword);
    }

    @Autowired
    AnalysisService analysis;

    @Autowired
    AnalysisRepository repository;

    @Autowired
    AnalysisDatabase analysisDatabase;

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
    void databaseAtV6MigratesAndGivesTheSameAnalysisResult() throws Exception {
        // reference: the batches ingested and analysed by the current code
        String token = registerProject("petclinic");
        for (EventBatch batch : spikeBatches()) {
            ingest(token, batch);
        }
        long projectId = jdbc.queryForObject("SELECT id FROM project", Long.class);
        analysis.analyze(projectId).orElseThrow();
        List<String> expectedProblems = problems(repository, projectId);
        List<String> expectedRecommendations = recommendations(repository, projectId);
        assertThat(expectedProblems).hasSize(3);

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
                .isEqualTo(jdbc.queryForObject("SELECT count(*) FROM statement_text", Integer.class));
        assertThat(old.queryForObject("SELECT count(*) FROM endpoint", Integer.class)).isEqualTo(2);
        AnalysisRepository migratedRepository = new AnalysisRepository(old,
                new DataSourceTransactionManager(old.getDataSource()), json);
        new AnalysisService(migratedRepository, analysisDatabase, properties, Clock.systemUTC())
                .analyze(oldProject).orElseThrow();
        assertThat(problems(migratedRepository, oldProject)).isEqualTo(expectedProblems);
        assertThat(recommendations(migratedRepository, oldProject)).isEqualTo(expectedRecommendations);
    }

    @Test
    void parallelIngestsOfBatchesWithSharedSqlCreateNoDuplicates() throws Exception {
        String token = registerProject("petclinic");
        List<EventBatch> batches = IntStream.range(0, 8).mapToObj(i -> spikeBatches().get(i % 4)).toList();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Long>> calls = batches.stream().<Callable<Long>>map(b -> () -> ingest(token, b)).toList();
            for (Future<Long> result : pool.invokeAll(calls)) {
                assertThat(result.get()).isPositive();
            }
        } finally {
            pool.shutdown();
        }
        assertThat(count("ingest_batch")).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT count(*) - count(DISTINCT normalized_sql) FROM statement_text",
                Integer.class)).isZero();
        long distinctSql = spikeBatches().stream().flatMap(b -> b.statements().stream()).map(StatementEvent::sql)
                .distinct().count();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM statement_text", Long.class)).isEqualTo(distinctSql);
        assertThat(jdbc.queryForObject("SELECT count(*) - count(DISTINCT fingerprint) FROM query_fingerprint",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) - count(DISTINCT name) FROM endpoint", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM (SELECT DISTINCT class_name, method_name, line_number FROM code_location) d""",
                Integer.class)).isEqualTo(count("code_location"));
    }

    /** V3/V4 form: one wide row per statement; the first batch leaves the fingerprint empty, as before V4. */
    private static void storeTheOldWay(JdbcTemplate db, long projectId, EventBatch batch, boolean withoutFingerprint) {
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
                    s.durationNanos(), s.sql(), paramsJson(s), l == null ? null : l.className(),
                    l == null ? null : l.methodName(), l == null ? null : l.lineNumber(), s.batchSize(), s.success(),
                    withoutFingerprint ? null : Fingerprints.of(s.sql()));
        }
    }

    private static String paramsJson(StatementEvent s) {
        return tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(s.params());
    }

    /** Everything of a problem except its database id (ids differ between the two databases). */
    private static List<String> problems(AnalysisRepository repo, long projectId) {
        return repo.problems(projectId, null, null, null).stream()
                .map(p -> new Problem(null, p.type(), p.status(), p.endpoint(), p.fingerprint(), p.statementSql(),
                        p.calls(), p.totalDurationNanos(), p.shareOfEndpointTime(), p.location(), p.nPlusOne(),
                        p.fullScan()).toString())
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
