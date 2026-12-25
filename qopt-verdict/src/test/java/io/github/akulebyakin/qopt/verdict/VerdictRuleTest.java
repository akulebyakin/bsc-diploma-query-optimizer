package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Boundaries of each verdict rule (ADR 0006, ADR 0074), on the rule function directly. */
class VerdictRuleTest {

    private static final VerdictConfig C = VerdictConfig.defaults();

    private static Verdict decide(double lower, double upper) {
        return VerdictCalculator.decide(lower, upper, C);
    }

    @Test
    void improvesOnlyBelowTheNeutralZone() {
        assertThat(decide(0.80, Math.nextDown(0.95))).isEqualTo(Verdict.IMPROVES);
        assertThat(decide(0.80, 0.95)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.80, 0.99)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void degradesOnlyAboveTheNeutralZone() {
        assertThat(decide(Math.nextUp(1.05), 1.20)).isEqualTo(Verdict.DEGRADES);
        assertThat(decide(1.05, 1.20)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(1.01, 1.20)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void neutralZoneIsInclusive() {
        assertThat(decide(0.95, 1.05)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(Math.nextDown(0.95), 1.01)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.99, Math.nextUp(1.05))).isEqualTo(Verdict.INCONCLUSIVE);
        // distinguishable from 1, but too small to matter
        assertThat(decide(0.97, 0.99)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(1.01, 1.04)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(0.90, 1.10)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    /** DEF-31 (#370): six checks of an index without a real effect; one was DEGRADES and one had to be NEUTRAL. */
    @Test
    void intervalsOfTheSystemTestOf20261225() {
        assertThat(decide(1.018, 1.133)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.950, 1.041)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(0.904, 1.086)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.947, 1.045)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void variationOfTheBaselineIsNoRule() {
        // CV about 12%, forty runs: the interval is narrow enough for a verdict
        double[] runs = new double[40];
        for (int i = 0; i < runs.length; i++) {
            runs[i] = 50 * (1 + 0.12 * (i % 2 == 0 ? 1 : -1));
        }
        VerdictResult r = VerdictCalculator.evaluate(runs, runs.clone(), new VerdictConfig(10, 0.95, 0.10, 0.94, 1.06,
                1.06, 10_000, 1));
        assertThat(r.baselineCv()).isGreaterThan(0.10);
        assertThat(r.verdict()).isEqualTo(Verdict.NEUTRAL);
    }

    @Test
    void harmfulThresholdIsStrict() {
        assertThat(VerdictCalculator.isHarmful(1.05, C)).isFalse();
        assertThat(VerdictCalculator.isHarmful(Math.nextUp(1.05), C)).isTrue();
        assertThat(VerdictCalculator.isHarmful(1.02, C)).isFalse();
    }

    @Test
    void constantRunsGiveZeroWidthInterval() {
        double[] before = filled(10, 8.0);
        VerdictResult same = VerdictCalculator.evaluate(before, filled(10, 8.0));
        // the mean of ten equal logarithms can differ from the logarithm in the last bit, so the width is ~1e-16
        assertThat(same.ratio()).isEqualTo(1.0);
        assertThat(same.ciLower()).isCloseTo(1.0, within(1e-12));
        assertThat(same.ciUpper()).isCloseTo(1.0, within(1e-12));
        assertThat(same.baselineCv()).isEqualTo(0.0);
        assertThat(same.verdict()).isEqualTo(Verdict.NEUTRAL);
        assertThat(same.bootstrap().lower()).isCloseTo(1.0, within(1e-12));
        assertThat(same.bootstrap().upper()).isCloseTo(1.0, within(1e-12));

        VerdictResult half = VerdictCalculator.evaluate(before, filled(10, 4.0));
        assertThat(half.ratio()).isCloseTo(0.5, within(1e-12));
        assertThat(half.speedup()).isCloseTo(2.0, within(1e-12));
        assertThat(half.verdict()).isEqualTo(Verdict.IMPROVES);
    }

    @Test
    void noisyBaselineWithLargeDegradationDegradesAndIsHarmful() {
        // before CV about 16%, after three times slower
        double[] before = {10, 13, 8, 12, 9, 14, 10, 11, 8.5, 12.5};
        double[] after = new double[before.length];
        for (int i = 0; i < before.length; i++) {
            after[i] = 3 * before[i];
        }
        VerdictResult r = VerdictCalculator.evaluate(before, after);
        assertThat(r.baselineCv()).isGreaterThan(0.10);
        assertThat(r.ciLower()).isGreaterThan(1.05);
        assertThat(r.verdict()).isEqualTo(Verdict.DEGRADES);
        assertThat(r.harmful()).isTrue();
    }

    private static double[] filled(int n, double value) {
        double[] x = new double[n];
        java.util.Arrays.fill(x, value);
        return x;
    }

    @Test
    void exactlyIdenticalLogsUseTheZeroWidthBranch() {
        // ln(1) = 0 exactly, so both log variances are exactly 0 and the standard error is 0:
        // the interval is the point estimate and df is n_b + n_a - 2 (here 10 + 12 - 2 = 20)
        VerdictResult r = VerdictCalculator.evaluate(filled(10, 1.0), filled(12, 1.0));
        assertThat(r.welchDf()).isEqualTo(20.0);
        assertThat(r.ratio()).isEqualTo(1.0);
        assertThat(r.ciLower()).isEqualTo(1.0);
        assertThat(r.ciUpper()).isEqualTo(1.0);
        assertThat(r.baselineCv()).isEqualTo(0.0);
        assertThat(r.verdict()).isEqualTo(Verdict.NEUTRAL);
        assertThat(r.harmful()).isFalse();
        assertThat(r.speedupLower()).isEqualTo(1.0);
        assertThat(r.speedupUpper()).isEqualTo(1.0);
    }

    @Test
    void speedupIntervalIsTheReciprocalOfTheRatioInterval() {
        // before 10 ms, after 5 ms; one run each a little off so that the interval has a width
        double[] before = filled(10, 10.0);
        before[0] = 10.4;
        double[] after = filled(10, 5.0);
        after[0] = 5.3;
        VerdictResult r = VerdictCalculator.evaluate(before, after);
        assertThat(r.ciLower()).isLessThan(r.ciUpper());
        assertThat(r.speedupLower()).isEqualTo(1.0 / r.ciUpper());
        assertThat(r.speedupUpper()).isEqualTo(1.0 / r.ciLower());
        assertThat(r.speedupLower()).isLessThan(r.speedup()).isLessThan(2.1);
        assertThat(r.speedupUpper()).isGreaterThan(r.speedup()).isGreaterThan(1.9);
    }

    @Test
    void everyDegradationIsHarmful() {
        assertThat(decide(1.06, 1.10)).isEqualTo(Verdict.DEGRADES);
        assertThat(VerdictCalculator.isHarmful(1.06, C)).isTrue();
        assertThat(decide(1.01, 1.10)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(VerdictCalculator.isHarmful(1.01, C)).isFalse();
    }

    @Test
    void ruleUsesTheConfiguredZone() {
        VerdictConfig wide = new VerdictConfig(10, 0.95, 0.20, 0.90, 1.10, 1.10, 10_000, 1);
        assertThat(VerdictCalculator.decide(0.91, 1.09, wide)).isEqualTo(Verdict.NEUTRAL);
        assertThat(VerdictCalculator.decide(0.91, 1.09, C)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(VerdictCalculator.isHarmful(1.08, wide)).isFalse();
        assertThat(VerdictCalculator.isHarmful(1.08, C)).isTrue();
    }
}
