package io.github.akulebyakin.qopt.worker.verification;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.replay.Evidence;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.QueryTime;
import io.github.akulebyakin.qopt.replay.measure.RunRecord;
import io.github.akulebyakin.qopt.replay.measure.RunSample;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotEvidence;
import io.github.akulebyakin.qopt.replay.workload.WorkloadStats;
import io.github.akulebyakin.qopt.verdict.VerdictCalculator;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

/** Replay results without Docker: the shape of a qopt-replay result with a verdict computed by qopt-verdict. */
public final class VerificationResults {

    public static final String DIGEST = "sha256:" + "ab12".repeat(16);

    private VerificationResults() {
    }

    /** 3 warm-up rounds, 10 interleaved measured runs per variant, after about 2.5 times faster: IMPROVES. */
    public static VerificationResult improves() {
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
        Evidence evidence = new Evidence(snapshot, measurement, SynthesisConfig.defaults(), 4, 25_000_000L, 50_000L,
                List.of(Variant.BEFORE, Variant.AFTER), "variant_before", "variant_after",
                "CREATE INDEX qopt_owners_last_name_pattern_idx ON owners (last_name text_pattern_ops)", List.of(),
                new WorkloadStats(4, 0, 40, "d".repeat(64)), new WorkloadStats(4, 0, 40, "d".repeat(64)), List.of(),
                List.of(), List.of(new QueryTime("statement 1", "select 1", 4, 25_000_000)),
                List.of(new QueryTime("statement 1", "select 1", 4, 10_000_000)), List.of("single run, not a study"), Instant.parse("2026-11-23T10:00:00Z"),
                Instant.parse("2026-11-23T10:01:00Z"));
        return new VerificationResult(VerificationResult.Kind.INDEX, runs, verdict, evidence);
    }
}
