package io.github.akulebyakin.qopt.verdict;

/**
 * Parameters of the verdict (ADR 0006). {@link #defaults()} gives the accepted values.
 *
 * @param minRuns            minimum number of runs per variant (US4.2: 10)
 * @param confidence         two-sided confidence level of both intervals (0.95)
 * @param cvLimit            baseline coefficient of variation above which a result counts as noisy (0.10); a remark for
 *                           the reader, no rule of the verdict (ADR 0074)
 * @param neutralLower       lower edge of the neutral zone for the ratio after / before (0.95)
 * @param neutralUpper       upper edge of the neutral zone (1.05)
 * @param harmfulThreshold   ratio that the interval lower bound must exceed to flag a change harmful (KPI3: 1.05)
 * @param bootstrapResamples number of bootstrap resamples of the sensitivity interval (10,000)
 * @param bootstrapSeed      seed of the bootstrap random generator; same seed and input give the same interval
 */
public record VerdictConfig(
        int minRuns,
        double confidence,
        double cvLimit,
        double neutralLower,
        double neutralUpper,
        double harmfulThreshold,
        int bootstrapResamples,
        long bootstrapSeed) {

    public static final long DEFAULT_SEED = 20261028L;

    /** Smallest accepted number of bootstrap resamples; BCa needs enough resamples in the tails. */
    public static final int MIN_BOOTSTRAP_RESAMPLES = 500;

    public VerdictConfig {
        if (minRuns < 2) {
            throw new IllegalArgumentException("minRuns must be at least 2, was " + minRuns);
        }
        if (!(confidence > 0 && confidence < 1)) {
            throw new IllegalArgumentException("confidence must be in (0, 1), was " + confidence);
        }
        if (!(cvLimit > 0) || Double.isInfinite(cvLimit)) {
            throw new IllegalArgumentException("cvLimit must be positive and finite, was " + cvLimit);
        }
        if (!(neutralLower > 0 && neutralLower < 1 && neutralUpper > 1) || Double.isInfinite(neutralUpper)) {
            throw new IllegalArgumentException(
                    "neutral zone must satisfy 0 < lower < 1 < upper, was [" + neutralLower + ", " + neutralUpper + "]");
        }
        if (!(harmfulThreshold >= 1) || Double.isInfinite(harmfulThreshold)) {
            throw new IllegalArgumentException("harmfulThreshold must be at least 1, was " + harmfulThreshold);
        }
        if (bootstrapResamples < MIN_BOOTSTRAP_RESAMPLES) {
            throw new IllegalArgumentException(
                    "bootstrapResamples must be at least " + MIN_BOOTSTRAP_RESAMPLES + ", was " + bootstrapResamples);
        }
    }

    /** ADR 0006 values: 10 runs, 95%, CV 10%, neutral [0.95, 1.05], harmful 1.05, 10,000 resamples. */
    public static VerdictConfig defaults() {
        return new VerdictConfig(10, 0.95, 0.10, 0.95, 1.05, 1.05, 10_000, DEFAULT_SEED);
    }

    public VerdictConfig withMinRuns(int value) {
        return new VerdictConfig(value, confidence, cvLimit, neutralLower, neutralUpper, harmfulThreshold,
                bootstrapResamples, bootstrapSeed);
    }

    public VerdictConfig withCvLimit(double value) {
        return new VerdictConfig(minRuns, confidence, value, neutralLower, neutralUpper, harmfulThreshold,
                bootstrapResamples, bootstrapSeed);
    }

    public VerdictConfig withBootstrap(int resamples, long seed) {
        return new VerdictConfig(minRuns, confidence, cvLimit, neutralLower, neutralUpper, harmfulThreshold,
                resamples, seed);
    }
}
