package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded queue between application threads and the sender thread. {@link #offer} never blocks: when the queue is
 * full the event is dropped and counted (NFR6). The sender is woken once per batch and not for every event, because
 * waking a thread costs the application more than the event itself (ADR 0094).
 */
final class EventQueue {

    private final ArrayBlockingQueue<Queued> queue;
    private final int wakeAt;
    private final Semaphore batchReady = new Semaphore(0);
    private final AtomicInteger sinceWake = new AtomicInteger();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong overflowTotal = new AtomicLong();

    /** @param batchSize number of new events that wakes the sender */
    EventQueue(int capacity, int batchSize) {
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.wakeAt = Math.min(capacity, batchSize);
    }

    /** @param rows counts the rows the application reads from the result; null if there is no result set */
    void offer(StatementEvent event, RowCounter rows) {
        offer(new Queued(event, null, rows));
    }

    void offer(RequestEvent event) {
        offer(new Queued(null, event, null));
    }

    private void offer(Queued event) {
        if (!queue.offer(event)) {
            dropped.incrementAndGet();
            overflowTotal.incrementAndGet();
        } else if (sinceWake.incrementAndGet() == wakeAt) {
            batchReady.release();
        }
    }

    /** Number of waiting events that is worth a batch. */
    int wakeAt() {
        return wakeAt;
    }

    /** Waits until a batch of new events has arrived since the last call, at most {@code timeoutNanos}. */
    void awaitBatch(long timeoutNanos) throws InterruptedException {
        if (batchReady.tryAcquire(timeoutNanos, TimeUnit.NANOSECONDS)) {
            batchReady.drainPermits();
        }
        sinceWake.set(0);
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

    /** One queued event of either kind: a statement with the counter of its rows, or a request. */
    record Queued(StatementEvent statement, RequestEvent request, RowCounter rows) {

        /** The statement with the rows read so far; null for a request. */
        StatementEvent countedStatement(RepeatedRows repeatedRows) {
            if (statement == null || rows == null) {
                return statement;
            }
            Long total = rows.total();
            return statement.withRows(total, total == null ? null
                    : repeatedRows.compare(statement, total, rows.sketch()));
        }
    }
}
