package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Background daemon thread that takes events from the queue and sends them in batches. A batch is sent when it
 * reaches {@code batchSize}, and every {@code flushInterval} all waiting events are sent. A failed send drops the batch:
 * its events are added to {@code droppedEvents} of the next batch and the failure is counted (NFR6). When nothing was
 * sent for {@code heartbeatInterval}, an empty batch (heartbeat) shows the platform that the application runs (ADR 0060).
 */
final class BatchSender implements Runnable {

    /** Shortest time between two readings of the Kafka topics. */
    static final long QUEUES_NANOS = 10_000_000_000L;

    private final EventQueue queue;
    private final BatchTransport transport;
    private final String appName;
    private final String collectorVersion;
    private final TrafficSource source;
    private final String appVersion;
    private final int batchSize;
    private final long flushNanos;
    private final long heartbeatNanos;
    private final RepeatedRows repeatedRows = new RepeatedRows();
    private volatile long lastSendNanos = System.nanoTime();

    private final AtomicLong sentBatches = new AtomicLong();
    private final AtomicLong sentEvents = new AtomicLong();
    private final AtomicLong failedBatches = new AtomicLong();
    private final AtomicLong failedEvents = new AtomicLong();
    private final AtomicLong sentHeartbeats = new AtomicLong();

    private volatile Supplier<List<QueueLag>> queues;
    private long queuesReadNanos;
    private volatile boolean running = true;
    private volatile Thread thread;

    BatchSender(EventQueue queue, BatchTransport transport, CollectorConfig config, String collectorVersion) {
        this.queue = queue;
        this.transport = transport;
        this.appName = config.appName();
        this.collectorVersion = collectorVersion;
        this.source = config.source();
        this.appVersion = config.appVersion();
        this.batchSize = config.batchSize();
        this.flushNanos = config.flushInterval().toNanos();
        this.heartbeatNanos = config.heartbeatInterval().toNanos();
    }

    void start() {
        Thread t = new Thread(this, "qopt-sender");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    /** Stops the thread and sends what is queued once, waiting at most {@code waitMillis} for it. */
    void stop(long waitMillis) {
        running = false;
        Thread t = thread;
        if (t != null) {
            t.interrupt();
            try {
                t.join(waitMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void run() {
        long flushAt = System.nanoTime() + flushNanos;
        while (running) {
            try {
                long heartbeatAt = lastSendNanos + heartbeatNanos;
                queue.awaitBatch(Math.max(0, Math.min(flushAt - System.nanoTime(), heartbeatAt - System.nanoTime())));
                boolean flush = flushAt - System.nanoTime() <= 0;
                if (flush) {
                    flushAt = System.nanoTime() + flushNanos;
                }
                // counted once: events that arrive while sending wait for the next batch instead of making small ones
                for (int waiting = queue.size(); running && waiting >= (flush ? 1 : queue.wakeAt());
                        waiting -= batchSize) {
                    List<EventQueue.Queued> batch = new ArrayList<>(batchSize);
                    queue.drainTo(batch, batchSize);
                    send(batch);
                }
                if (running && lastSendNanos + heartbeatNanos - System.nanoTime() <= 0) {
                    heartbeat();
                }
            } catch (InterruptedException e) {
                // running is false: the final flush follows
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable t) {
                CollectorDiagnostics.internalError(t);
            }
        }
        // final flush on shutdown; interrupt status is cleared so that the HTTP call can run
        Thread.interrupted();
        List<EventQueue.Queued> batch = new ArrayList<>();
        try {
            queue.drainTo(batch, Integer.MAX_VALUE);
            for (int from = 0; from < batch.size(); from += batchSize) {
                send(new ArrayList<>(batch.subList(from, Math.min(batch.size(), from + batchSize))));
            }
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
        }
    }

    /** Sends one batch; never throws except for JVM errors. */
    void send(List<EventQueue.Queued> events) {
        if (events.isEmpty()) {
            return;
        }
        lastSendNanos = System.nanoTime();
        long dropped = queue.takeDropped();
        try {
            transport.send(JsonWriter.write(batch(dropped, events)));
            sentBatches.incrementAndGet();
            sentEvents.addAndGet(events.size());
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            if (t instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            queue.addDropped(dropped);
            failed(events.size());
            long failures = failedBatches.get();
            String message = "qopt collector could not send a batch (" + t.getClass().getName()
                    + "); dropped " + events.size() + " events, failed batches so far: " + failures;
            if (failures == 1) {
                CollectorDiagnostics.warn(message);
            } else {
                CollectorDiagnostics.debug(message);
            }
        }
    }

    /**
     * Sends an empty batch, which also carries the count of dropped events. A failure is not counted as a failed
     * batch and is logged at debug level only: the next statement batch reports the trouble.
     */
    void heartbeat() {
        lastSendNanos = System.nanoTime();
        long dropped = queue.takeDropped();
        try {
            transport.send(JsonWriter.write(batch(dropped, List.of())));
            sentHeartbeats.incrementAndGet();
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            if (t instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            queue.addDropped(dropped);
            CollectorDiagnostics.debug("qopt collector could not send a heartbeat (" + t.getClass().getName() + ")");
        }
    }

    private EventBatch batch(long dropped, List<EventQueue.Queued> events) {
        return new EventBatch(Protocol.VERSION, appName, collectorVersion, System.currentTimeMillis(), dropped,
                events.stream().map(event -> event.countedStatement(repeatedRows)).filter(Objects::nonNull).toList(), source,
                events.stream().map(EventQueue.Queued::request).filter(Objects::nonNull).toList(),
                appVersion, queues());
    }

    void watchQueues(Supplier<List<QueueLag>> source) {
        queues = source;
    }

    /** Null between two readings, without Kafka and after an error, which must not cost the batch. */
    private List<QueueLag> queues() {
        Supplier<List<QueueLag>> source = queues;
        long now = System.nanoTime();
        if (source == null || (queuesReadNanos != 0 && now - queuesReadNanos < QUEUES_NANOS)) {
            return null;
        }
        queuesReadNanos = now;
        try {
            List<QueueLag> read = source.get();
            return read == null || read.isEmpty() ? null : read;
        } catch (RuntimeException | LinkageError e) {
            CollectorDiagnostics.internalError(e);
            return null;
        }
    }

    private void failed(int events) {
        failedBatches.incrementAndGet();
        failedEvents.addAndGet(events);
        queue.addDropped(events);
    }

    long sentBatches() {
        return sentBatches.get();
    }

    long sentEvents() {
        return sentEvents.get();
    }

    long failedBatches() {
        return failedBatches.get();
    }

    long failedEvents() {
        return failedEvents.get();
    }

    long sentHeartbeats() {
        return sentHeartbeats.get();
    }
}
