package io.github.akulebyakin.qopt.verdict;

/** Outcome of the verdict rule (ADR 0006, ADR 0074); see {@link VerdictCalculator}. */
public enum Verdict {
    /** The confidence interval of after / before lies entirely below the neutral zone. */
    IMPROVES,
    /** The confidence interval lies entirely within the neutral zone. */
    NEUTRAL,
    /** The confidence interval lies entirely above the neutral zone. */
    DEGRADES,
    /** The confidence interval crosses an edge of the neutral zone: it is too wide for a verdict. */
    INCONCLUSIVE
}
