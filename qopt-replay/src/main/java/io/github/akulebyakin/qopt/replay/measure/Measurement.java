package io.github.akulebyakin.qopt.replay.measure;

import java.util.List;

/**
 * Output of the protocol.
 *
 * @param runs             all runs in execution order, warm-ups included (flagged)
 * @param repetitions      workload repetitions per measured run
 * @param calibrationNanos fastest per-execution time of the warm-up runs, used for the calibration
 * @param order            order of the measured runs
 * @param config           protocol parameters used
 * @param notes            capped repetitions or medians below the minimum run time
 */
public record Measurement(List<RunRecord> runs, int repetitions, long calibrationNanos, List<Variant> order,
                          MeasurementConfig config, List<String> notes) {

    public Measurement {
        runs = List.copyOf(runs);
        order = List.copyOf(order);
        notes = List.copyOf(notes);
    }

    public List<RunRecord> measured(Variant variant) {
        return runs.stream().filter(r -> !r.warmup() && r.variant() == variant).toList();
    }

    /** Measured wall times of a variant in milliseconds, in execution order. */
    public double[] millis(Variant variant) {
        return measured(variant).stream().mapToDouble(r -> r.sample().wallNanos() / 1e6).toArray();
    }
}
