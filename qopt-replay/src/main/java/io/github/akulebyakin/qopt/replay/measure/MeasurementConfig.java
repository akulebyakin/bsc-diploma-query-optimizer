package io.github.akulebyakin.qopt.replay.measure;

import java.time.Duration;

/**
 * Measurement protocol of ADR 0005. All values are recorded with the result.
 *
 * @param warmupRuns               discarded warm-up runs per variant (default 3, at least 1); calibration follows them
 * @param measuredRuns             measured runs per variant; at least 10 (US4.2), lower values are rejected
 * @param orderSeed                seed of the randomized interleaving of before and after runs
 * @param latencyPerStatementNanos fixed client-side latency added before every statement (default 0)
 * @param minRunNanos              target minimum run time; shorter workloads are repeated inside each run (default 50 ms)
 * @param maxRepetitions           upper bound of the repetition count
 */
public record MeasurementConfig(int warmupRuns, int measuredRuns, long orderSeed, long latencyPerStatementNanos,
                                long minRunNanos, int maxRepetitions) {

    public static final int MIN_MEASURED_RUNS = 10;
    public static final long DEFAULT_ORDER_SEED = 20261101L;

    public MeasurementConfig {
        if (measuredRuns < MIN_MEASURED_RUNS) {
            throw new IllegalArgumentException("at least " + MIN_MEASURED_RUNS
                    + " measured runs per variant are required (ADR 0005, US4.2), got " + measuredRuns);
        }
        if (warmupRuns < 1) {
            throw new IllegalArgumentException("at least one warm-up run is required for calibration");
        }
        if (latencyPerStatementNanos < 0 || minRunNanos < 0) {
            throw new IllegalArgumentException("latency and minimum run time must not be negative");
        }
        if (maxRepetitions < 1) {
            throw new IllegalArgumentException("maxRepetitions must be at least 1");
        }
    }

    public static MeasurementConfig defaults() {
        return new MeasurementConfig(3, MIN_MEASURED_RUNS, DEFAULT_ORDER_SEED, 0, Duration.ofMillis(50).toNanos(), 1000);
    }

    public MeasurementConfig withMeasuredRuns(int value) {
        return new MeasurementConfig(warmupRuns, value, orderSeed, latencyPerStatementNanos, minRunNanos, maxRepetitions);
    }

    public MeasurementConfig withOrderSeed(long value) {
        return new MeasurementConfig(warmupRuns, measuredRuns, value, latencyPerStatementNanos, minRunNanos, maxRepetitions);
    }

    public MeasurementConfig withLatencyPerStatement(Duration value) {
        return new MeasurementConfig(warmupRuns, measuredRuns, orderSeed, value.toNanos(), minRunNanos, maxRepetitions);
    }

    public MeasurementConfig withMinRun(Duration value) {
        return new MeasurementConfig(warmupRuns, measuredRuns, orderSeed, latencyPerStatementNanos, value.toNanos(), maxRepetitions);
    }
}
