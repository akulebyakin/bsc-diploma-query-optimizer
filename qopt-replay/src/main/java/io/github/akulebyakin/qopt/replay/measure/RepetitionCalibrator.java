package io.github.akulebyakin.qopt.replay.measure;

/**
 * Number of workload repetitions per run (ADR 0005: a run shorter than about 50 ms repeats the workload). Calibrated
 * once from the faster variant, so both variants execute the same amount of work per run.
 */
public final class RepetitionCalibrator {

    private RepetitionCalibrator() {
    }

    /**
     * @param fastestSingleNanos wall time of one workload execution of the faster variant
     * @return 1 if that execution already takes {@code minRunNanos}; otherwise {@code ceil(minRunNanos / fastest)},
     * at most {@code maxRepetitions}
     */
    public static int repetitions(long fastestSingleNanos, long minRunNanos, int maxRepetitions) {
        if (fastestSingleNanos < 0) {
            throw new IllegalArgumentException("duration must not be negative");
        }
        if (fastestSingleNanos >= minRunNanos) {
            return 1;
        }
        long reps = (minRunNanos + Math.max(fastestSingleNanos, 1) - 1) / Math.max(fastestSingleNanos, 1);
        return (int) Math.min(reps, maxRepetitions);
    }
}
