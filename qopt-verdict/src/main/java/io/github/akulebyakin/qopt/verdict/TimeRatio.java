package io.github.akulebyakin.qopt.verdict;

/**
 * Ratio of the geometric mean times after / before with its Welch interval and the verdict of ADR 0074: what decides a
 * {@link VerdictResult}, without its statistics and its bootstrap interval.
 *
 * @param ratio   below 1 means faster
 * @param ciLower lower bound of the interval of {@code ratio}
 * @param ciUpper upper bound of the interval of {@code ratio}
 * @param welchDf degrees of freedom of the t quantile
 * @param verdict outcome of the rule
 */
public record TimeRatio(double ratio, double ciLower, double ciUpper, double welchDf, Verdict verdict) {
}
