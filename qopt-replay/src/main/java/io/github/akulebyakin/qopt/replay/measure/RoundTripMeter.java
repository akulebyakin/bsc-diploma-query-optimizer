package io.github.akulebyakin.qopt.replay.measure;

import java.util.concurrent.locks.LockSupport;
import java.util.function.LongSupplier;

/**
 * Counts statements (round trips) of a run and adds the configured client-side latency before each one (ADR 0005).
 * The latency is a model of network cost; it is spent by parking the thread until the deadline, so it is part of the
 * measured wall time; the last {@value #SPIN_NANOS} ns are spun instead of parked to limit the overshoot. Both the
 * configured total and the time actually spent waiting are kept.
 */
public final class RoundTripMeter {

    static final long SPIN_NANOS = 50_000;

    private final long latencyNanos;
    private final LongSupplier clock;
    private int statements;
    private long waitedNanos;

    public RoundTripMeter(long latencyNanos) {
        this(latencyNanos, System::nanoTime);
    }

    RoundTripMeter(long latencyNanos, LongSupplier clock) {
        if (latencyNanos < 0) {
            throw new IllegalArgumentException("latency must not be negative");
        }
        this.latencyNanos = latencyNanos;
        this.clock = clock;
    }

    /** Call immediately before sending a statement. */
    public void beforeStatement() {
        statements++;
        if (latencyNanos == 0) {
            return;
        }
        long start = clock.getAsLong();
        long deadline = start + latencyNanos;
        long remaining;
        while ((remaining = deadline - clock.getAsLong()) > SPIN_NANOS) {
            LockSupport.parkNanos(remaining - SPIN_NANOS);
        }
        while (deadline - clock.getAsLong() > 0) {
            Thread.onSpinWait();
        }
        waitedNanos += clock.getAsLong() - start;
    }

    public void reset() {
        statements = 0;
        waitedNanos = 0;
    }

    public int statements() {
        return statements;
    }

    /** {@code statements x configured latency}: the latency the model adds. */
    public long injectedNanos() {
        return statements * latencyNanos;
    }

    /** Time actually spent waiting; at least {@link #injectedNanos()}, more by the parking overshoot. */
    public long waitedNanos() {
        return waitedNanos;
    }

    public long latencyNanos() {
        return latencyNanos;
    }
}
