package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded queue between application threads and the sender thread. {@link #offer} never blocks: when the queue is
 * full the event is dropped and counted (NFR6).
 */
final class EventQueue {

    private final ArrayBlockingQueue<Queued> queue;
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong overflowTotal = new AtomicLong();

    EventQueue(int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity);
    }

    void offer(StatementEvent event) {
        offer(new Queued(event, null));
    }

    void offer(RequestEvent event) {
        offer(new Queued(null, event));
    }

    private void offer(Queued event) {
        if (!queue.offer(event)) {
            dropped.incrementAndGet();
            overflowTotal.incrementAndGet();
        }
    }

    /** Waits up to {@code timeoutNanos} for one event; null on timeout. */
    Queued poll(long timeoutNanos) throws InterruptedException {
        return queue.poll(timeoutNanos, TimeUnit.NANOSECONDS);
    }

    int drainTo(List<Queued> target, int max) {
        return queue.drainTo(target, max);
    }

    int size() {
        return queue.size();
    }

    /** Takes the number of events dropped since the previous call. */
    long takeDropped() {
        return dropped.getAndSet(0);
    }

    /** Adds events back to the dropped count, e.g. after a failed send. */
    void addDropped(long count) {
        dropped.addAndGet(count);
    }

    /** Events dropped because the queue was full, since start. */
    long overflowTotal() {
        return overflowTotal.get();
    }

    /** One queued event of either kind; exactly one component is set. */
    record Queued(StatementEvent statement, RequestEvent request) {
    }
}
