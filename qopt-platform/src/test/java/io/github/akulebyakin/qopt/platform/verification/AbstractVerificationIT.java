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

/** Fixtures of the verification tests: a project with a recommendation and a snapshot, a replay-shaped result. */
abstract class AbstractVerificationIT extends AbstractPostgresIT {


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
