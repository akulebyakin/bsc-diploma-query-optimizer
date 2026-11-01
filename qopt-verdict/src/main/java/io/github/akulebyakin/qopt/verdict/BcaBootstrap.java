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

        // MersenneTwister from the pinned Commons Math: same sequence on every JVM for the same seed
        MersenneTwister random = new MersenneTwister(seed);
        double[] replicates = new double[resamples];
        for (int b = 0; b < resamples; b++) {
            replicates[b] = resampledMean(after, random) / resampledMean(before, random);
        }
        Arrays.sort(replicates);

        // bias correction; ties count half, proportion kept away from 0 and 1 so that z0 stays finite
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
        double proportion = (below + belowOrEqual) / (2.0 * resamples);
        double edge = 0.5 / resamples;
        proportion = Math.min(Math.max(proportion, edge), 1 - edge);
        double z0 = STANDARD_NORMAL.inverseCumulativeProbability(proportion);

        double a = acceleration(before, after);

        double tail = (1 - confidence) / 2;
        double lower = Stats.percentileSorted(replicates, adjustedLevel(z0, a, tail));
        double upper = Stats.percentileSorted(replicates, adjustedLevel(z0, a, 1 - tail));
        return new BootstrapInterval(estimate, lower, upper, z0, a, resamples, seed);
    }

    private static double resampledMean(double[] x, MersenneTwister random) {
        double sum = 0;
        for (int i = 0; i < x.length; i++) {
            sum += x[random.nextInt(x.length)];
        }
        return sum / x.length;
    }

    private static double adjustedLevel(double z0, double a, double level) {
        double z = z0 + STANDARD_NORMAL.inverseCumulativeProbability(level);
        return STANDARD_NORMAL.cumulativeProbability(z0 + z / (1 - a * z));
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
