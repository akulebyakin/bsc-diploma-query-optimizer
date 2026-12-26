package io.github.akulebyakin.qopt.compare;

import io.github.akulebyakin.qopt.verdict.TimeRatio;
import io.github.akulebyakin.qopt.verdict.Verdict;
import io.github.akulebyakin.qopt.verdict.VerdictCalculator;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;

/**
 * Time of the new version against two processes of the old one. Two processes of the same code differ a little (other
 * compilation, other memory layout), so the new version is compared with each of them: the range covers both intervals,
 * and the rule of ADR 0074 decides on that range. The two old processes against each other are the self-check.
 *
 * @param ratio     time of the new version divided by the time of the old one, below 1 means faster
 * @param verdict   by the range
 * @param selfCheck the second old process against the first
 */
public record TimeComparison(double ratio, double ciLower, double ciUpper, Verdict verdict, TimeRatio selfCheck) {

    static TimeComparison of(double[] before, double[] control, double[] after) {
        VerdictConfig config = VerdictConfig.defaults();
        TimeRatio first = VerdictCalculator.ratio(before, after, config);
        TimeRatio second = VerdictCalculator.ratio(control, after, config);
        double lower = Math.min(first.ciLower(), second.ciLower());
        double upper = Math.max(first.ciUpper(), second.ciUpper());
        return new TimeComparison(Math.sqrt(first.ratio() * second.ratio()), lower, upper,
                VerdictCalculator.decide(lower, upper, config), VerdictCalculator.ratio(before, control, config));
    }

    /** The old version is measurably slower or faster than itself. */
    public boolean tooNoisy() {
        return selfCheck.verdict() == Verdict.DEGRADES || selfCheck.verdict() == Verdict.IMPROVES;
    }

    Outcome outcome(ResultDifference result) {
        if (!result.same()) {
            return Outcome.DIFFERENT_RESULT;
        }
        if (tooNoisy()) {
            return Outcome.TOO_NOISY;
        }
        return switch (verdict) {
            case DEGRADES -> Outcome.SLOWER;
            case IMPROVES -> Outcome.FASTER;
            case NEUTRAL -> Outcome.NO_DIFFERENCE;
            case INCONCLUSIVE -> Outcome.INCONCLUSIVE;
        };
    }
}
