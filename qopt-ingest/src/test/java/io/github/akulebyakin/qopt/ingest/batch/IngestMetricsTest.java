package io.github.akulebyakin.qopt.ingest.batch;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.ingest.batch.IngestMetrics.Result;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;

class IngestMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final IngestMetrics metrics = new IngestMetrics(registry);

    private double batches(String result) {
        return registry.get(IngestMetrics.BATCHES).tag("result", result).counter().count();
    }

    @Test
    void everySeriesExistsWithZeroAtStart() {
        for (String result : new String[] {"accepted", "rejected", "unauthorized", "failed"}) {
            assertThat(batches(result)).isZero();
        }
        assertThat(registry.get(IngestMetrics.STATEMENTS).counter().count()).isZero();
        assertThat(registry.get(IngestMetrics.PUBLISH_FAILURES).tag("topic", Topics.INGEST_BATCH_RECEIVED)
                .counter().count()).isZero();
    }

    @Test
    void countsBatchesByResultAndStatements() {
        metrics.accepted(3);
        metrics.accepted(2);
        metrics.refused(Result.REJECTED);
        metrics.refused(Result.UNAUTHORIZED);
        metrics.refused(Result.UNAUTHORIZED);
        metrics.refused(Result.FAILED);
        metrics.publishFailed(Topics.INGEST_BATCH_RECEIVED);

        assertThat(batches("accepted")).isEqualTo(2);
        assertThat(batches("rejected")).isEqualTo(1);
        assertThat(batches("unauthorized")).isEqualTo(2);
        assertThat(batches("failed")).isEqualTo(1);
        assertThat(registry.get(IngestMetrics.STATEMENTS).counter().count()).isEqualTo(5);
        assertThat(registry.get(IngestMetrics.PUBLISH_FAILURES).tag("topic", Topics.INGEST_BATCH_RECEIVED)
                .counter().count()).isEqualTo(1);
    }
}
