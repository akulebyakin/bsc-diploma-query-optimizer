package io.github.akulebyakin.qopt.verdict;

import java.util.Arrays;
import org.apache.commons.math3.distribution.NormalDistribution;
import org.apache.commons.math3.random.MersenneTwister;

/**
 * Two-sample BCa bootstrap of {@code mean(after) / mean(before)} (Efron and Tibshirani 1993, ch. 14). Each resample
 * draws the before and the after runs independently with replacement (stratified by variant). The acceleration uses
 * the multi-sample jackknife formula, the same as SciPy {@code stats.bootstrap(method="BCa")}.
 */
final class BcaBootstrap {

    private static final NormalDistribution STANDARD_NORMAL = new NormalDistribution(null, 0, 1,
            NormalDistribution.DEFAULT_INVERSE_ABSOLUTE_ACCURACY);

    private BcaBootstrap() {
    }

    static BootstrapInterval ratioOfMeans(double[] before, double[] after, double confidence, int resamples,
            long seed) {
        double estimate = Stats.mean(after) / Stats.mean(before);
        double[] replicates = sortedReplicates(before, after, resamples, seed);
        double z0 = biasCorrection(replicates, estimate);
        double a = acceleration(before, after);
        double[] bounds = bounds(replicates, z0, a, confidence);
        return new BootstrapInterval(estimate, bounds[0], bounds[1], z0, a, resamples, seed);
    }

    /** Bootstrap replicates of {@code mean(after) / mean(before)}, sorted ascending. */
    static double[] sortedReplicates(double[] before, double[] after, int resamples, long seed) {
        // MersenneTwister from the pinned Commons Math: same sequence on every JVM for the same seed
        MersenneTwister random = new MersenneTwister(seed);
        double[] replicates = new double[resamples];
        for (int b = 0; b < resamples; b++) {
            replicates[b] = resampledMean(after, random) / resampledMean(before, random);
        }
        Arrays.sort(replicates);
        return replicates;
    }

    /**
     * {@code z0 = inverse normal of (#{r < estimate} + #{r <= estimate}) / (2B)}: ties count half; the proportion is
     * kept within {@code [0.5/B, 1 - 0.5/B]} so that {@code z0} stays finite.
     */
    static double biasCorrection(double[] replicates, double estimate) {
        int below = 0;
        int belowOrEqual = 0;
        for (double r : replicates) {
            if (r < estimate) {
                below++;
            }
            if (r <= estimate) {
                belowOrEqual++;
            }
        }
        double proportion = (below + belowOrEqual) / (2.0 * replicates.length);
        double edge = 0.5 / replicates.length;
        proportion = Math.min(Math.max(proportion, edge), 1 - edge);
        return STANDARD_NORMAL.inverseCumulativeProbability(proportion);
    }

    /**
     * BCa bounds: type 7 percentiles of the sorted replicates at the adjusted levels of {@code (1 - confidence) / 2}
     * and {@code 1 - (1 - confidence) / 2}. A bound is NaN when its adjusted level is undefined.
     */
    static double[] bounds(double[] sortedReplicates, double z0, double a, double confidence) {
        double tail = (1 - confidence) / 2;
        return new double[] {
                percentileOrNaN(sortedReplicates, adjustedLevel(z0, a, tail)),
                percentileOrNaN(sortedReplicates, adjustedLevel(z0, a, 1 - tail))};
    }

    /**
     * {@code Phi(z0 + z / (1 - a z))} with {@code z = z0 + Phi^-1(level)}. Returns NaN when {@code 1 - a z <= 0}: the
     * BCa transformation is then not monotone and no level is defined. This needs {@code |a z| >= 1}, far outside the
     * range of the acceleration for run times ({@code |a|} is about 0.01 in the worked examples).
     */
    static double adjustedLevel(double z0, double a, double level) {
        double z = z0 + STANDARD_NORMAL.inverseCumulativeProbability(level);
        double denominator = 1 - a * z;
        if (!(denominator > 0)) {
            return Double.NaN;
        }
        return STANDARD_NORMAL.cumulativeProbability(z0 + z / denominator);
    }

    private static double percentileOrNaN(double[] sorted, double level) {
        return Double.isNaN(level) ? Double.NaN : Stats.percentileSorted(sorted, level);
    }

    private static double resampledMean(double[] x, MersenneTwister random) {
        double sum = 0;
        for (int i = 0; i < x.length; i++) {
            sum += x[random.nextInt(x.length)];
        }
        return sum / x.length;
    }

    /**
     * {@code a = sum_j sum_i U_ji^3 / n_j^3 / (6 (sum_j sum_i U_ji^2 / n_j^2)^(3/2))} with
     * {@code U_ji = (n_j - 1)(mean_i theta_(ji) - theta_(ji))}, where {@code theta_(ji)} leaves out run i of variant j.
     * Returns 0 when all jackknife values are equal.
     */
    static double acceleration(double[] before, double[] after) {
        double meanBefore = Stats.mean(before);
        double meanAfter = Stats.mean(after);
        double[] jackBefore = new double[before.length];
        for (int i = 0; i < before.length; i++) {
            jackBefore[i] = meanAfter / leaveOneOutMean(before, i);
        }
        double[] jackAfter = new double[after.length];
        for (int i = 0; i < after.length; i++) {
            jackAfter[i] = leaveOneOutMean(after, i) / meanBefore;
        }
        double num = cubedTerm(jackBefore) + cubedTerm(jackAfter);
        double den = squaredTerm(jackBefore) + squaredTerm(jackAfter);
        if (den == 0) {
            return 0;
        }
        return num / (6 * Math.pow(den, 1.5));
    }

    private static double leaveOneOutMean(double[] x, int skip) {
        double sum = 0;
        for (int i = 0; i < x.length; i++) {
            if (i != skip) {
                sum += x[i];
            }
        }
        return sum / (x.length - 1);
    }

    private static double cubedTerm(double[] jack) {
        int n = jack.length;
        double m = Stats.mean(jack);
        double sum = 0;
        for (double t : jack) {
            double u = (n - 1) * (m - t);
            sum += u * u * u;
        }
        return sum / ((double) n * n * n);
    }

    private static double squaredTerm(double[] jack) {
        int n = jack.length;
        double m = Stats.mean(jack);
        double sum = 0;
        for (double t : jack) {
            double u = (n - 1) * (m - t);
            sum += u * u;
        }
        return sum / ((double) n * n);
    }
}
