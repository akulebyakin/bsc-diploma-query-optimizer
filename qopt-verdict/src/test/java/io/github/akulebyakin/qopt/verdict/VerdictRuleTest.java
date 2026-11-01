package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Boundaries of each ADR 0006 rule and their order, on the rule function directly. */
class VerdictRuleTest {

    private static final VerdictConfig C = VerdictConfig.defaults();
    private static final double LOW_CV = 0.02;

    private static Verdict decide(double cv, double lower, double upper) {
        return VerdictCalculator.decide(cv, lower, upper, C);
    }

    @Test
    void rule1CvGateComesFirst() {
        assertThat(decide(0.10, 0.40, 0.50)).isEqualTo(Verdict.IMPROVES);
        assertThat(decide(Math.nextUp(0.10), 0.40, 0.50)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.15, 1.50, 1.60)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.15, 0.99, 1.01)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void rule2UpperBoundStrictlyBelowOne() {
        assertThat(decide(LOW_CV, 0.80, Math.nextDown(1.0))).isEqualTo(Verdict.IMPROVES);
        // upper bound exactly 1 is not an improvement; [0.97, 1] lies in the neutral zone
        assertThat(decide(LOW_CV, 0.97, 1.0)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(LOW_CV, 0.80, 1.0)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void rule2PrecedesNeutral() {
        // statistically distinguishable from 1 although practically small: improves, not neutral
        assertThat(decide(LOW_CV, 0.97, 0.99)).isEqualTo(Verdict.IMPROVES);
    }

    @Test
    void rule3LowerBoundStrictlyAboveOne() {
        assertThat(decide(LOW_CV, Math.nextUp(1.0), 1.20)).isEqualTo(Verdict.DEGRADES);
        assertThat(decide(LOW_CV, 1.0, 1.03)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(LOW_CV, 1.0, 1.20)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(LOW_CV, 1.01, 1.04)).isEqualTo(Verdict.DEGRADES);
    }

    @Test
    void rule4NeutralZoneIsInclusive() {
        assertThat(decide(LOW_CV, 0.95, 1.05)).isEqualTo(Verdict.NEUTRAL);
        assertThat(decide(LOW_CV, Math.nextDown(0.95), 1.01)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(LOW_CV, 0.99, Math.nextUp(1.05))).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void rule5Otherwise() {
        assertThat(decide(LOW_CV, 0.90, 1.10)).isEqualTo(Verdict.INCONCLUSIVE);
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
    void noisyBaselineWithLargeDegradationIsInconclusiveButHarmful() {
        // before CV about 16%, after three times slower
        double[] before = {10, 13, 8, 12, 9, 14, 10, 11, 8.5, 12.5};
        double[] after = new double[before.length];
        for (int i = 0; i < before.length; i++) {
            after[i] = 3 * before[i];
        }
        VerdictResult r = VerdictCalculator.evaluate(before, after);
        assertThat(r.baselineCv()).isGreaterThan(0.10);
        assertThat(r.ciLower()).isGreaterThan(1.05);
        assertThat(r.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(r.harmful()).isTrue();
    }

    private static double[] filled(int n, double value) {
        double[] x = new double[n];
        java.util.Arrays.fill(x, value);
        return x;
    }
}
