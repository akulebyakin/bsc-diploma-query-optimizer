package io.github.akulebyakin.qopt.verdict;

import java.util.Arrays;

/** Small descriptive statistics used by the verdict. Package-private; inputs are validated by the caller. */
final class Stats {

    private Stats() {
    }

    static double mean(double[] x) {
        double sum = 0;
        for (double v : x) {
            sum += v;
        }
        return sum / x.length;
    }

    /** Unbiased sample variance (divisor n - 1), two-pass. */
    static double sampleVariance(double[] x) {
        double m = mean(x);
        double sum = 0;
        for (double v : x) {
            double d = v - m;
            sum += d * d;
        }
        return sum / (x.length - 1);
    }

    static double[] log(double[] x) {
        double[] out = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            out[i] = Math.log(x[i]);
        }
        return out;
    }

    /** Coefficient of variation: sample standard deviation (n - 1) divided by the arithmetic mean. */
    static double coefficientOfVariation(double[] x) {
        return Math.sqrt(sampleVariance(x)) / mean(x);
    }

    /**
     * Percentile by linear interpolation between order statistics (Hyndman-Fan type 7; R {@code quantile} default,
     * NumPy {@code percentile} default): {@code h = (n - 1) p}, result {@code x[floor h] + (h - floor h) (x[floor h + 1] - x[floor h])}
     * on the sorted values, 0-based.
     *
     * @param sorted values in ascending order
     * @param p      probability in [0, 1]
     */
    static double percentileSorted(double[] sorted, double p) {
        double h = (sorted.length - 1) * p;
        int lo = (int) Math.floor(h);
        if (lo >= sorted.length - 1) {
            return sorted[sorted.length - 1];
        }
        return sorted[lo] + (h - lo) * (sorted[lo + 1] - sorted[lo]);
    }

    static double percentile(double[] x, double p) {
        double[] sorted = x.clone();
        Arrays.sort(sorted);
        return percentileSorted(sorted, p);
    }

    static VariantSummary summarize(double[] x) {
        return new VariantSummary(x.length, Math.exp(mean(log(x))), mean(x), percentile(x, 0.5), percentile(x, 0.95));
    }
}
