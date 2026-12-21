package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.measure.RunRecord;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

import java.util.List;

/**
 * Outcome of one verification: every run (warm-ups flagged), the verdict of {@code qopt-verdict} computed from the
 * measured wall times in milliseconds, and the evidence.
 */
public record VerificationResult(Kind kind, List<RunRecord> runs, VerdictResult verdict, Evidence evidence) {

    public enum Kind { INDEX, N_PLUS_ONE, BATCH_WRITE }

    public VerificationResult {
        runs = List.copyOf(runs);
    }

    public List<RunRecord> measured(Variant variant) {
        return runs.stream().filter(r -> !r.warmup() && r.variant() == variant).toList();
    }

    /** Measured wall times in nanoseconds, in execution order. */
    public long[] wallNanos(Variant variant) {
        return measured(variant).stream().mapToLong(r -> r.sample().wallNanos()).toArray();
    }

    /** Statements (round trips) per measured run, in execution order. */
    public int[] statementCounts(Variant variant) {
        return measured(variant).stream().mapToInt(r -> r.sample().statements()).toArray();
    }
}
