package io.github.akulebyakin.qopt.api.verification.service;

/** Fixed values of a verification (UX spec SCR-07, ADR 0005, ADR 0006). */
public final class VerificationRules {

    /** Fewest measured runs per variant (V-08). */
    public static final int MIN_REPETITIONS = 10;
    /** Most measured runs per variant (V-08). */
    public static final int MAX_REPETITIONS = 50;
    /** Prefilled number of runs. */
    public static final int DEFAULT_REPETITIONS = 10;
    /** Warm-up runs per variant before the measured runs (ADR 0005, fixed). */
    public static final int WARMUP_RUNS = 3;
    /** Neutral zone of the ratio (ADR 0006). */
    public static final double NEUTRAL_LOWER = 0.95;
    public static final double NEUTRAL_UPPER = 1.05;
    /** Coefficient of variation of the baseline from which the result carries a remark (ADR 0074). */
    public static final double CV_LIMIT = 0.10;
    /** Step of a running verification whose worker has not reported one yet: it restores the copy. */
    public static final int FIRST_STEP = 1;
    /** Step of a finished verification on the progress page (SCR-08 shows four steps). */
    public static final int LAST_STEP = 4;

    private VerificationRules() {
    }
}
