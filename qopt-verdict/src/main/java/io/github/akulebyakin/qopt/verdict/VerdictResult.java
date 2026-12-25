package io.github.akulebyakin.qopt.verdict;

/**
 * Result of one verification (ADR 0006). All ratios are after / before, so values below 1 mean faster.
 *
 * @param before        statistics of the baseline runs
 * @param after         statistics of the runs with the change applied
 * @param ratio         ratio of geometric means {@code R = exp(mean(ln a) - mean(ln b))}
 * @param ciLower       lower bound of the Welch interval of {@code R}
 * @param ciUpper       upper bound of the Welch interval of {@code R}
 * @param welchDf       Welch-Satterthwaite degrees of freedom used for the t quantile
 * @param speedup       {@code 1 / R} (KPI2)
 * @param baselineCv    sample standard deviation of the raw before times divided by their arithmetic mean
 * @param verdict       outcome of the rule
 * @param harmful       {@code ciLower > harmfulThreshold} (KPI3); true for every {@code DEGRADES} with the default settings
 * @param bootstrap     BCa sensitivity interval of the ratio of arithmetic means
 * @param config        parameters used
 */
public record VerdictResult(
        VariantSummary before,
        VariantSummary after,
        double ratio,
        double ciLower,
        double ciUpper,
        double welchDf,
        double speedup,
        double baselineCv,
        Verdict verdict,
        boolean harmful,
        BootstrapInterval bootstrap,
        VerdictConfig config) {

    /** Interval of the speedup {@code 1 / R}: {@code [1 / ciUpper, 1 / ciLower]}. */
    public double speedupLower() {
        return 1.0 / ciUpper;
    }

    /** @see #speedupLower() */
    public double speedupUpper() {
        return 1.0 / ciLower;
    }
}
