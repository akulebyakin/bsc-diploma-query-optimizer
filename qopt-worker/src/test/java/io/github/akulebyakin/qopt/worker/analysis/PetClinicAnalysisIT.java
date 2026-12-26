package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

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
        // the counts below are those of the two original detectors; the checks of the catalog (ADR 0050) on the
        // same spike are checked by CatalogChecksIT
        registry.add("qopt.analysis.checks.enabled", () -> "false");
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
        // one N+1 fix and one index for both owner scans (ADR 0034)
        assertThat(run.recommendations()).isEqualTo(2);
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
        // one recommendation for both scans. The list statement takes more time, but its recorded executions carry a
        // second shape for the masked ESCAPE literal and a verification would refuse it; so the count statement is the
        // primary problem and the statement replayed, and the list statement is linked (ADR 0041)
        assertThat(indexes).hasSize(1).allSatisfy(r -> {
            assertThat(r.status()).isEqualTo("UNVERIFIED");
            assertThat(r.indexDdl()).isEqualTo(INDEX_DDL);
            assertThat(r.beforeSql()).isEqualTo(SpikeBatches.OWNERS_COUNT_SQL);
        });
        assertThat(repository.replayable(projectId, Rows.OWNERS_SQL)).isFalse();
        assertThat(repository.replayable(projectId, SpikeBatches.OWNERS_COUNT_SQL)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommendation_problem", Integer.class)).isEqualTo(1);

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
        assertThat(fix.ormChanges().get(0)).isEqualTo(
                new OrmChange(OrmChange.BATCH_SIZE, "pets -> visits.pet_id", "@BatchSize(size = 32)"));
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
                + " s WHERE normalized_sql = ?", String.class, Rows.VISITS_SQL)).isEqualTo(StatementFingerprint.of(Rows.VISITS_SQL));
        assertThat(jdbc.queryForObject("SELECT fingerprint_sql FROM query_fingerprint WHERE fingerprint = ?",
                String.class, StatementFingerprint.of(Rows.VISITS_SQL))).isEqualTo(StatementFingerprint.normalize(Rows.VISITS_SQL));
        // 3NF: each distinct SQL text once, however often it was executed
        assertThat(jdbc.queryForObject("SELECT count(*) FROM statement_text WHERE normalized_sql = ?",
                Integer.class, Rows.VISITS_SQL)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM statement_event e JOIN statement_text t ON t.id = e.statement_text_id
                WHERE t.normalized_sql = ?""", Integer.class, Rows.VISITS_SQL)).isGreaterThan(1);
    }

    @Test
    void aContainsSearchIsAFullScanWhoseReasonForNoIndexIsStored() {
        // project D3 of the PetClinic test: findByLastNameContaining binds '%value%'; before V21 the reason was lost and
        // the web interface said "no rule matches this query"
        long projectId = fixtures.project("petclinic");
        io.github.akulebyakin.qopt.protocol.ParamShape contains = new io.github.akulebyakin.qopt.protocol.ParamShape(
                1, "VARCHAR", false, io.github.akulebyakin.qopt.protocol.LengthBucket.UP_TO_8, true, true);
        io.github.akulebyakin.qopt.protocol.ParamShape escape = new io.github.akulebyakin.qopt.protocol.ParamShape(
                2, "VARCHAR", false, io.github.akulebyakin.qopt.protocol.LengthBucket.UP_TO_8, false, false);
        List<io.github.akulebyakin.qopt.protocol.StatementEvent> events = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            events.add(new io.github.akulebyakin.qopt.protocol.StatementEvent("req-contains-" + i, "GET /owners",
                    1793567999000L + i, 700_000, SpikeBatches.OWNERS_COUNT_SQL, List.of(contains, escape),
                    SpikeBatches.FIND_FORM, 1, true));
        }
        fixtures.batch(projectId, new io.github.akulebyakin.qopt.protocol.EventBatch(
                io.github.akulebyakin.qopt.protocol.Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, events));

        AnalysisRun run = analyze(projectId);

        assertThat(run.fullScanProblems()).isEqualTo(1);
        Problem scan = readModelAsOwner().problems(projectId, null, Problem.FULL_SCAN, null).getFirst();
        assertThat(scan.fullScan().table()).isEqualTo("owners");
        assertThat(scan.fullScan().noSuggestionReason())
                .isEqualTo("a pattern with a leading wildcard (LIKE '%...') on last_name cannot use a B-tree index");
        assertThat(readModelAsOwner().recommendations(projectId, scan.id(), null, null)).isEmpty();
    }

    @Test
    void aJoinWithoutAnIndexOnItsColumnGetsThatIndexAndThePlanUsesIt() throws Exception {
        long projectId = fixtures.project("petclinic");
        String sql = "select v1_0.id from pets p1_0 join visits v1_0 on p1_0.id=v1_0.pet_id where p1_0.owner_id=?";
        fixtures.batch(projectId, new io.github.akulebyakin.qopt.protocol.EventBatch(
                io.github.akulebyakin.qopt.protocol.Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0,
                List.of(new io.github.akulebyakin.qopt.protocol.StatementEvent("req-join", "GET /visits",
                        1793567999000L, 700_000, sql, List.of(new io.github.akulebyakin.qopt.protocol.ParamShape(1,
                                "INTEGER", false,
                                io.github.akulebyakin.qopt.protocol.LengthBucket.UP_TO_8, false, false)), SpikeBatches.FIND_FORM, 1, true))));
        try (Connection c = DriverManager.getConnection(ANALYSIS_URL, databaseUser(), databasePassword());
             Statement s = c.createStatement()) {
            List<String> dropped = new java.util.ArrayList<>();
            try (var rs = s.executeQuery("SELECT indexname, indexdef FROM pg_indexes WHERE tablename = 'visits'"
                    + " AND indexdef LIKE '%(pet_id)'")) {
                while (rs.next()) {
                    dropped.add(rs.getString(1));
                    dropped.add(rs.getString(2));
                }
            }
            for (int i = 0; i < dropped.size(); i += 2) {
                s.execute("DROP INDEX " + dropped.get(i));
            }
            try {
                assertThat(analyze(projectId).fullScanProblems()).isEqualTo(1);
                String ddl = jdbc.queryForObject("SELECT index_ddl FROM index_recommendation", String.class);
                assertThat(ddl).isEqualTo(
                        "CREATE INDEX \"qopt_visits_pet_id_idx\" ON \"public\".\"visits\" (\"pet_id\")");
                s.execute(ddl);
                assertThat(plan(s, "EXPLAIN (FORMAT JSON) " + sql.replace("?", "1")))
                        .contains("qopt_visits_pet_id_idx");
                s.execute("DROP INDEX qopt_visits_pet_id_idx");
            } finally {
                for (int i = 1; i < dropped.size(); i += 2) {
                    s.execute(dropped.get(i));
                }
            }
        }
    }

    @Test
    void aFixedNPlusOneIsNotDetectedOnceItsStatementsLeaveTheAnalysisWindow() {
        // ADR 0036: the analysis reads the 24 h before the newest statement. Before the window, an N+1 that the
        // application no longer sends stayed in the old statements and was detected by every later analysis.
        long projectId = storeSpike();
        AnalysisRun first = analyze(projectId);
        assertThat(first.nPlusOneProblems()).isEqualTo(1);

        // the same page two days later with batch fetching on: one visits statement per owner, below the threshold
        long later = 1793567999000L + Duration.ofDays(2).toMillis();
        fixtures.batch(projectId, SpikeBatches.ownerList(SpikeBatches.startingAt(later), "req-fixed", 1, 1, 1, 1, 1));

        AnalysisRun second = analyze(projectId);
        assertThat(second.nPlusOneProblems()).isZero();
        // only the statements of the new request: owners list, 5 x (pets + visits), count
        assertThat(second.statements()).isEqualTo(1 + 5 * 2 + 1);
        assertThat(second.requests()).isEqualTo(1);
        assertThat(readModelAsOwner().problems(projectId, null, Problem.N_PLUS_ONE, Problem.NOT_DETECTED)).hasSize(1);
        // the owner list still scans owners without a pattern index, and is still reported
        assertThat(second.fullScanProblems()).isEqualTo(2);
    }

    @Test
    void theLastRunsOfARareJobAreAnalysedAlthoughTheyAreOlderThanTheWindow() {
        // ADR 0086: a weekly job never runs within the 24 h of the window
        long projectId = fixtures.project("rare-job");
        long now = 1793567999000L;
        long lastWeek = now - Duration.ofDays(6).toMillis();
        fixtures.batch(projectId, SpikeBatches.sentBy("JOB OwnerReport.weekly",
                SpikeBatches.ownerList(SpikeBatches.startingAt(lastWeek), "run-1", 9, 9)));
        fixtures.batch(projectId, SpikeBatches.ownerList(SpikeBatches.startingAt(now), "req-1", 1, 1));

        AnalysisRun run = analyze(projectId);

        assertThat(run.requests()).isEqualTo(2);
        Problem nPlusOne = readModelAsOwner().problems(projectId, null, Problem.N_PLUS_ONE, Problem.OPEN).getFirst();
        assertThat(nPlusOne.endpoint()).isEqualTo("JOB OwnerReport.weekly");
        assertThat(readModelAsOwner().recommendations(projectId, nPlusOne.id(), null, null).getFirst().summary())
                .contains(" statements per run at ");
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
        assertThat(count("recommendation")).isEqualTo(2);
        assertThat(count("analysis_run")).isEqualTo(2);
        List<Problem> problems = readModelAsOwner().problems(projectId, null, null, null);
        assertThat(problems).hasSize(3);
        // ordered by share of endpoint time: visits N+1 (2.48 of 6.88 ms) first
        assertThat(problems.get(0).type()).isEqualTo("N_PLUS_ONE");

        assertThat(service.analyze(999)).isEmpty();
        assertThat(repository.projectExists(999)).isFalse();
    }

    static final List<String> ANALYSIS_TABLES = List.of("analysis_run", "problem", "problem_detection",
            "n_plus_one_evidence", "full_scan_evidence", "recommendation", "orm_fix_recommendation",
            "index_recommendation", "recommendation_status_history");

    private static Map<String, Integer> analysisCounts() {
        Map<String, Integer> counts = new TreeMap<>();
        ANALYSIS_TABLES.forEach(t -> counts.put(t, adminJdbc.queryForObject("SELECT count(*) FROM " + t,
                Integer.class)));
        return counts;
    }

    /**
     * Transaction boundary of an analysis run (docs/database/design.md section 4, issue #51; moved from the retired
     * platform's TransactionsIT in step B11): a run that fails after writing problems leaves nothing of that run.
     */
    @Test
    void analysisRunThatFailsAfterWritingProblemsLeavesNothingOfThatRun() {
        long projectId = storeSpike();
        Map<String, Integer> before = analysisCounts();

        // problems and their detections are written first; the recommendation insert then fails
        adminJdbc.execute("ALTER TABLE recommendation ADD CONSTRAINT it_reject_all CHECK (false) NOT VALID");
        try {
            assertThatThrownBy(() -> service.analyze(projectId)).hasStackTraceContaining("it_reject_all");
        } finally {
            adminJdbc.execute("ALTER TABLE recommendation DROP CONSTRAINT it_reject_all");
        }
        assertThat(analysisCounts()).isEqualTo(before);

        // without the fault the same run stores its problems, detections and recommendations
        analyze(projectId);
        assertThat(analysisCounts().get("problem")).isPositive();
        assertThat(analysisCounts().get("problem_detection")).isEqualTo(analysisCounts().get("problem"));
        assertThat(analysisCounts().get("orm_fix_recommendation")).isPositive();
    }

    /**
     * ADR 0034 (defect E2E-6): the same index for two problems is one recommendation. Its primary problem is the one
     * with the larger total time, the other is linked; when the order changes in a later run, the id stays, the
     * primary problem and the replayed statement move together, and both problems stay linked.
     */
    @Test
    void oneIndexForTwoProblemsIsOneRecommendationWithALink() {
        long projectId = fixtures.project("petclinic");
        fixtures.batch(projectId, TestBatches.twoStatements());
        String ddl = "CREATE INDEX \"qopt_visits_pet_id_idx\" ON \"public\".\"visits\" (\"pet_id\")";

        repository.saveRun(run(projectId), List.of(indexDraft(TestBatches.VISITS_SQL, 900_000, ddl),
                indexDraft(TestBatches.OWNERS_SQL, 100_000, ddl)));

        long visitsProblem = problemIdOf(TestBatches.VISITS_SQL);
        long ownersProblem = problemIdOf(TestBatches.OWNERS_SQL);
        assertThat(count("recommendation")).isEqualTo(1);
        assertThat(count("index_recommendation")).isEqualTo(1);
        long id = jdbc.queryForObject("SELECT id FROM recommendation", Long.class);
        assertThat(jdbc.queryForObject("SELECT problem_id FROM recommendation", Long.class)).isEqualTo(visitsProblem);
        assertThat(jdbc.queryForObject("SELECT before_sql FROM recommendation", String.class))
                .isEqualTo(TestBatches.VISITS_SQL);
        assertThat(jdbc.queryForList("SELECT problem_id FROM recommendation_problem WHERE recommendation_id = ?",
                Long.class, id)).containsExactly(ownersProblem);
        assertThat(jdbc.queryForObject("SELECT recommendation_key FROM recommendation", String.class))
                .isEqualTo(StatementFingerprint.sha256("CREATE_INDEX\n" + ddl));

        repository.saveRun(run(projectId), List.of(indexDraft(TestBatches.VISITS_SQL, 100_000, ddl),
                indexDraft(TestBatches.OWNERS_SQL, 900_000, ddl)));

        assertThat(jdbc.queryForList("SELECT id FROM recommendation", Long.class)).containsExactly(id);
        assertThat(jdbc.queryForObject("SELECT problem_id FROM recommendation", Long.class)).isEqualTo(ownersProblem);
        assertThat(jdbc.queryForObject("SELECT before_sql FROM recommendation", String.class))
                .isEqualTo(TestBatches.OWNERS_SQL);
        assertThat(jdbc.queryForList("SELECT problem_id FROM recommendation_problem WHERE recommendation_id = ?"
                + " ORDER BY problem_id", Long.class, id))
                .containsExactlyInAnyOrder(visitsProblem, ownersProblem);
        assertThat(readModelAsOwner().recommendations(projectId, null, Recommendation.CREATE_INDEX, null)).hasSize(1);
    }

    /** ADR 0085: the finding of an index on the wrong table never becomes the problem that a verification replays. */
    @Test
    void aFullScanStaysThePrimaryProblemOfAnIndexThatAWrongIndexNames() {
        long projectId = fixtures.project("petclinic");
        fixtures.batch(projectId, TestBatches.twoStatements());
        String ddl = "CREATE INDEX \"qopt_visits_pet_id_idx\" ON \"public\".\"visits\" (\"pet_id\")";
        AnalysisRepository.ProblemDraft scan = indexDraft(TestBatches.VISITS_SQL, 100, ddl);
        AnalysisRepository.ProblemDraft wrongIndex = new AnalysisRepository.ProblemDraft(new Problem(null,
                "DUPLICATE_INDEX", Problem.OPEN, null, StatementFingerprint.of(TestBatches.OWNERS_SQL),
                TestBatches.OWNERS_SQL, 10, 900_000, null, StatementRow.Location.UNKNOWN, null, null,
                new Problem.Generic("public.visits_pet_id_idx", List.of(Problem.Fact.of("missing_index",
                        "Missing index", ddl)))), scan.recommendations());

        repository.saveRun(run(projectId), List.of(wrongIndex, scan));

        assertThat(jdbc.queryForObject("SELECT problem_id FROM recommendation", Long.class))
                .isEqualTo(problemIdOf(TestBatches.VISITS_SQL));
        assertThat(jdbc.queryForObject("SELECT problem_id FROM recommendation_problem", Long.class))
                .isEqualTo(problemIdOf(TestBatches.OWNERS_SQL));
    }

    private static AnalysisRun run(long projectId) {
        return new AnalysisRun(null, projectId, Instant.now(), Instant.now(), 2, 1, 10, 10_000, "DONE", null, 2, 0,
                0, 0, 0);
    }

    private static AnalysisRepository.ProblemDraft indexDraft(String sql, long nanos, String ddl) {
        Problem problem = new Problem(null, Problem.FULL_SCAN, Problem.OPEN, null, StatementFingerprint.of(sql), sql,
                10, nanos, 0.5, StatementRow.Location.UNKNOWN, null,
                new Problem.FullScan("public", "visits", 900_000, 4, "(pet_id = $1)"));
        Recommendation index = new Recommendation(null, null, Recommendation.CREATE_INDEX, Recommendation.UNVERIFIED,
                "Sequential scan on public.visits", ddl, sql, null, null, null, null, null, null, null, null, null);
        return new AnalysisRepository.ProblemDraft(problem, List.of(index));
    }

    private long problemIdOf(String sql) {
        return jdbc.queryForObject("""
                SELECT p.id FROM problem p JOIN query_fingerprint f ON f.id = p.fingerprint_id
                WHERE f.fingerprint = ?""", Long.class, StatementFingerprint.of(sql));
    }

    /**
     * An N+1 fix whose parent table could not be resolved (no catalog foreign key, no parent statement) is stored with
     * {@code parent_table = NULL} and read back unchanged (moved from the retired platform's AnalysisStorageIT).
     */
    @Test
    void nPlusOneFixWithoutParentTableIsStoredAndReadBack() {
        long projectId = fixtures.project("petclinic");
        fixtures.batch(projectId, TestBatches.twoStatements());
        String sql = TestBatches.VISITS_SQL;
        Problem problem = new Problem(null, Problem.N_PLUS_ONE, Problem.OPEN, null, StatementFingerprint.of(sql), sql,
                12, 960_000, 1.0, StatementRow.Location.UNKNOWN, new Problem.NPlusOne(null, 12, 12, 1), null);
        Recommendation fix = new Recommendation(null, null, Recommendation.N_PLUS_ONE_FIX, Recommendation.UNVERIFIED,
                "N+1 on ? -> visits.pet_id", null, sql, null, "no IN after-variant: test", null, "visits", "pet_id",
                null, "? -> visits.pet_id", 16, List.of(new OrmChange("BATCH_SIZE", "? -> visits.pet_id", "@BatchSize(size = 16)")));
        AnalysisRun run = new AnalysisRun(null, projectId, Instant.now(), Instant.now(), 2, 1, 10, 10_000, "SKIPPED",
                "no analysis database", 0, 0, 0, 0, 0);

        repository.saveRun(run, List.of(new AnalysisRepository.ProblemDraft(problem, List.of(fix))));

        assertThat(jdbc.queryForObject("SELECT parent_table FROM orm_fix_recommendation", String.class)).isNull();
        AnalysisRepository readModel = readModelAsOwner();
        Recommendation stored = readModel.recommendations(projectId, null, null, null).get(0);
        assertThat(stored.parentTable()).isNull();
        assertThat(stored.parentSql()).isNull();
        assertThat(stored.childTable()).isEqualTo("visits");
        assertThat(stored.association()).isEqualTo("? -> visits.pet_id");
        assertThat(stored.ormChanges()).containsExactlyElementsOf(fix.ormChanges());
        Problem storedProblem = readModel.problems(projectId, null, null, null).get(0);
        assertThat(storedProblem.nPlusOne()).isEqualTo(problem.nPlusOne());
        assertThat(storedProblem.endpoint()).isNull();
    }

    @Test
    void ownerListAsTheCollectorNowSendsItIsPlannedWithItsPageSize() throws Exception {
        // B12 defect: the collector used to mask "'\' fetch first ? rows only" as one ?, which left the page size
        // without a placeholder; now the escape literal and the page size have one ? each
        String collected = Rows.OWNERS_SQL + " fetch first ? rows only";
        assertThat(Fingerprints.placeholders(collected)).isEqualTo(3);
        String planning = Fingerprints.toPlanningSql(collected, Map.of(1, Fingerprints.PREFIX_LITERAL));
        assertThat(planning).endsWith("like 'a%' escape E'\\\\' fetch first $1 rows only");
        // simple query protocol, as JdbcAnalysisDatabase: the extended protocol would expect a value for $1
        String url = ANALYSIS_URL + (ANALYSIS_URL.contains("?") ? "&" : "?") + "preferQueryMode=simple";
        try (Connection c = DriverManager.getConnection(url, databaseUser(), databasePassword());
             Statement s = c.createStatement()) {
            assertThat(plan(s, "EXPLAIN (GENERIC_PLAN, FORMAT JSON) " + planning))
                    .contains("\"Limit\"").contains("\"Seq Scan\"").contains("\"Relation Name\": \"owners\"");
        }
    }

    private static String plan(Statement s, String explain) throws Exception {
        try (ResultSet rs = s.executeQuery(explain)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
