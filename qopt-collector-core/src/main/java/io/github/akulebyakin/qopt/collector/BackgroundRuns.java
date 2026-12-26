package io.github.akulebyakin.qopt.collector;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Starts and reports runs of background work (ADR 0086): one execution of a job, activity or listener. A run fills the
 * same fields as an HTTP request, so its statements are grouped, analysed and shown like those of a request.
 *
 * <pre>{@code
 * try (BackgroundRuns.Run run = runs.start(WorkKind.JOB, "InvoiceJob.sendPending")) {
 *     // work
 * }
 * }</pre>
 *
 * <p>Fail-open: neither {@link #start} nor {@link Run#close} throws.
 */
public final class BackgroundRuns {

    private static final Run NOT_STARTED = () -> { };

    private final Supplier<Collector> collector;

    /** @param collector the collector, or null from the supplier while collection is off */
    public BackgroundRuns(Supplier<Collector> collector) {
        this.collector = collector;
    }

    /** Starts a run on the current thread; inside a request or another run the work belongs to that one. */
    public Run start(WorkKind kind, String name) {
        try {
            Collector target = collector.get();
            if (target == null || !RequestContext.beginUnit(kind, name,
                    sampled(ThreadLocalRandom.current().nextInt(), target.backgroundSampleRate()))) {
                return NOT_STARTED;
            }
            return () -> finish(target);
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
            return NOT_STARTED;
        }
    }

    private static void finish(Collector target) {
        try {
            target.record(RequestContext.finish());
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
        }
    }

    /** The same decision for the same number, so that all statements of one run are kept or left out together. */
    static boolean sampled(int number, double rate) {
        // spreads neighbouring numbers (connection ids) over the whole range
        int mixed = number * 0x9E3779B9;
        mixed ^= mixed >>> 15;
        mixed *= 0x85EBCA6B;
        mixed ^= mixed >>> 13;
        return (mixed & 0x7FFFFFFF) < rate * 0x80000000L;
    }

    /** A started run; closing it reports its time. */
    @FunctionalInterface
    public interface Run extends AutoCloseable {

        @Override
        void close();
    }
}
