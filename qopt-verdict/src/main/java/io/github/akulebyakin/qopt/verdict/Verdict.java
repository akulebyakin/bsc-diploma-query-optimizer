package io.github.akulebyakin.qopt.verdict;

/** Outcome of the ADR 0006 rule; see {@link VerdictCalculator} for the order in which the rules apply. */
public enum Verdict {
    /** The confidence interval of after / before lies entirely below 1. */
    IMPROVES,
    /** The confidence interval lies entirely within the neutral zone. */
    NEUTRAL,
    /** The confidence interval lies entirely above 1. */
    DEGRADES,
    /** Baseline too noisy, or the interval is neither below 1, above 1 nor inside the neutral zone. */
    INCONCLUSIVE
}
