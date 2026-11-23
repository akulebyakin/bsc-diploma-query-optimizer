package io.github.akulebyakin.qopt.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.akulebyakin.qopt.platform.ingest.TestBatches;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.replay.Evidence;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.RunRecord;
import io.github.akulebyakin.qopt.replay.measure.RunSample;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotEvidence;
import io.github.akulebyakin.qopt.replay.workload.WorkloadStats;
import io.github.akulebyakin.qopt.verdict.VerdictCalculator;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Snapshots and verification results (V9, GitHub issue #47): one active job per recommendation, claiming with
 * {@code SKIP LOCKED}, and a replay result that round-trips through the database. Needs Docker.
 */
class VerificationIT extends AbstractPostgresIT {

    static final String DIGEST = "sha256:" + "ab12".repeat(16);

    @Autowired
    VerificationRepository verifications;

    @Autowired
    SnapshotRepository snapshots;

    record Ids(long project, long problem, long recommendation, long snapshot) {
    }

    /** A project with one CREATE_INDEX recommendation and one registered snapshot. */
    Ids setUpProject() throws Exception {
        String token = registerProject("petclinic");
        ingest(token, TestBatches.twoStatements()).andExpect(status().isAccepted());
        long project = jdbc.queryForObject("SELECT id FROM project", Long.class);
        long fingerprint = jdbc.queryForObject("SELECT min(id) FROM query_fingerprint", Long.class);
        long problem = jdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                VALUES (?, repeat('a', 64), 'FULL_SCAN', ?) RETURNING id""", Long.class, project, fingerprint);
        long recommendation = jdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, repeat('b', 64), 'CREATE_INDEX', 'Index owners.last_name', ?) RETURNING id""",
                Long.class, project, problem, TestBatches.OWNERS_SQL);
        long snapshot = snapshots.register(project, "petclinic.dump", "c".repeat(64), 1_048_576, "18.0", null);
        return new Ids(project, problem, recommendation, snapshot);
    }

    static VerificationRepository.Request request(Ids ids) {
        return new VerificationRepository.Request(ids.project(), ids.recommendation(), ids.snapshot(), null, 10, 3,
                MeasurementConfig.DEFAULT_ORDER_SEED, SynthesisConfig.DEFAULT_SEED);
    }

    @Test
    void secondConcurrentRequestForTheSameRecommendationIsReportedAsAlreadyRunning() throws Exception {
        Ids ids = setUpProject();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Object> outcomes = new ArrayList<>();
        try {
            Callable<Object> attempt = () -> {
                try {
                    return verifications.request(request(ids));
                } catch (VerificationAlreadyActiveException e) {
                    return e;
                }
            };
            for (Future<Object> f : pool.invokeAll(List.of(attempt, attempt))) {
                outcomes.add(f.get());
            }
        } finally {
            pool.shutdown();
        }
        assertThat(outcomes).filteredOn(Long.class::isInstance).hasSize(1);
        List<Object> rejected = outcomes.stream().filter(VerificationAlreadyActiveException.class::isInstance).toList();
        assertThat(rejected).hasSize(1);
        VerificationAlreadyActiveException e = (VerificationAlreadyActiveException) rejected.get(0);
        assertThat(e).hasMessageContaining("already running");
        assertThat(e).rootCause().isInstanceOf(SQLException.class)
                .extracting(c -> ((SQLException) c).getSQLState()).isEqualTo("23505");
        assertThat(count("verification_run")).isEqualTo(1);
    }

    @Test
    void finishedJobAllowsANewRequestAndFailedOrRefusedJobsKeepTheirReason() throws Exception {
        Ids ids = setUpProject();
        long first = verifications.request(request(ids));
        verifications.refuse(first, "no snapshot copy available");
        long second = verifications.request(request(ids));
        assertThat(verifications.claimNext()).map(VerificationRepository.Claimed::id).contains(second);
        verifications.fail(second, "container did not start");
        assertThat(verifications.find(first).orElseThrow().status()).isEqualTo("REFUSED");
        assertThat(verifications.find(second).orElseThrow().failureReason()).isEqualTo("container did not start");
        assertThat(verifications.claimNext()).isEmpty();
    }

    @Test
    void workersClaimTheOldestQueuedJobAndNeverTheSameOne() throws Exception {
        Ids ids = setUpProject();
        long otherRecommendation = jdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                SELECT project_id, problem_id, repeat('d', 64), kind, 'second', before_sql FROM recommendation
                RETURNING id""", Long.class);
        long older = verifications.request(request(ids));
        long newer = verifications.request(new VerificationRepository.Request(ids.project(), otherRecommendation,
                ids.snapshot(), null, 10, 3, 1, 1));
        Optional<VerificationRepository.Claimed> a = verifications.claimNext();
        Optional<VerificationRepository.Claimed> b = verifications.claimNext();
        assertThat(a).map(VerificationRepository.Claimed::id).contains(older);
        assertThat(b).map(VerificationRepository.Claimed::id).contains(newer);
        assertThat(jdbc.queryForList("SELECT status FROM verification_run", String.class)).containsOnly("RUNNING");
    }

    @Test
    void replayResultRoundTripsAndMediansMatchTheJavaComputation() throws Exception {
        Ids ids = setUpProject();
        long id = verifications.request(request(ids));
        assertThat(verifications.claimNext()).map(VerificationRepository.Claimed::id).contains(id);
        VerificationResult result = replayLikeResult();

        verifications.storeResult(id, result, null);

        VerificationRepository.StoredVerification stored = verifications.find(id).orElseThrow();
        assertThat(stored.status()).isEqualTo("DONE");
        assertThat(stored.imageDigest()).isEqualTo(DIGEST);
        assertThat(stored.repetitions()).isEqualTo(10);
        assertThat(stored.warmupRuns()).isEqualTo(3);
        assertThat(stored.orderSeed()).isEqualTo(MeasurementConfig.DEFAULT_ORDER_SEED);
        assertThat(stored.latencyMs()).isEqualByComparingTo("0.500");
        assertThat(stored.cpuLimit()).isEqualByComparingTo("2.00");
        assertThat(stored.memoryLimitMb()).isEqualTo(2048);
        assertThat(stored.measurements()).hasSize(result.runs().size());
        assertThat(stored.measurements().get(0).sequenceNo()).isEqualTo(1);
        assertThat(stored.measurements()).extracting(VerificationRepository.Measurement::durationNanos)
                .containsExactlyElementsOf(result.runs().stream().map(r -> r.sample().wallNanos()).toList());
        VerdictResult v = result.verdict();
        assertThat(stored.verdict()).isEqualTo(new VerificationRepository.StoredVerdict(v.verdict().name(),
                v.ratio(), v.ciLower(), v.ciUpper(), v.welchDf(), v.baselineCv(), v.harmful(),
                v.bootstrap().lower(), v.bootstrap().upper()));
        assertThat(json.readTree(stored.evidenceJson()).at("/serverSettings/jit").asString()).isEqualTo("off");
        assertThat(json.readTree(stored.evidenceJson()).at("/repetitionsPerRun").asInt()).isEqualTo(4);

        // medians the way v_verification_summary (V11) computes them: measured runs only, percentile_cont(0.5)
        Map<String, Object> medians = jdbc.queryForMap("""
                SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_ns) FILTER (WHERE variant = 'BEFORE') AS b,
                       percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_ns) FILTER (WHERE variant = 'AFTER') AS a
                FROM verification_measurement WHERE verification_run_id = ? AND NOT is_warmup""", id);
        assertThat((Double) medians.get("b")).isEqualTo(median(result.wallNanos(Variant.BEFORE)));
        assertThat((Double) medians.get("a")).isEqualTo(median(result.wallNanos(Variant.AFTER)));
    }

    static double median(long[] values) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
    }

    /** Shape of a qopt-replay result: 3 warm-up rounds, 10 interleaved measured runs per variant, a real verdict. */
    static VerificationResult replayLikeResult() {
        List<RunRecord> runs = new ArrayList<>();
        int sequence = 0;
        for (int i = 0; i < 3; i++) {
            for (Variant v : Variant.values()) {
                runs.add(new RunRecord(sequence++, v, RunRecord.Phase.WARMUP, i == 0 ? 1 : 4,
                        new RunSample(v == Variant.BEFORE ? 130_000_000L : 60_000_000L, 4, 0, 0)));
            }
        }
        long[] before = {101_200_000, 99_800_000, 100_500_000, 102_300_000, 98_900_000, 100_100_000, 101_700_000,
                99_400_000, 100_900_000, 100_300_000};
        long[] after = {40_300_000, 39_800_000, 41_100_000, 40_600_000, 39_500_000, 40_900_000, 40_100_000,
                40_400_000, 39_900_000, 40_700_000};
        for (int i = 0; i < 10; i++) {
            Variant first = i % 2 == 0 ? Variant.BEFORE : Variant.AFTER;
            for (Variant v : List.of(first, first == Variant.BEFORE ? Variant.AFTER : Variant.BEFORE)) {
                runs.add(new RunRecord(sequence++, v, RunRecord.Phase.MEASURED, 4,
                        new RunSample(v == Variant.BEFORE ? before[i] : after[i], 4, 2_000_000, 2_000_000)));
            }
        }
        VerdictResult verdict = VerdictCalculator.evaluate(Arrays.stream(before).asDoubleStream().toArray(),
                Arrays.stream(after).asDoubleStream().toArray());
        SnapshotEvidence snapshot = new SnapshotEvidence("postgres:18.0@" + DIGEST, "sha256:" + "ee".repeat(32),
                List.of("postgres@" + DIGEST), "container-1", 2.0, 2048L * 1024 * 1024, 2_000_000_000L,
                2048L * 1024 * 1024, "200000 100000", "2147483648", 67_108_864, "c".repeat(64), 1_048_576,
                "18.0", "pg_dump (PostgreSQL) 18.0", "18.0",
                Map.of("jit", "off", "autovacuum", "off", "shared_buffers", "512MB"), "42.7.8", 5, "21.0.9",
                List.of());
        MeasurementConfig measurement = MeasurementConfig.defaults().withLatencyPerStatement(Duration.ofNanos(500_000));
        Evidence evidence = new Evidence(snapshot, measurement, SynthesisConfig.defaults(), 4, 25_000_000L,
                List.of(Variant.BEFORE, Variant.AFTER), "variant_before", "variant_after",
                "CREATE INDEX qopt_owners_last_name_pattern_idx ON owners (last_name text_pattern_ops)", List.of(),
                new WorkloadStats(4, 0, 40, "d".repeat(64)), new WorkloadStats(4, 0, 40, "d".repeat(64)), List.of(),
                List.of(), List.of("single run, not a study"), Instant.parse("2026-11-23T10:00:00Z"),
                Instant.parse("2026-11-23T10:01:00Z"));
        return new VerificationResult(VerificationResult.Kind.INDEX, runs, verdict, evidence);
    }
}
