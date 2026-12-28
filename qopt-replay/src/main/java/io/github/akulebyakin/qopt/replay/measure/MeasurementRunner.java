package io.github.akulebyakin.qopt.replay.measure;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Runs the protocol of ADR 0005 against two run executors. Independent of JDBC, so it can be tested with fakes.
 * <ol>
 *   <li>Warm-up: {@code warmupRuns} discarded rounds, each one run per variant (before, then after). The first round
 *       executes the workload once; every later round uses the repetition count calibrated from the fastest
 *       per-execution time seen so far, so the last warm-ups are close to the measured load.</li>
 *   <li>Calibration, once, after the warm-ups: the repetition count follows from the fastest per-execution time of all
 *       warm-up runs (wall time / repetitions), one count for both variants.</li>
 *   <li>Measurement: {@code measuredRuns} runs per variant in the seeded interleaved order.</li>
 * </ol>
 * The measurement notes when the repetition count hit {@code maxRepetitions} or a variant's median measured run is
 * still below {@code minRunNanos}.
 */
public final class MeasurementRunner {

    private MeasurementRunner() {
    }

    public static Measurement run(RunExecutor before, RunExecutor after, MeasurementConfig config) throws Exception {
        return run(before, after, config, run -> { });
    }

    /** @param nextRun gets the number of each measured run (from 1, over both variants) before the run starts */
    public static Measurement run(RunExecutor before, RunExecutor after, MeasurementConfig config, IntConsumer nextRun)
            throws Exception {
        Map<Variant, RunExecutor> executors = new EnumMap<>(Variant.class);
        executors.put(Variant.BEFORE, before);
        executors.put(Variant.AFTER, after);
        List<RunRecord> runs = new ArrayList<>();
        long fastest = Long.MAX_VALUE;
        int repetitions = 1;
        for (int i = 0; i < config.warmupRuns(); i++) {
            for (Variant v : Variant.values()) {
                RunSample s = executors.get(v).run(repetitions);
                runs.add(new RunRecord(runs.size(), v, RunRecord.Phase.WARMUP, repetitions, s));
                fastest = Math.min(fastest, s.wallNanos() / repetitions);
            }
            repetitions = RepetitionCalibrator.repetitions(fastest, config.minRunNanos(), config.maxRepetitions());
        }
        List<Variant> order = RunOrder.interleaved(config.measuredRuns(), config.orderSeed());
        int measured = 0;
        for (Variant v : order) {
            nextRun.accept(++measured);
            RunSample s = executors.get(v).run(repetitions);
            runs.add(new RunRecord(runs.size(), v, RunRecord.Phase.MEASURED, repetitions, s));
        }
        List<String> notes = new ArrayList<>();
        if (repetitions == config.maxRepetitions() && (long) fastest * repetitions < config.minRunNanos()) {
            notes.add("repetition count capped at maxRepetitions=" + repetitions);
        }
        for (Variant v : Variant.values()) {
            long[] wall = runs.stream().filter(r -> !r.warmup() && r.variant() == v)
                    .mapToLong(r -> r.sample().wallNanos()).sorted().toArray();
            long median = wall.length % 2 == 1 ? wall[wall.length / 2] : (wall[wall.length / 2 - 1] + wall[wall.length / 2]) / 2;
            if (median < config.minRunNanos()) {
                notes.add(String.format(Locale.ROOT, "%s median measured run %.3f ms is below the minimum run time %.3f ms",
                        v, median / 1e6, config.minRunNanos() / 1e6));
            }
        }
        return new Measurement(runs, repetitions, fastest, order, config, notes);
    }
}
