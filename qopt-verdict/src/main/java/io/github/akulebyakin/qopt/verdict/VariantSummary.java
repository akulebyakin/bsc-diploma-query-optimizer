package io.github.akulebyakin.qopt.verdict;

/**
 * Descriptive statistics of the run times of one variant, in the unit of the input.
 *
 * @param n              number of runs
 * @param geometricMean  {@code exp(mean(ln x))}
 * @param arithmeticMean {@code mean(x)}
 * @param median         50th percentile, same definition as {@code p95}
 * @param p95            95th percentile, linear interpolation between order statistics (Hyndman-Fan type 7)
 */
public record VariantSummary(int n, double geometricMean, double arithmeticMean, double median, double p95) {
}
