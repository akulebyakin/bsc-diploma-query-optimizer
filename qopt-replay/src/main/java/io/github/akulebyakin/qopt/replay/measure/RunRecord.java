package io.github.akulebyakin.qopt.replay.measure;

/**
 * One run in execution order.
 *
 * @param sequence    position in the execution order, starting at 0
 * @param variant     variant that ran
 * @param phase       calibration and warm-up runs are discarded; only measured runs enter the verdict
 * @param repetitions workload repetitions inside the run
 * @param sample      raw measurement
 */
public record RunRecord(int sequence, Variant variant, Phase phase, int repetitions, RunSample sample) {

    public enum Phase { CALIBRATION, WARMUP, MEASURED }

    /** True for a discarded run (calibration or warm-up). */
    public boolean warmup() {
        return phase != Phase.MEASURED;
    }
}
