package io.github.akulebyakin.qopt.replay.measure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Exact edges of the ADR 0005 measurement protocol: configuration limits, calibration, notes and the latency model. */
class MeasurementEdgeCasesTest {

    private static final long MS = 1_000_000L;

    @Test
    void configAcceptsItsSmallestValuesAndRejectsOneBelow() {
        MeasurementConfig smallest = new MeasurementConfig(1, 10, 0, 0, 0, 1);
        assertThat(smallest.warmupRuns()).isEqualTo(1);
        assertThatThrownBy(() -> new MeasurementConfig(0, 10, 0, 0, 0, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("warm-up");
        assertThatThrownBy(() -> new MeasurementConfig(1, 9, 0, 0, 0, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("got 9");
        assertThatThrownBy(() -> new MeasurementConfig(1, 10, 0, -1, 0, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must not be negative");
        assertThatThrownBy(() -> new MeasurementConfig(1, 10, 0, 0, -1, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must not be negative");
        assertThatThrownBy(() -> new MeasurementConfig(1, 10, 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxRepetitions");
    }

    @Test
    void withersChangeOneField() {
        MeasurementConfig d = MeasurementConfig.defaults();
        assertThat(d.withLatencyPerStatement(Duration.ofMillis(2)).latencyPerStatementNanos()).isEqualTo(2 * MS);
        assertThat(d.withMinRun(Duration.ofMillis(7)).minRunNanos()).isEqualTo(7 * MS);
        assertThat(d.withMeasuredRuns(12).measuredRuns()).isEqualTo(12);
        assertThat(d.withLatencyPerStatement(Duration.ZERO).withMinRun(Duration.ofMillis(50)).withMeasuredRuns(10)
                .withOrderSeed(MeasurementConfig.DEFAULT_ORDER_SEED)).isEqualTo(d);
    }

    @Test
    void runOrderOfOnePairAndInvalidSizes() {
        assertThat(RunOrder.interleaved(1, 5)).hasSize(2).containsExactlyInAnyOrder(Variant.BEFORE, Variant.AFTER);
        assertThat(RunOrder.interleaved(7, 5)).hasSize(14);
        assertThatThrownBy(() -> RunOrder.interleaved(0, 5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void calibrationEdges() {
        // ceil(minRun / fastest), bounded by [1, max]; fastest exactly minRun - 1 needs 2 repetitions
        assertThat(RepetitionCalibrator.repetitions(99, 100, 1000)).isEqualTo(2);
        assertThat(RepetitionCalibrator.repetitions(100, 100, 1000)).isEqualTo(1);
        assertThat(RepetitionCalibrator.repetitions(34, 100, 1000)).isEqualTo(3);
        assertThat(RepetitionCalibrator.repetitions(33, 100, 1000)).isEqualTo(4);
        assertThat(RepetitionCalibrator.repetitions(1, 100, 99)).isEqualTo(99);
        // a zero duration is treated as 1 ns, a negative one is an error
        assertThat(RepetitionCalibrator.repetitions(0, 100, 1000)).isEqualTo(100);
        assertThatThrownBy(() -> RepetitionCalibrator.repetitions(-1, 100, 1000))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void capNoteOnlyWhenTheCapStillLeavesRunsShort() throws Exception {
        // 10 ms per execution, minimum 50 ms, cap 5: 5 x 10 ms reaches exactly 50 ms, so the cap is not a problem
        RunExecutor tenMs = reps -> new RunSample(reps * 10 * MS, reps, 0, 0);
        Measurement exact = MeasurementRunner.run(tenMs, tenMs, new MeasurementConfig(1, 10, 1, 0, 50 * MS, 5));
        assertThat(exact.repetitions()).isEqualTo(5);
        assertThat(exact.notes()).isEmpty();
        // cap 4: 40 ms < 50 ms, noted
        Measurement capped = MeasurementRunner.run(tenMs, tenMs, new MeasurementConfig(1, 10, 1, 0, 50 * MS, 4));
        assertThat(capped.notes()).contains("repetition count capped at maxRepetitions=4");
    }

    @Test
    void medianNoteUsesOnlyMeasuredRunsOfTheVariant() throws Exception {
        // warm-ups are slow (100 ms), measured before runs are 20 ms, after runs 60 ms; minimum 50 ms, one repetition
        Deque<Long> beforeTimes = new ArrayDeque<>(List.of(100 * MS));
        RunExecutor before = reps -> new RunSample(beforeTimes.isEmpty() ? 20 * MS : beforeTimes.poll(), 1, 0, 0);
        RunExecutor after = reps -> new RunSample(60 * MS, 1, 0, 0);
        Measurement m = MeasurementRunner.run(before, after, new MeasurementConfig(1, 10, 1, 0, 50 * MS, 1));

        assertThat(m.notes()).containsExactly(
                "BEFORE median measured run 20.000 ms is below the minimum run time 50.000 ms");
    }

    @Test
    void medianOfAnEvenNumberOfRunsIsTheMeanOfTheMiddleTwo() throws Exception {
        // measured before runs alternate 40 and 70 ms (10 runs): sorted middle pair 40, 70 gives median 55 >= 50,
        // while the lower middle value alone (40) would be below the minimum
        long[] next = {0};
        RunExecutor before = reps -> new RunSample(next[0]++ % 2 == 0 ? 40 * MS : 70 * MS, 1, 0, 0);
        RunExecutor after = reps -> new RunSample(60 * MS, 1, 0, 0);
        // (the executors ignore the repetition count; a cap of 2 keeps the cap note out of the way)
        Measurement m = MeasurementRunner.run(before, after, new MeasurementConfig(1, 10, 1, 0, 50 * MS, 2));
        assertThat(m.notes()).isEmpty();

        // an odd count (11 runs) takes the middle value: the warm-up is 70 ms, then 6 x 40 ms and 5 x 70 ms
        // alternate, so the median is 40 ms, noted
        long[] odd = {1};
        RunExecutor oddBefore = reps -> new RunSample(odd[0]++ % 2 == 0 ? 40 * MS : 70 * MS, 1, 0, 0);
        Measurement m11 = MeasurementRunner.run(oddBefore, after, new MeasurementConfig(1, 11, 1, 0, 50 * MS, 2));
        assertThat(m11.notes()).singleElement().asString().startsWith("BEFORE median measured run 40.000 ms");
    }

    @Test
    void measurementCopiesItsListsAndSelectsMeasuredRunsByVariant() {
        RunRecord warm = new RunRecord(0, Variant.BEFORE, RunRecord.Phase.WARMUP, 1, new RunSample(5 * MS, 1, 0, 0));
        RunRecord b = new RunRecord(1, Variant.BEFORE, RunRecord.Phase.MEASURED, 1, new RunSample(2_500_000, 1, 0, 0));
        RunRecord a = new RunRecord(2, Variant.AFTER, RunRecord.Phase.MEASURED, 1, new RunSample(1 * MS, 1, 0, 0));
        java.util.List<RunRecord> runs = new java.util.ArrayList<>(List.of(warm, b, a));
        Measurement m = new Measurement(runs, 1, 5 * MS, List.of(Variant.BEFORE, Variant.AFTER),
                MeasurementConfig.defaults(), List.of());
        runs.clear();

        assertThat(m.runs()).hasSize(3);
        assertThat(m.measured(Variant.BEFORE)).containsExactly(b);
        assertThat(m.millis(Variant.BEFORE)).containsExactly(2.5);
        assertThat(m.millis(Variant.AFTER)).containsExactly(1.0);
        assertThat(warm.warmup()).isTrue();
        assertThat(b.warmup()).isFalse();
    }

    @Test
    void latencyLoopParksUntilTheSpinWindowThenSpinsUntilTheDeadline() {
        long latency = 2 * RoundTripMeter.SPIN_NANOS;
        // clock reads: start 0; park check 0 (remaining 2 spin > spin: park); park check exactly one spin window
        // left (not more: stop parking); spin check exactly at the deadline (not before: stop); final read
        Deque<Long> reads = new ArrayDeque<>(List.of(0L, 0L, latency - RoundTripMeter.SPIN_NANOS, latency, latency,
                10 * latency));
        RoundTripMeter meter = new RoundTripMeter(latency, reads::poll);

        meter.beforeStatement();

        assertThat(meter.waitedNanos()).isEqualTo(latency);
        assertThat(reads).containsExactly(10 * latency);
        assertThat(meter.latencyNanos()).isEqualTo(latency);
        assertThat(meter.injectedNanos()).isEqualTo(latency);
    }

    @Test
    void negativeLatencyIsRejectedAndZeroIsAccepted() {
        assertThatThrownBy(() -> new RoundTripMeter(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new RoundTripMeter(0).latencyNanos()).isZero();
    }

    /** Before runs: one warm-up of 100 ms, then the measured times in order; after runs always 60 ms. */
    private static Measurement withBeforeTimes(long... measuredMillis) throws Exception {
        Deque<Long> times = new ArrayDeque<>();
        times.add(100 * MS);
        for (long ms : measuredMillis) {
            times.add(ms * MS);
        }
        RunExecutor before = reps -> new RunSample(times.poll(), 1, 0, 0);
        RunExecutor after = reps -> new RunSample(60 * MS, 1, 0, 0);
        return MeasurementRunner.run(before, after, new MeasurementConfig(1, measuredMillis.length, 1, 0, 50 * MS, 1));
    }

    @Test
    void medianNoteReportsTheMedianOfOddAndEvenCounts() throws Exception {
        // 11 runs: 5 x 10, 30, 5 x 40 -> median 30 (the mean of the 5th and 6th values would be 20)
        assertThat(withBeforeTimes(40, 10, 40, 10, 30, 40, 10, 40, 10, 40, 10).notes()).containsExactly(
                "BEFORE median measured run 30.000 ms is below the minimum run time 50.000 ms");
        // 10 runs: 4 x 10, 20, 30, 4 x 40 -> median (20 + 30) / 2 = 25 (the 6th and 7th would give 35)
        assertThat(withBeforeTimes(40, 10, 40, 10, 20, 30, 10, 40, 10, 40).notes()).containsExactly(
                "BEFORE median measured run 25.000 ms is below the minimum run time 50.000 ms");
    }

    @Test
    void latencySpinsWhileTheDeadlineIsNotReached() {
        long latency = 2 * RoundTripMeter.SPIN_NANOS;
        // after parking the clock is 1 ns short of the deadline: one more spin read is needed
        Deque<Long> reads = new ArrayDeque<>(List.of(0L, 0L, latency - RoundTripMeter.SPIN_NANOS, latency - 1,
                latency, latency, 10 * latency));
        RoundTripMeter meter = new RoundTripMeter(latency, reads::poll);

        meter.beforeStatement();

        assertThat(meter.waitedNanos()).isEqualTo(latency);
        assertThat(reads).containsExactly(10 * latency);
    }
}
