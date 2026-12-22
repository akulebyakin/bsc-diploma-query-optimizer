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
        assertThat(decide(Math.nextUp(0.10), 0.85, 0.95)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.15, 1.05, 1.16)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.15, 0.99, 1.01)).isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void clearEffectIsDecidedOnANoisyBaseline() {
        // ADR 0070: the whole interval beyond 0.80 or 1.25, bounds exclusive
        assertThat(decide(0.15, 0.40, Math.nextDown(0.80))).isEqualTo(Verdict.IMPROVES);
        assertThat(decide(0.15, 0.40, 0.80)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(decide(0.15, Math.nextUp(1.25), 1.60)).isEqualTo(Verdict.DEGRADES);
        assertThat(decide(0.15, 1.25, 1.60)).isEqualTo(Verdict.INCONCLUSIVE);
        // the clear zone applies to noisy baselines only
        assertThat(decide(LOW_CV, 0.90, 0.95)).isEqualTo(Verdict.IMPROVES);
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
    void harmfulIsIndependentOfTheVerdictOrder() {
        // CI entirely above 1.05 with a quiet baseline: degrades and harmful
        assertThat(decide(LOW_CV, 1.06, 1.10)).isEqualTo(Verdict.DEGRADES);
        assertThat(VerdictCalculator.isHarmful(1.06, C)).isTrue();
        // CI above 1 but not above 1.05: degrades, not harmful (KPI3 uses its own threshold)
        assertThat(decide(LOW_CV, 1.01, 1.10)).isEqualTo(Verdict.DEGRADES);
        assertThat(VerdictCalculator.isHarmful(1.01, C)).isFalse();
    }

    @Test
    void ruleUsesTheConfiguredZoneAndCvLimit() {
        VerdictConfig wide = new VerdictConfig(10, 0.95, 0.20, 0.90, 1.10, 1.10, 10_000, 1);
        assertThat(VerdictCalculator.decide(0.15, 0.91, 1.09, wide)).isEqualTo(Verdict.NEUTRAL);
        assertThat(VerdictCalculator.decide(0.15, 0.91, 1.09, C)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(VerdictCalculator.decide(Math.nextUp(0.20), 0.7, 0.85, wide)).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(VerdictCalculator.isHarmful(1.08, wide)).isFalse();
        assertThat(VerdictCalculator.isHarmful(1.08, C)).isTrue();
    }
}
