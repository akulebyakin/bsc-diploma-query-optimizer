package io.github.akulebyakin.qopt.api.live;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.live.persistence.LiveIngestReads.BatchRow;
import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot.WindowCounts;
import io.github.akulebyakin.qopt.api.live.service.LiveWindow;
import io.github.akulebyakin.qopt.api.live.service.LiveWindow.Counts;

import org.junit.jupiter.api.Test;

/** Sliding windows of one and five minutes over stored batches. */
class LiveWindowTest {

    static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Test
    void countsBatchesAndStatementsPerWindow() {
        Counts counts = LiveWindow.countsOf(List.of(
                new BatchRow(1, NOW.minusSeconds(400), 1000),   // outside both windows
                new BatchRow(2, NOW.minusSeconds(240), 30),     // five minutes only
                new BatchRow(3, NOW.minusSeconds(60), 12),      // exactly one minute ago: inside
                new BatchRow(4, NOW.minusSeconds(5), 18)), NOW);

        assertThat(counts.lastMinute()).isEqualTo(new WindowCounts(60, 2, 30));
        assertThat(counts.lastFiveMinutes()).isEqualTo(new WindowCounts(300, 3, 60));
        assertThat(counts.lastMinute().statementsPerSecond()).isEqualTo(0.5);
        assertThat(counts.lastFiveMinutes().statementsPerSecond()).isEqualTo(0.2);
        assertThat(counts.newestBatchId()).isEqualTo(4);
    }

    @Test
    void anEmptyWindowHasNoNewestBatch() {
        Counts counts = LiveWindow.countsOf(List.of(new BatchRow(9, NOW.minusSeconds(301), 4)), NOW);

        assertThat(counts.lastMinute()).isEqualTo(new WindowCounts(60, 0, 0));
        assertThat(counts.lastFiveMinutes()).isEqualTo(new WindowCounts(300, 0, 0));
        assertThat(counts.lastFiveMinutes().statementsPerSecond()).isZero();
        assertThat(counts.newestBatchId()).isNull();
    }

    @Test
    void theHigherIdWinsATie() {
        Counts counts = LiveWindow.countsOf(List.of(new BatchRow(7, NOW, 1), new BatchRow(8, NOW, 1)), NOW);

        assertThat(counts.newestBatchId()).isEqualTo(8);
    }
}
