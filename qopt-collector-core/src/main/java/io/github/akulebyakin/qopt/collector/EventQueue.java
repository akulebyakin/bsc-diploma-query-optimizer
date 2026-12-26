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
