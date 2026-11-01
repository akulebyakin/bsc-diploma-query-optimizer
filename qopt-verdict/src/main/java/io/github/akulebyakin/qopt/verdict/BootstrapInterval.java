package io.github.akulebyakin.qopt.verdict;

/**
 * BCa bootstrap interval of the ratio of arithmetic means, after / before. Sensitivity check only: it never
 * changes the verdict (ADR 0006, option C).
 *
 * @param estimate  {@code mean(after) / mean(before)} on the original data
 * @param lower     lower bound; NaN if the BCa adjusted level is undefined ({@code 1 - a z <= 0})
 * @param upper     upper bound; NaN under the same condition
 * @param biasCorrection BCa bias correction {@code z0}
 * @param acceleration   BCa acceleration {@code a}
 * @param resamples number of resamples
 * @param seed      seed of the random generator
 */
public record BootstrapInterval(
        double estimate,
        double lower,
        double upper,
        double biasCorrection,
        double acceleration,
        int resamples,
        long seed) {
}
