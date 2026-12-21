package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails.Measure;
import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails.Trace;
import org.junit.jupiter.api.Test;

/** Before/after of a fix by the trace (ADR 0065). */
class TraceTest {

    static Measure measure(long run, long requests, long executions) {
        return new Measure(run, Instant.EPOCH, requests, executions, executions + requests, 1);
    }

    @Test
    void noMeasureGivesNoTraceAndOneGivesOnlyBefore() {
        assertThat(Trace.of(List.of())).isNull();
        Trace only = Trace.of(List.of(measure(1, 10, 190)));
        assertThat(only.before().executionsPerRequest()).isEqualTo(19.0);
        assertThat(only.after()).isNull();
        assertThat(only.change()).isNull();
    }

    @Test
    void theChangeIsSameWithinTenPercentOfTheExecutionsPerRequest() {
        assertThat(Trace.of(List.of(measure(1, 10, 190), measure(2, 8, 16))).change()).isEqualTo("FEWER");
        assertThat(Trace.of(List.of(measure(1, 10, 100), measure(2, 10, 95))).change()).isEqualTo("SAME");
        assertThat(Trace.of(List.of(measure(1, 10, 100), measure(2, 10, 105))).change()).isEqualTo("SAME");
        assertThat(Trace.of(List.of(measure(1, 10, 100), measure(2, 10, 120))).change()).isEqualTo("MORE");
        assertThat(Trace.of(List.of(measure(1, 10, 0), measure(2, 10, 0))).change()).isEqualTo("SAME");
        assertThat(Trace.of(List.of(measure(1, 10, 0), measure(2, 10, 3))).change()).isEqualTo("MORE");
    }

    @Test
    void statementsPerRequestCountsTheWholeEndpoint() {
        Measure m = new Measure(1, Instant.EPOCH, 4, 8, 20, 50);
        assertThat(m.statementsPerRequest()).isEqualTo(5.0);
        assertThat(m.maxBatchSize()).isEqualTo(50);
    }
}
