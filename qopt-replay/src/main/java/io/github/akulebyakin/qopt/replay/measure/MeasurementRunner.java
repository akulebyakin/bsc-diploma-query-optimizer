package io.github.akulebyakin.qopt.replay.measure;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the protocol of ADR 0005 against two run executors. Independent of JDBC, so it can be tested with fakes.
 * <ol>
 *   <li>Calibration, once: one single workload execution per variant (discarded); the repetition count follows from
 *       the faster variant.</li>
 *   <li>Warm-up: {@code warmupRuns} discarded runs per variant, alternating before/after, with the calibrated
 *       repetition count, so a warm-up run is the same work as a measured run.</li>
 *   <li>Measurement: {@code measuredRuns} runs per variant in the seeded interleaved order.</li>
 * </ol>
 */
public final class MeasurementRunner {

    private MeasurementRunner() {
    }

    public static Measurement run(RunExecutor before, RunExecutor after, MeasurementConfig config) throws Exception {
        Map<Variant, RunExecutor> executors = new EnumMap<>(Variant.class);
        executors.put(Variant.BEFORE, before);
        executors.put(Variant.AFTER, after);
        List<RunRecord> runs = new ArrayList<>();
        long fastest = Long.MAX_VALUE;
        for (Variant v : Variant.values()) {
            RunSample s = executors.get(v).run(1);
            runs.add(new RunRecord(runs.size(), v, RunRecord.Phase.CALIBRATION, 1, s));
            fastest = Math.min(fastest, s.wallNanos());
        }
        int repetitions = RepetitionCalibrator.repetitions(fastest, config.minRunNanos(), config.maxRepetitions());
        for (int i = 0; i < config.warmupRuns(); i++) {
            for (Variant v : Variant.values()) {
                RunSample s = executors.get(v).run(repetitions);
                runs.add(new RunRecord(runs.size(), v, RunRecord.Phase.WARMUP, repetitions, s));
            }
        }
        List<Variant> order = RunOrder.interleaved(config.measuredRuns(), config.orderSeed());
        for (Variant v : order) {
            RunSample s = executors.get(v).run(repetitions);
            runs.add(new RunRecord(runs.size(), v, RunRecord.Phase.MEASURED, repetitions, s));
        }
        return new Measurement(runs, repetitions, fastest, order, config);
    }
}
