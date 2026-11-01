package io.github.akulebyakin.qopt.replay.measure;

import java.util.List;

/**
 * Output of the protocol.
 *
 * @param runs             all runs in execution order, calibration and warm-ups included (flagged)
 * @param repetitions      workload repetitions per measured run
 * @param calibrationNanos single-execution time of the faster variant used for the calibration
 * @param order            order of the measured runs
 * @param config           protocol parameters used
 */
public record Measurement(List<RunRecord> runs, int repetitions, long calibrationNanos, List<Variant> order,
                          MeasurementConfig config) {

    public Measurement {
        runs = List.copyOf(runs);
        order = List.copyOf(order);
    }

    public List<RunRecord> measured(Variant variant) {
        return runs.stream().filter(r -> !r.warmup() && r.variant() == variant).toList();
    }

    /** Measured wall times of a variant in milliseconds, in execution order. */
    public double[] millis(Variant variant) {
        return measured(variant).stream().mapToDouble(r -> r.sample().wallNanos() / 1e6).toArray();
    }
}
