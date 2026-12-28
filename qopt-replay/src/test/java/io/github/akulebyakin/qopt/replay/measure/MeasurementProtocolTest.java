package io.github.akulebyakin.qopt.replay.measure;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MeasurementProtocolTest {

    @Test
    void fewerThanTenMeasuredRunsAreRejected() {
        assertThatThrownBy(() -> MeasurementConfig.defaults().withMeasuredRuns(9))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least 10");
        assertThat(MeasurementConfig.defaults().withMeasuredRuns(10).measuredRuns()).isEqualTo(10);
        assertThatThrownBy(() -> new MeasurementConfig(0, 10, 1, 0, 0, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MeasurementConfig(3, 10, 1, -1, 0, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void defaultsFollowAdr0005() {
        MeasurementConfig c = MeasurementConfig.defaults();
        assertThat(c.warmupRuns()).isEqualTo(3);
        assertThat(c.measuredRuns()).isEqualTo(10);
        assertThat(c.latencyPerStatementNanos()).isZero();
        assertThat(c.minRunNanos()).isEqualTo(Duration.ofMillis(50).toNanos());
    }

    @Test
    void interleavingIsDeterministicForASeedAndBalancedInEveryPair() {
        List<Variant> a = RunOrder.interleaved(10, 42);
        assertThat(RunOrder.interleaved(10, 42)).isEqualTo(a);
        assertThat(a).hasSize(20);
        for (int i = 0; i < 20; i += 2) {
            assertThat(a.get(i)).isNotEqualTo(a.get(i + 1));
        }
        assertThat(Collections.frequency(a, Variant.BEFORE)).isEqualTo(10);
        // the order really is random: not all pairs start with the same variant, and seeds differ
        List<Variant> firsts = new ArrayList<>();
        for (int i = 0; i < 20; i += 2) {
            firsts.add(a.get(i));
        }
        assertThat(firsts).contains(Variant.BEFORE, Variant.AFTER);
        assertThat(RunOrder.interleaved(10, 43)).isNotEqualTo(a);
    }

    @Test
    void interleavingIsPinnedForTheDefaultSeed() {
        // guards against an accidental change of the algorithm: stored seeds must keep reproducing the stored order
        assertThat(RunOrder.interleaved(3, MeasurementConfig.DEFAULT_ORDER_SEED))
                .isEqualTo(RunOrder.interleaved(3, MeasurementConfig.DEFAULT_ORDER_SEED));
        java.util.Random r = new java.util.Random(MeasurementConfig.DEFAULT_ORDER_SEED);
        List<Variant> expected = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            boolean beforeFirst = r.nextBoolean();
            expected.add(beforeFirst ? Variant.BEFORE : Variant.AFTER);
            expected.add(beforeFirst ? Variant.AFTER : Variant.BEFORE);
        }
        assertThat(RunOrder.interleaved(3, MeasurementConfig.DEFAULT_ORDER_SEED)).isEqualTo(expected);
    }

    @Test
    void everyMeasuredRunIsAnnouncedOnceBeforeItStartsAndWarmUpsAreNot() throws Exception {
        List<String> calls = new ArrayList<>();
        RunExecutor executor = repetitions -> {
            calls.add("run");
            return new RunSample(1_000_000, 1, 0, 0);
        };
        MeasurementRunner.run(executor, executor, MeasurementConfig.defaults(), n -> calls.add("next " + n));

        List<String> expected = new ArrayList<>(java.util.Collections.nCopies(6, "run"));
        for (int i = 1; i <= 20; i++) {
            expected.add("next " + i);
            expected.add("run");
        }
        assertThat(calls).isEqualTo(expected);
    }

    @Test
    void repetitionCalibration() {
        long min = Duration.ofMillis(50).toNanos();
        assertThat(RepetitionCalibrator.repetitions(Duration.ofMillis(60).toNanos(), min, 1000)).isEqualTo(1);
        assertThat(RepetitionCalibrator.repetitions(min, min, 1000)).isEqualTo(1);
        assertThat(RepetitionCalibrator.repetitions(Duration.ofMillis(10).toNanos(), min, 1000)).isEqualTo(5);
        assertThat(RepetitionCalibrator.repetitions(Duration.ofMillis(7).toNanos(), min, 1000)).isEqualTo(8);
        assertThat(RepetitionCalibrator.repetitions(Duration.ofMillis(49).toNanos(), min, 1000)).isEqualTo(2);
        assertThat(RepetitionCalibrator.repetitions(1_000, min, 1000)).isEqualTo(1000);
        assertThat(RepetitionCalibrator.repetitions(0, min, 1000)).isEqualTo(1000);
        assertThat(RepetitionCalibrator.repetitions(5, 0, 1000)).isEqualTo(1);
    }

    @Test
    void latencyIsCountedPerStatementAndSpentAsWallTime() {
        RoundTripMeter meter = new RoundTripMeter(Duration.ofMillis(1).toNanos());
        long start = System.nanoTime();
        for (int i = 0; i < 5; i++) {
            meter.beforeStatement();
        }
        long elapsed = System.nanoTime() - start;
        assertThat(meter.statements()).isEqualTo(5);
        assertThat(meter.injectedNanos()).isEqualTo(Duration.ofMillis(5).toNanos());
        assertThat(meter.waitedNanos()).isGreaterThanOrEqualTo(meter.injectedNanos());
        assertThat(elapsed).isGreaterThanOrEqualTo(meter.injectedNanos());
        meter.reset();
        assertThat(meter.statements()).isZero();
        assertThat(meter.waitedNanos()).isZero();
    }

    @Test
    void latencyWaitsUntilTheDeadlineOnAFakeClock() {
        long[] now = {0};
        RoundTripMeter meter = new RoundTripMeter(200_000, () -> now[0] += 30_000);
        meter.beforeStatement();
        meter.beforeStatement();
        assertThat(meter.injectedNanos()).isEqualTo(400_000);
        assertThat(meter.waitedNanos()).isBetween(400_000L, 400_000L + 2 * 60_000L);
    }

    @Test
    void zeroLatencyCountsWithoutWaiting() {
        RoundTripMeter meter = new RoundTripMeter(0, () -> {
            throw new AssertionError("clock must not be read");
        });
        meter.beforeStatement();
        assertThat(meter.statements()).isEqualTo(1);
        assertThat(meter.injectedNanos()).isZero();
    }

    @Test
    void runnerWarmsUpCalibratesFromTheWarmUpsAndFollowsTheSeededOrder() throws Exception {
        List<String> calls = new ArrayList<>();
        RunExecutor before = reps -> {
            calls.add("B" + reps);
            return new RunSample(reps * 20_000_000L, reps * 3, 0, 0);
        };
        RunExecutor after = reps -> {
            calls.add("A" + reps);
            return new RunSample(reps * 5_000_000L, reps, 0, 0);
        };
        MeasurementConfig config = MeasurementConfig.defaults().withOrderSeed(7);
        Measurement m = MeasurementRunner.run(before, after, config);

        assertThat(calls.subList(0, 6)).containsExactly("B1", "A1", "B10", "A10", "B10", "A10");
        assertThat(m.calibrationNanos()).isEqualTo(5_000_000L);
        assertThat(m.repetitions()).isEqualTo(10); // ceil(50 ms / 5 ms)
        assertThat(m.order()).isEqualTo(RunOrder.interleaved(10, 7));
        List<String> measured = m.order().stream().map(v -> (v == Variant.BEFORE ? "B" : "A") + 10).toList();
        assertThat(calls.subList(6, calls.size())).isEqualTo(measured);
        assertThat(m.runs()).hasSize(26);
        assertThat(m.runs().stream().filter(RunRecord::warmup)).hasSize(6);
        assertThat(m.measured(Variant.BEFORE)).hasSize(10).allSatisfy(r -> assertThat(r.sample().statements()).isEqualTo(30));
        assertThat(m.millis(Variant.AFTER)).hasSize(10).containsOnly(50.0);
        assertThat(m.runs()).extracting(RunRecord::sequence).isSorted().doesNotHaveDuplicates();
        assertThat(m.notes()).isEmpty();
    }

    @Test
    void calibratesFromTheFastestWarmUpNotTheColdFirstExecution() throws Exception {
        // first execution of each variant is cold (slow); later executions are 20 ms and 5 ms
        int[] calls = new int[2];
        RunExecutor before = reps -> new RunSample(calls[0]++ == 0 ? 100_000_000L : reps * 20_000_000L, reps, 0, 0);
        RunExecutor after = reps -> new RunSample(calls[1]++ == 0 ? 40_000_000L : reps * 5_000_000L, reps, 0, 0);
        Measurement m = MeasurementRunner.run(before, after, MeasurementConfig.defaults());
        assertThat(m.runs().subList(0, 6)).extracting(RunRecord::repetitions).containsExactly(1, 1, 2, 2, 10, 10);
        assertThat(m.calibrationNanos()).isEqualTo(5_000_000L);
        assertThat(m.repetitions()).isEqualTo(10);
    }

    @Test
    void notesCappedRepetitionsAndShortMedians() throws Exception {
        RunExecutor fast = reps -> new RunSample(reps * 1_000_000L, reps, 0, 0);
        MeasurementConfig config = new MeasurementConfig(3, 10, 1, 0, Duration.ofMillis(50).toNanos(), 4);
        Measurement m = MeasurementRunner.run(fast, fast, config);
        assertThat(m.repetitions()).isEqualTo(4);
        assertThat(m.notes()).anyMatch(n -> n.contains("capped at maxRepetitions=4"))
                .anyMatch(n -> n.startsWith("BEFORE median measured run 4.000 ms is below"))
                .anyMatch(n -> n.startsWith("AFTER median"));
    }

    @Test
    void effectiveLatencyPerStatement() {
        assertThat(new RunSample(10, 4, 800, 1000).effectiveLatencyPerStatementNanos()).isEqualTo(250.0);
        assertThat(new RunSample(10, 0, 0, 0).effectiveLatencyPerStatementNanos()).isZero();
    }
}
