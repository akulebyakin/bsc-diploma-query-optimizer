package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.protocol.RequestEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class EventQueueTest {

    private static final RequestEvent EVENT = new RequestEvent("r1", "GET /vets", 1, 2_000, 0, 0);

    private static long waitedMillis(EventQueue queue, long timeoutMillis) throws InterruptedException {
        long start = System.nanoTime();
        queue.awaitBatch(TimeUnit.MILLISECONDS.toNanos(timeoutMillis));
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    @Test
    void wakesTheSenderForAFullBatchOnly() throws Exception {
        EventQueue queue = new EventQueue(100, 3);
        queue.offer(EVENT);
        queue.offer(EVENT);
        assertThat(waitedMillis(queue, 100)).as("two events are no batch").isGreaterThanOrEqualTo(90);

        for (int i = 0; i < 3; i++) {
            queue.offer(EVENT);
        }
        assertThat(waitedMillis(queue, 20_000)).as("a batch is ready").isLessThan(10_000);
        assertThat(queue.size()).isEqualTo(5);
    }

    @Test
    void wakesTheSenderWhenAQueueSmallerThanABatchIsFull() throws Exception {
        EventQueue queue = new EventQueue(2, 500);
        for (int i = 0; i < 5; i++) {
            queue.offer(EVENT);
        }

        assertThat(waitedMillis(queue, 20_000)).isLessThan(10_000);
        assertThat(queue.takeDropped()).isEqualTo(3);
        List<EventQueue.Queued> taken = new ArrayList<>();
        assertThat(queue.drainTo(taken, 500)).isEqualTo(2);
    }
}
