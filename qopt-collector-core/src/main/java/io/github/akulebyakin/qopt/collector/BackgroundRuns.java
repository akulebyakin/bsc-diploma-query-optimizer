package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.RequestEvent;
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

    /** Name of the SQL on this thread that belongs to no run, see {@link #named}. */
    private static final ThreadLocal<String> THREAD_WORK = new ThreadLocal<>();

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

    /**
     * Passes the current run on to a task for another thread (ADR 0098). The SQL of the task is a run of its own,
     * {@code JOB InvoiceJob.sendPending [pool]}, with its own duration, because tasks run in parallel. A run that the
     * task starts itself, e.g. of an {@code @Async} method, keeps its name. Outside background work the task is
     * returned as it is.
     */
    public Runnable passOn(Runnable task) {
        RequestContext.Info run = RequestContext.current();
        if (run == null || !run.background) {
            return task;
        }
        return () -> {
            RequestContext.Info pooled = RequestContext.beginPoolTask(run);
            try {
                task.run();
            } finally {
                endPoolTask(pooled);
            }
        };
    }

    private void endPoolTask(RequestContext.Info pooled) {
        try {
            if (pooled == null || RequestContext.current() != pooled) {
                return;
            }
            RequestEvent event = RequestContext.finish();
            Collector target = event == null ? null : collector.get();
            if (target != null) {
                target.record(event);
            }
        } catch (RuntimeException e) {
            CollectorDiagnostics.internalError(e);
        }
    }

    /**
     * Names the SQL of this thread that belongs to no run, e.g. {@code Workflow OrderWorkflow}: it is reported as
     * {@code OTHER Workflow OrderWorkflow} and still has no duration (ADR 0098). Closing brings the former name back.
     */
    public static Run named(String work) {
        String former = THREAD_WORK.get();
        THREAD_WORK.set(work);
        return () -> {
            if (former == null) {
                THREAD_WORK.remove();
            } else {
                THREAD_WORK.set(former);
            }
        };
    }

    /** Set by {@link #named}, otherwise null. */
    static String threadWork() {
        return THREAD_WORK.get();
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
