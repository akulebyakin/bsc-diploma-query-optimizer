package io.github.akulebyakin.qopt.verdict;

import org.apache.commons.math3.distribution.TDistribution;

/**
 * Verdict of ADR 0006, rule 1 as amended by ADR 0070: Welch t-interval on log run times, ratio of geometric means (after / before).
 *
 * <p>Rules, applied in this order:
 * <ol>
 *   <li>baseline CV &gt; {@code cvLimit} gives {@link Verdict#INCONCLUSIVE}, unless the whole interval is a clear
 *       effect: below {@link #CLEAR_IMPROVEMENT} or above {@link #CLEAR_DEGRADATION};</li>
 *   <li>CI upper bound &lt; 1 gives {@link Verdict#IMPROVES};</li>
 *   <li>CI lower bound &gt; 1 gives {@link Verdict#DEGRADES};</li>
 *   <li>CI within [{@code neutralLower}, {@code neutralUpper}] (bounds inclusive) gives {@link Verdict#NEUTRAL};</li>
 *   <li>otherwise {@link Verdict#INCONCLUSIVE}.</li>
 * </ol>
 * Stateless; every call is a pure function of its arguments.
 */
public final class VerdictCalculator {

    /** On a noisy baseline the interval must lie entirely below this ratio to be an improvement (ADR 0070). */
    public static final double CLEAR_IMPROVEMENT = 0.80;

    /** On a noisy baseline the interval must lie entirely above this ratio to be a degradation: 1 / 0.80. */
    public static final double CLEAR_DEGRADATION = 1.25;

    private VerdictCalculator() {
    }

    /** Evaluates with {@link VerdictConfig#defaults()}. */
    public static VerdictResult evaluate(double[] before, double[] after) {
        return evaluate(before, after, VerdictConfig.defaults());
    }

    /**
     * @param before baseline run times, positive and finite, at least {@code config.minRuns()} values
     * @param after  run times with the change applied, same unit and rules as {@code before}
     * @throws IllegalArgumentException if a variant has too few runs or a value is not positive and finite
     */
    public static VerdictResult evaluate(double[] before, double[] after, VerdictConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        validate("before", before, config.minRuns());
        validate("after", after, config.minRuns());
        double[] b = before.clone();
        double[] a = after.clone();
        requireNoOverflow("before", b);
        requireNoOverflow("after", a);

        double[] logB = Stats.log(b);
        double[] logA = Stats.log(a);
        double diff = Stats.mean(logA) - Stats.mean(logB);
        double vB = Stats.sampleVariance(logB) / b.length;
        double vA = Stats.sampleVariance(logA) / a.length;
        double se = Math.sqrt(vA + vB);

        double df;
        double halfWidth;
        if (se == 0) {
            // all runs identical within each variant: the interval collapses to the point estimate
            df = b.length + a.length - 2;
            halfWidth = 0;
        } else {
            df = (vA + vB) * (vA + vB) / (vA * vA / (a.length - 1) + vB * vB / (b.length - 1));
            TDistribution t = new TDistribution(null, df, TDistribution.DEFAULT_INVERSE_ABSOLUTE_ACCURACY);
            halfWidth = t.inverseCumulativeProbability(1 - (1 - config.confidence()) / 2) * se;
        }
        double ratio = Math.exp(diff);
        double ciLower = Math.exp(diff - halfWidth);
        double ciUpper = Math.exp(diff + halfWidth);
        double cv = Stats.coefficientOfVariation(b);

        Verdict verdict = decide(cv, ciLower, ciUpper, config);
        boolean harmful = isHarmful(ciLower, config);
        BootstrapInterval bootstrap = BcaBootstrap.ratioOfMeans(b, a, config.confidence(),
                config.bootstrapResamples(), config.bootstrapSeed());

        return new VerdictResult(Stats.summarize(b), Stats.summarize(a), ratio, ciLower, ciUpper, df, 1 / ratio, cv,
                verdict, harmful, bootstrap, config);
    }

    /** The rule on already computed values; exposed for boundary tests and for re-deciding stored results. */
    public static Verdict decide(double baselineCv, double ciLower, double ciUpper, VerdictConfig config) {
        requireFinite("baselineCv", baselineCv);
        requireFinite("ciLower", ciLower);
        requireFinite("ciUpper", ciUpper);
        if (baselineCv > config.cvLimit() && !(ciUpper < CLEAR_IMPROVEMENT) && !(ciLower > CLEAR_DEGRADATION)) {
            return Verdict.INCONCLUSIVE;
        }
        if (ciUpper < 1) {
            return Verdict.IMPROVES;
        }
        if (ciLower > 1) {
            return Verdict.DEGRADES;
        }
        if (ciLower >= config.neutralLower() && ciUpper <= config.neutralUpper()) {
            return Verdict.NEUTRAL;
        }
        return Verdict.INCONCLUSIVE;
    }

    /** KPI3: harmful if the interval lower bound exceeds {@code harmfulThreshold}; the CV gate does not apply. */
    public static boolean isHarmful(double ciLower, VerdictConfig config) {
        requireFinite("ciLower", ciLower);
        return ciLower > config.harmfulThreshold();
    }

    private static void requireFinite(String name, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite, was " + value);
        }
    }

    /** Finite run times close to {@code Double.MAX_VALUE} overflow the sum or the squared deviations. */
    private static void requireNoOverflow(String name, double[] runs) {
        if (!Double.isFinite(Stats.mean(runs)) || !Double.isFinite(Stats.sampleVariance(runs))) {
            throw new IllegalArgumentException(name + " run times are too large: mean or variance overflows");
        }
    }

    private static void validate(String name, double[] runs, int minRuns) {
        if (runs == null) {
            throw new IllegalArgumentException(name + " runs must not be null");
        }
        if (runs.length < minRuns) {
            throw new IllegalArgumentException(
                    name + " has " + runs.length + " runs, at least " + minRuns + " are required");
        }
        for (int i = 0; i < runs.length; i++) {
            double v = runs[i];
            if (!(v > 0) || Double.isInfinite(v)) {
                throw new IllegalArgumentException(
                        name + "[" + i + "] = " + v + "; run times must be positive and finite");
            }
        }
    }
}
