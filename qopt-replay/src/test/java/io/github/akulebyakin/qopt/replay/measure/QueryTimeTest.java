package io.github.akulebyakin.qopt.replay.measure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Time per query of a run (ADR 0108). */
class QueryTimeTest {

    static final ReplayedQuery PARENT = new ReplayedQuery("parent", "select p");
    static final ReplayedQuery CHILD = new ReplayedQuery("child", "select c");

    @Test
    void aStatementLastsUntilTheNextOneAndTheTimesAddUp() {
        Deque<Long> clock = new ArrayDeque<>(List.of(10L, 40L, 45L, 60L, 100L));
        RoundTripMeter meter = new RoundTripMeter(0, clock::poll);
        meter.beforeStatement(PARENT);
        meter.beforeStatement(CHILD);
        meter.beforeStatement(CHILD);
        meter.beforeStatement(PARENT);
        meter.finish();
        meter.finish();

        assertThat(meter.statements()).isEqualTo(4);
        assertThat(meter.queries()).containsExactly(new QueryTime("parent", "select p", 2, 70),
                new QueryTime("child", "select c", 2, 20));
        meter.reset();
        assertThat(meter.queries()).isEmpty();
        assertThat(meter.statements()).isZero();
    }

    @Test
    void theMeanOfOneExecutionLeavesOutWarmUpsAndTheOtherVariant() {
        List<RunRecord> runs = List.of(
                run(Variant.BEFORE, RunRecord.Phase.WARMUP, 1, 9, 9_000),
                run(Variant.BEFORE, RunRecord.Phase.MEASURED, 10, 140, 1_000),
                run(Variant.AFTER, RunRecord.Phase.MEASURED, 10, 10, 50),
                run(Variant.BEFORE, RunRecord.Phase.MEASURED, 10, 140, 3_000));

        assertThat(QueryTime.perExecution(runs, Variant.BEFORE))
                .containsExactly(new QueryTime("child", "select c", 14, 200));
        assertThat(QueryTime.perExecution(runs, Variant.AFTER))
                .containsExactly(new QueryTime("child", "select c", 1, 5));
        assertThat(QueryTime.perExecution(List.of(), Variant.AFTER)).isEmpty();
    }

    private static RunRecord run(Variant v, RunRecord.Phase phase, int repetitions, int statements, long nanos) {
        return new RunRecord(0, v, phase, repetitions, new RunSample(nanos, statements, 0, 0,
                List.of(new QueryTime("child", "select c", statements, nanos))));
    }
}
