package io.github.akulebyakin.qopt.replay.measure;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongSupplier;

/**
 * Counts statements (round trips) of a run and adds the configured client-side latency before each one (ADR 0005).
 * The latency is a model of network cost; it is spent by parking the thread until the deadline, so it is part of the
 * measured wall time; the last {@value #SPIN_NANOS} ns are spun instead of parked to limit the overshoot. Both the
 * configured total and the time actually spent waiting are kept. With {@link #beforeStatement(ReplayedQuery)} it also
 * keeps the statements and the time of each query (ADR 0108), at the cost of one reading of the clock per statement.
 */
public final class RoundTripMeter {

    static final long SPIN_NANOS = 50_000;

    private final long latencyNanos;
    private final LongSupplier clock;
    private int statements;
    private long waitedNanos;
    private final Map<ReplayedQuery, long[]> queries = new LinkedHashMap<>();
    private long[] current;
    private long currentSince;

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

    /** Call immediately before sending a statement of {@code query}; its time lasts until the next statement. */
    public void beforeStatement(ReplayedQuery query) {
        long now = clock.getAsLong();
        endStatement(now);
        current = queries.computeIfAbsent(query, q -> new long[2]);
        current[0]++;
        currentSince = now;
        beforeStatement();
    }

    /** Ends the time of the last statement; call after the last execution of a run. */
    public void finish() {
        if (current != null) {
            endStatement(clock.getAsLong());
        }
    }

    private void endStatement(long now) {
        if (current != null) {
            current[1] += now - currentSince;
            current = null;
        }
    }

    /** Statements and time of each query since the last reset, in the order of their first statement. */
    public List<QueryTime> queries() {
        return queries.entrySet().stream().map(e -> new QueryTime(e.getKey().label(), e.getKey().sql(),
                e.getValue()[0], e.getValue()[1])).toList();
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
        queries.clear();
        current = null;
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
