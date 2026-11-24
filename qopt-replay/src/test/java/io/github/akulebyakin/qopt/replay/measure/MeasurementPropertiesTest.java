package io.github.akulebyakin.qopt.replay.measure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/** Properties of the ADR 0005 measurement protocol: run order, calibration and the runner's bookkeeping. */
class MeasurementPropertiesTest {

    private static final String SEED = "20261124";

    @Property(seed = SEED, tries = 300)
    void runOrderIsBalancedInEveryPairAndDeterministic(@ForAll @IntRange(min = 1, max = 200) int runs,
                                                       @ForAll long seed) {
        List<Variant> order = RunOrder.interleaved(runs, seed);

        assertThat(order).hasSize(2 * runs);
        for (int i = 0; i < runs; i++) {
            assertThat(order.subList(2 * i, 2 * i + 2)).containsExactlyInAnyOrder(Variant.BEFORE, Variant.AFTER);
        }
        assertThat(RunOrder.interleaved(runs, seed)).isEqualTo(order);
        // a prefix of a longer order is the shorter order: the coin for pair i does not depend on the length
        assertThat(RunOrder.interleaved(runs + 1, seed).subList(0, 2 * runs)).isEqualTo(order);
    }

    @Property(seed = SEED, tries = 500)
    void repetitionsAreTheSmallestCountReachingTheMinimumWithinTheCap(
            @ForAll @LongRange(min = 0, max = 100_000_000) long fastest,
            @ForAll @LongRange(min = 0, max = 100_000_000) long minRun,
            @ForAll @IntRange(min = 1, max = 5_000) int max) {
        int r = RepetitionCalibrator.repetitions(fastest, minRun, max);
        long perExecution = Math.max(fastest, 1);

        assertThat(r).isBetween(1, max);
        if (fastest >= minRun) {
            assertThat(r).isEqualTo(1);
        } else if (r < max) {
            // r executions reach the minimum run time, r - 1 do not
            assertThat(r * perExecution).isGreaterThanOrEqualTo(minRun);
            assertThat((r - 1) * perExecution).isLessThan(minRun);
        } else {
            // capped: the uncapped count would be at least the cap
            assertThat((max - 1) * perExecution).isLessThan(minRun);
        }
    }

    @Property(seed = SEED, tries = 100)
    void runnerRecordsWarmUpsThenTheMeasuredRunsInTheSeededOrder(
            @ForAll @IntRange(min = 1, max = 5) int warmups, @ForAll @IntRange(min = 10, max = 30) int measured,
            @ForAll long seed, @ForAll @LongRange(min = 1, max = 80_000_000) long beforeNanos,
            @ForAll @LongRange(min = 1, max = 80_000_000) long afterNanos) throws Exception {
        MeasurementConfig config = new MeasurementConfig(warmups, measured, seed, 0, 50_000_000L, 1000);
        RunExecutor before = reps -> new RunSample(reps * beforeNanos, reps, 0, 0);
        RunExecutor after = reps -> new RunSample(reps * afterNanos, reps, 0, 0);

        Measurement m = MeasurementRunner.run(before, after, config);

        assertThat(m.runs()).hasSize(2 * (warmups + measured));
        assertThat(m.runs().subList(0, 2 * warmups)).allSatisfy(r -> assertThat(r.warmup()).isTrue());
        assertThat(m.runs().subList(2 * warmups, m.runs().size())).allSatisfy(r -> {
            assertThat(r.warmup()).isFalse();
            assertThat(r.repetitions()).isEqualTo(m.repetitions());
        });
        assertThat(m.runs()).extracting(RunRecord::sequence).containsExactlyElementsOf(
                java.util.stream.IntStream.range(0, m.runs().size()).boxed().toList());
        assertThat(m.runs().subList(2 * warmups, m.runs().size())).extracting(RunRecord::variant)
                .containsExactlyElementsOf(RunOrder.interleaved(measured, seed));
        // one repetition count for both variants, calibrated on the faster one
        long fastest = Math.min(beforeNanos, afterNanos);
        assertThat(m.calibrationNanos()).isEqualTo(fastest);
        assertThat(m.repetitions()).isEqualTo(RepetitionCalibrator.repetitions(fastest, 50_000_000L, 1000));
        assertThat(m.millis(Variant.BEFORE)).hasSize(measured)
                .containsOnly(m.repetitions() * beforeNanos / 1e6);
    }
}
