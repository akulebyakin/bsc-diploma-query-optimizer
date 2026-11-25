package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Steps 7 and 8 end to end on PostgreSQL 18.0: spike-shaped statement events are stored with SQL fixtures, as the
 * ingest service stores them; the analysis database is a second database in the same container with the PetClinic
 * tables and seeded scaled data (20,000 owners), standing in for a copy restored from a snapshot
 * ({@code qopt.analysis.jdbc-url} override; the snapshot restore itself is checked by {@code AnalysisCopyIT}). Needs
 * Docker.
 */
@ExtendWith(OutputCaptureExtension.class)
class PetClinicAnalysisIT extends AbstractWorkerIT {

    static final String ANALYSIS_URL = createDatabase("petclinic_copy",
            "/petclinic/schema.sql", "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void analysisDatabase(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractWorkerIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractWorkerIT::databasePassword);
    }

    static final String INDEX_DDL = "CREATE INDEX \"qopt_owners_last_name_pattern_idx\" ON \"public\".\"owners\""
            + " (\"last_name\" text_pattern_ops)";

    @Autowired
    AnalysisService service;

    @Autowired
    AnalysisRepository repository;

    private long storeSpike() {
        long project = fixtures.project("petclinic");
        SpikeBatches s = SpikeBatches.start();
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2));
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3));
        fixtures.batch(project, SpikeBatches.ownerPage(s, "req-owner"));
        fixtures.batch(project, SpikeBatches.outsideRequest(s));
        return project;
    }

    private AnalysisRun analyze(long projectId) {
        return service.analyze(projectId).orElseThrow();
    }

    @Test
    void detectsTheSpikeProblemsAndRecommendsFixes(CapturedOutput output) {
        long projectId = storeSpike();

        AnalysisRun run = analyze(projectId);
        assertThat(run.statements()).isEqualTo(21 + 24 + 7 + 13);
        assertThat(run.requests()).isEqualTo(3);
        assertThat(run.nPlusOneThreshold()).isEqualTo(10);
        assertThat(run.fullScanStatus()).isEqualTo("DONE");
        assertThat(run.fullScanNote()).isNull();
        assertThat(run.plansExplained()).isEqualTo(5);
        assertThat(run.plansFailed()).isZero();
        assertThat(run.nPlusOneProblems()).isEqualTo(1);
        assertThat(run.fullScanProblems()).isEqualTo(2);
        assertThat(run.recommendations()).isEqualTo(3);
        // the override is not a registered snapshot
        assertThat(jdbc.queryForObject("SELECT snapshot_id FROM analysis_run", Long.class)).isNull();

        // US2.1: visits found; pets (5 repeats per page) is the known miss; owner page (6 visits) below threshold
        List<Problem> nPlusOne = readModelAsOwner().problems(projectId, null, Problem.N_PLUS_ONE, null);
        assertThat(nPlusOne).hasSize(1);
        Problem visits = nPlusOne.get(0);
        assertThat(visits.statementSql()).isEqualTo(Rows.VISITS_SQL);
        assertThat(visits.endpoint()).isEqualTo("GET /owners");
        assertThat(visits.status()).isEqualTo("OPEN");
        assertThat(visits.calls()).isEqualTo(31);
        assertThat(visits.nPlusOne().repeatMax()).isEqualTo(17);
        assertThat(visits.nPlusOne().repeatMedian()).isEqualTo(15.5);
        assertThat(visits.nPlusOne().affectedRequests()).isEqualTo(2);
        assertThat(visits.nPlusOne().parentSql()).isEqualTo(Rows.PETS_SQL);
        assertThat(visits.location().className()).endsWith("OwnerController");
        assertThat(visits.location().methodName()).isEqualTo("processFindForm");
        // 31 x 0.08 ms of 2 x 0.9 + 10 x 0.12 + 31 x 0.08 + 2 x 0.7 = 6.88 ms
        assertThat(visits.shareOfEndpointTime()).isCloseTo(2.48 / 6.88, Offset.offset(1e-9));

        // US2.2: list and count statements scan owners (20,000 rows > 10,000); other scans use indexes
        List<Problem> fullScans = readModelAsOwner().problems(projectId, null, Problem.FULL_SCAN, null);
        assertThat(fullScans).hasSize(2);
        for (Problem p : fullScans) {
            assertThat(p.endpoint()).isEqualTo("GET /owners");
            assertThat(p.fullScan().table()).isEqualTo("owners");
            assertThat(p.fullScan().schema()).isEqualTo("public");
            assertThat(p.fullScan().tableRows()).isEqualTo(20_000);
            // planned with the prefix literal 'a%' and the backslash for ESCAPE ? (ADR 0005 amendment)
            assertThat(p.fullScan().filter()).isEqualTo("(o1_0.last_name ~~ 'a%'::text)");
        }
        assertThat(fullScans).extracting(Problem::statementSql)
                .containsExactlyInAnyOrder(Rows.OWNERS_SQL, SpikeBatches.OWNERS_COUNT_SQL);

        // US5.1 filters
        assertThat(readModelAsOwner().problems(projectId, "GET /owners/{ownerId}", null, null)).isEmpty();
        assertThat(readModelAsOwner().problems(projectId, "GET /owners", null, Problem.OPEN)).hasSize(3);

        // US3.1: text_pattern_ops, because the plain btree owners_last_name_idx already exists
        List<Recommendation> indexes = readModelAsOwner().recommendations(projectId, null, Recommendation.CREATE_INDEX, null);
        assertThat(indexes).hasSize(2).allSatisfy(r -> {
            assertThat(r.status()).isEqualTo("UNVERIFIED");
            assertThat(r.indexDdl()).isEqualTo(INDEX_DDL);
        });

        // US3.2: @BatchSize on the association behind visits.pet_id, IN (...) after-variant, nothing to index
        List<Recommendation> fixes = readModelAsOwner().recommendations(projectId, visits.id(),
                Recommendation.N_PLUS_ONE_FIX, null);
        assertThat(fixes).hasSize(1);
        Recommendation fix = fixes.get(0);
        assertThat(fix.status()).isEqualTo("UNVERIFIED");
        assertThat(fix.childTable()).isEqualTo("visits");
        assertThat(fix.fkColumn()).isEqualTo("pet_id");
        assertThat(fix.parentTable()).isEqualTo("pets");
        assertThat(fix.association()).isEqualTo("pets -> visits.pet_id");
        assertThat(fix.batchSize()).isEqualTo(32);
        assertThat(fix.beforeSql()).isEqualTo(Rows.VISITS_SQL);
        assertThat(fix.parentSql()).isEqualTo(Rows.PETS_SQL);
        assertThat(fix.afterSqlTemplate()).contains("where v1_0.pet_id in ({ids}) order by");
        assertThat(fix.afterSqlNote()).isNull();
        assertThat(fix.indexDdl()).isNull(); // visits_pet_id_idx exists
        assertThat(fix.ormChanges().get(0).kind()).isEqualTo("BATCH_SIZE");
        assertThat(fix.ormChanges().get(0).text()).contains("@BatchSize(size = 32)").contains("visits.pet_id");
        assertThat(fix.summary()).contains("OwnerController.processFindForm():112");

        assertThat(repository.latestRun(projectId)).hasValueSatisfying(r ->
                assertThat(r.fullScanProblems()).isEqualTo(2));

        // analysis logs carry counts only
        assertThat(output.getAll()).contains("Analysis done: project=" + projectId);
        assertThat(output.getAll().lines().filter(line -> line.contains(".analysis."))).isNotEmpty()
                .allSatisfy(line -> assertThat(line).doesNotContain("from visits").doesNotContain("from owners"));
    }

    @Test
    void fingerprintsAndSqlTextsAreStoredOnceAtIngest() {
        storeSpike();
        assertThat(jdbc.queryForObject("SELECT DISTINCT fingerprint FROM " + AnalysisRepository.STATEMENTS
                + " s WHERE normalized_sql = ?", String.class, Rows.VISITS_SQL)).isEqualTo(Fingerprints.of(Rows.VISITS_SQL));
        assertThat(jdbc.queryForObject("SELECT fingerprint_sql FROM query_fingerprint WHERE fingerprint = ?",
                String.class, Fingerprints.of(Rows.VISITS_SQL))).isEqualTo(Fingerprints.normalize(Rows.VISITS_SQL));
        // 3NF: each distinct SQL text once, however often it was executed
        assertThat(jdbc.queryForObject("SELECT count(*) FROM statement_text WHERE normalized_sql = ?",
                Integer.class, Rows.VISITS_SQL)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM statement_event e JOIN statement_text t ON t.id = e.statement_text_id
                WHERE t.normalized_sql = ?""", Integer.class, Rows.VISITS_SQL)).isGreaterThan(1);
    }

    @Test
    void afterApplyingTheRecommendedIndexTheFullScanIsNoLongerReported() throws Exception {
        long projectId = storeSpike();
        assertThat(analyze(projectId).fullScanProblems()).isEqualTo(2);
        String ddl = jdbc.queryForObject("SELECT DISTINCT index_ddl FROM index_recommendation", String.class);
        String explain = "EXPLAIN (FORMAT JSON) select count(o1_0.id) from owners o1_0"
                + " where o1_0.last_name like 'Abc%' escape '\\'";
        try (Connection c = DriverManager.getConnection(ANALYSIS_URL, databaseUser(), databasePassword());
             Statement s = c.createStatement()) {
            assertThat(plan(s, explain)).contains("\"Seq Scan\"");
            s.execute(ddl);
            try {
                assertThat(plan(s, explain)).doesNotContain("\"Seq Scan\"")
                        .contains("qopt_owners_last_name_pattern_idx");
                AnalysisRun second = analyze(projectId);
                assertThat(second.fullScanProblems()).isZero();
                assertThat(second.nPlusOneProblems()).isEqualTo(1);
                assertThat(readModelAsOwner().problems(projectId, null, Problem.FULL_SCAN, Problem.OPEN)).isEmpty();
                // kept, with their recommendations, for the verification results that refer to them
                assertThat(readModelAsOwner().problems(projectId, null, Problem.FULL_SCAN, Problem.NOT_DETECTED)).hasSize(2);
                // a problem found in run 1 and not in run 2 keeps its detection of run 1 (with evidence); the N+1
                // problem found by both runs has two detections
                assertThat(jdbc.queryForList("""
                        SELECT p.type || ':' || p.status || ':' || count(d.*) || ':' || count(e.*)
                        FROM problem p
                        JOIN problem_detection d ON d.problem_id = p.id
                        LEFT JOIN full_scan_evidence e
                               ON e.problem_id = d.problem_id AND e.analysis_run_id = d.analysis_run_id
                        GROUP BY p.id ORDER BY p.id""", String.class))
                        .containsExactlyInAnyOrder("N_PLUS_ONE:OPEN:2:0", "FULL_SCAN:NOT_DETECTED:1:1",
                                "FULL_SCAN:NOT_DETECTED:1:1");
            } finally {
                s.execute("DROP INDEX qopt_owners_last_name_pattern_idx");
            }
        }
        // detected again without the index: OPEN with the same id
        assertThat(analyze(projectId).fullScanProblems()).isEqualTo(2);
        assertThat(count("problem")).isEqualTo(3);
    }

    @Test
    void rerunKeepsProblemAndRecommendationIdsAndUnknownProjectIsNotAnalyzed() {
        long projectId = storeSpike();
        analyze(projectId);
        List<Long> problemIds = jdbc.queryForList("SELECT id FROM problem ORDER BY id", Long.class);
        List<Long> recommendationIds = jdbc.queryForList("SELECT id FROM recommendation ORDER BY id", Long.class);
        assertThat(analyze(projectId).nPlusOneProblems()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT id FROM problem ORDER BY id", Long.class)).isEqualTo(problemIds);
        assertThat(jdbc.queryForList("SELECT id FROM recommendation ORDER BY id", Long.class))
                .isEqualTo(recommendationIds);
        // every problem was detected by both runs: one detection row per problem and run
        assertThat(jdbc.queryForObject("SELECT count(*) FROM problem_detection", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT problem_id) FROM problem_detection"
                + " WHERE analysis_run_id = (SELECT max(id) FROM analysis_run)", Integer.class)).isEqualTo(3);
        assertThat(count("problem")).isEqualTo(3);
        assertThat(count("recommendation")).isEqualTo(3);
        assertThat(count("analysis_run")).isEqualTo(2);
        List<Problem> problems = readModelAsOwner().problems(projectId, null, null, null);
        assertThat(problems).hasSize(3);
        // ordered by share of endpoint time: visits N+1 (2.48 of 6.88 ms) first
        assertThat(problems.get(0).type()).isEqualTo("N_PLUS_ONE");

        assertThat(service.analyze(999)).isEmpty();
        assertThat(repository.projectExists(999)).isFalse();
    }

    private static String plan(Statement s, String explain) throws Exception {
        try (ResultSet rs = s.executeQuery(explain)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
