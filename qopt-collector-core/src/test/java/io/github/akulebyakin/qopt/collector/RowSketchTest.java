package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Comparison of the rows of two runs without keeping the rows (ADR 0087). */
class RowSketchTest {

    private static RowSketch rows(int from, int to) {
        RowSketch sketch = new RowSketch();
        for (int i = from; i < to; i++) {
            sketch.value((long) i);
            sketch.value("NEW");
            sketch.value(null);
            sketch.endRow();
        }
        return sketch;
    }

    @Test
    void theSameRowsAreAllRepeatedInAnyOrderAndNumber() {
        for (int n : new int[] {1, 100, 128, 129, 50_000}) {
            RowSketch backwards = new RowSketch();
            for (int i = n - 1; i >= 0; i--) {
                backwards.value((long) i);
                backwards.value("NEW");
                backwards.value(null);
                backwards.endRow();
            }
            assertThat(rows(0, n).shareIn(backwards)).as("%d rows", n).isEqualTo(1.0);
        }
    }

    @Test
    void theShareIsExactForFewRowsAndCloseForMany() {
        assertThat(rows(0, 100).shareIn(rows(50, 120))).isEqualTo(0.5);
        assertThat(rows(0, 100).shareIn(rows(100, 200))).isZero();
        assertThat(rows(0, 20_000).shareIn(rows(10_000, 40_000))).isCloseTo(0.5, within(0.2));
        assertThat(rows(0, 20_000).shareIn(rows(20_000, 60_000))).isZero();
    }

    @Test
    void aChangedValueMakesAnotherRow() {
        RowSketch before = new RowSketch();
        before.value(1L);
        before.value(Timestamp.valueOf("2026-01-01 00:00:00"));
        before.endRow();
        RowSketch after = new RowSketch();
        after.value(1L);
        after.value(Timestamp.valueOf("2026-01-02 00:00:00"));
        after.endRow();
        assertThat(after.shareIn(before)).isZero();
    }

    @Test
    void valuesAreComparedByContentAndStreamsNotAtAll() {
        RowSketch one = new RowSketch();
        one.value(new byte[] {1, 2});
        one.value(new BigDecimal("1.50"));
        one.endRow();
        RowSketch two = new RowSketch();
        two.value(new byte[] {1, 2});
        two.value(new BigDecimal("1.50"));
        two.endRow();
        assertThat(two.shareIn(one)).isEqualTo(1.0);

        two.value(new ByteArrayInputStream(new byte[0]));
        two.endRow();
        assertThat(two.comparable()).isFalse();
        assertThat(new RowSketch().comparable()).as("nothing was read").isFalse();
    }

    private static StatementEvent statement(String run, String sql) {
        return new StatementEvent(run, "JOB Mailer.send", 0, 1, sql, List.of(), null, 1, true);
    }

    @Test
    void aRunIsComparedWithAllThatThePreviousOneRead() {
        RepeatedRows repeated = new RepeatedRows();
        assertThat(repeated.compare(statement("1", "a"), 60, rows(0, 60))).as("first run").isNull();
        assertThat(repeated.compare(statement("1", "a"), 60, rows(60, 120))).as("same run").isNull();
        assertThat(repeated.compare(statement("1", "b"), 60, rows(0, 60))).as("another statement").isNull();

        assertThat(repeated.compare(statement("2", "a"), 100, rows(50, 150))).isEqualTo(70);
        assertThat(repeated.compare(statement("3", "a"), 60, rows(0, 60))).isEqualTo(10);
        assertThat(repeated.compare(statement("4", "a"), 60, null)).as("not kept").isNull();
    }
}
