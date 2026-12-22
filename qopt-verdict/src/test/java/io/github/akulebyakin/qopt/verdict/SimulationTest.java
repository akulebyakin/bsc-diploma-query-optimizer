package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Monte Carlo checks with synthetic log-normal runs of known effect (NFR3). All generators are seeded, so every
 * share below is the same on each run; the printed lines are the values reported in the README.
 */
class SimulationTest {

    private static final int REPS = 2_000;
    // standard error of a 95% coverage estimate at 10,000 repetitions is 0.0022, so [0.94, 0.96] is about +-4.6 SE
    // and an interval with a z quantile (expected coverage about 0.934 at df 18) fails
    private static final int COVERAGE_REPS = 10_000;
    private static final int N = 10;
    private static final double MEDIAN_BEFORE = 50.0;
    // the bootstrap interval is not under test here; the minimum resamples keep the test fast
    private static final VerdictConfig CONFIG = VerdictConfig.defaults()
            .withBootstrap(VerdictConfig.MIN_BOOTSTRAP_RESAMPLES, VerdictConfig.DEFAULT_SEED);

    @Test
    void welchIntervalCoverageEqualVariances() {
        double coverage = coverage(101, 0.7, 0.05, 0.05);
        System.out.printf("coverage, true ratio 0.7, CV 5%% / 5%%, n=10, %d reps: %.4f%n", COVERAGE_REPS, coverage);
        assertThat(coverage).isBetween(0.94, 0.96);
    }

    @Test
    void welchIntervalCoverageUnequalVariances() {
        double coverage = coverage(202, 1.0, 0.03, 0.12);
        System.out.printf("coverage, true ratio 1.0, CV 3%% / 12%%, n=10, %d reps: %.4f%n", COVERAGE_REPS, coverage);
        assertThat(coverage).isBetween(0.94, 0.96);
    }

    /**
     * Coverage of the BCa sensitivity interval for the ratio of arithmetic means. Both variants have the same CV, so
     * the true ratio of means equals the true ratio of medians. Reported, with a loose bound: BCa is known to
     * undercover at n = 10 (ADR 0006), which is why it does not decide the verdict.
     */
    @Test
    void bootstrapIntervalCoverage() {
        int reps = 1_000;
        VerdictConfig config = VerdictConfig.defaults().withBootstrap(2_000, VerdictConfig.DEFAULT_SEED);
        LogNormalRuns runs = new LogNormalRuns(808);
        int covered = 0;
        for (int rep = 0; rep < reps; rep++) {
            double[] before = runs.draw(N, MEDIAN_BEFORE, 0.05);
            double[] after = runs.draw(N, MEDIAN_BEFORE * 0.7, 0.05);
            BootstrapInterval bi = VerdictCalculator.evaluate(before, after, config).bootstrap();
            if (bi.lower() <= 0.7 && 0.7 <= bi.upper()) {
                covered++;
            }
        }
        double coverage = (double) covered / reps;
        System.out.printf("bootstrap BCa coverage, true ratio 0.7, CV 5%% / 5%%, n=10, %d reps, 2000 resamples: %.4f%n",
                reps, coverage);
        assertThat(coverage).isBetween(0.85, 0.97);
    }

    @Test
    void knownImprovement() {
        Map<Verdict, Integer> counts = verdicts(303, 0.5, 0.03, 0.03);
        print("ratio 0.5, CV 3%", counts);
        assertThat(share(counts, Verdict.IMPROVES)).isGreaterThanOrEqualTo(0.99);
    }

    @Test
    void knownDegradation() {
        Map<Verdict, Integer> counts = verdicts(404, 1.5, 0.03, 0.03);
        print("ratio 1.5, CV 3%", counts);
        assertThat(share(counts, Verdict.DEGRADES)).isGreaterThanOrEqualTo(0.99);
    }

    @Test
    void nullEffectWithLowCvIsMostlyNeutral() {
        Map<Verdict, Integer> counts = verdicts(505, 1.0, 0.02, 0.02);
        print("ratio 1.0, CV 2%", counts);
        assertThat(share(counts, Verdict.NEUTRAL)).isGreaterThanOrEqualTo(0.90);
        // a false improves / degrades happens at about the 5% error rate of the interval
        assertThat(share(counts, Verdict.IMPROVES) + share(counts, Verdict.DEGRADES)).isLessThanOrEqualTo(0.08);
    }

    /**
     * True baseline CV 15%, true ratio 0.5. The gate acts on the observed CV of ten runs, which itself varies: in some
     * repetitions it falls below 10% and the interval rules apply. Whenever the observed CV exceeds the limit the
     * verdict is INCONCLUSIVE, even though the interval excludes 1.
     */
    @Test
    void noisyBaselineIsDecidedOnlyForAClearEffect() {
        LogNormalRuns runs = new LogNormalRuns(606);
        int gated = 0;
        int gatedWithIntervalBelowOne = 0;
        Map<Verdict, Integer> counts = new EnumMap<>(Verdict.class);
        for (int rep = 0; rep < REPS; rep++) {
            double[] before = runs.draw(N, MEDIAN_BEFORE, 0.15);
            double[] after = runs.draw(N, MEDIAN_BEFORE * 0.5, 0.03);
            VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);
            counts.merge(r.verdict(), 1, Integer::sum);
            if (r.baselineCv() > CONFIG.cvLimit()) {
                gated++;
                assertThat(r.verdict()).isEqualTo(r.ciUpper() < 0.80 ? Verdict.IMPROVES : Verdict.INCONCLUSIVE);
                if (r.ciUpper() < 1) {
                    gatedWithIntervalBelowOne++;
                }
            } else {
                assertThat(r.verdict()).isEqualTo(Verdict.IMPROVES);
            }
        }
        System.out.printf("verdicts, ratio 0.5, baseline CV 15%%, n=10, %d reps: %s; observed CV > 10%% in %d,"
                + " of which interval below 1 in %d%n", REPS, counts, gated, gatedWithIntervalBelowOne);
        assertThat((double) gated / REPS).isGreaterThanOrEqualTo(0.85);
        assertThat(gatedWithIntervalBelowOne).isEqualTo(gated);
        assertThat(counts.get(Verdict.IMPROVES)).isGreaterThanOrEqualTo((int) (0.99 * REPS));
    }

    /** ADR 0070: without an effect a noisy baseline must not produce a clear one, up to a CV of 30 %. */
    @Test
    void noisyNullEffectIsAlmostNeverDecided() {
        LogNormalRuns runs = new LogNormalRuns(707);
        int decidedOnNoise = 0;
        for (int rep = 0; rep < REPS; rep++) {
            VerdictResult r = VerdictCalculator.evaluate(runs.draw(N, MEDIAN_BEFORE, 0.30),
                    runs.draw(N, MEDIAN_BEFORE, 0.30), CONFIG);
            if (r.baselineCv() > CONFIG.cvLimit() && r.verdict() != Verdict.INCONCLUSIVE) {
                decidedOnNoise++;
            }
        }
        System.out.printf("ratio 1.0, CV 30%%/30%%, n=10, %d reps: decided on a noisy baseline %d%n", REPS,
                decidedOnNoise);
        assertThat((double) decidedOnNoise / REPS).isLessThanOrEqualTo(0.01);
    }

    /**
     * ADR 0006 derives that with n = 10 NEUTRAL needs a baseline CV of at most about 5.2%, assuming a point estimate of
     * exactly 1 and a sample standard deviation of exactly the CV. Reproduced deterministically: identical before and
     * after samples whose log values have sample standard deviation {@code sigmaForCv(cv)}.
     */
    @Test
    void neutralBoundOfAdr0006AtTenRuns() {
        assertThat(VerdictCalculator.evaluate(exactSample(0.051), exactSample(0.051), CONFIG).verdict())
                .isEqualTo(Verdict.NEUTRAL);
        assertThat(VerdictCalculator.evaluate(exactSample(0.053), exactSample(0.053), CONFIG).verdict())
                .isEqualTo(Verdict.INCONCLUSIVE);
    }

    /**
     * The same question with sampling noise: true ratio 1, both variants with the same CV. The ADR bound is necessary,
     * not sufficient; the observed point estimate and standard deviation vary, so the share of NEUTRAL falls below one
     * half already near CV 4% and is small above the ADR bound.
     */
    @Test
    void neutralShareByCvAtTenRuns() {
        double[] cvs = {0.02, 0.03, 0.04, 0.045, 0.05, 0.055, 0.06, 0.07};
        double[] neutral = new double[cvs.length];
        for (int i = 0; i < cvs.length; i++) {
            neutral[i] = share(verdicts(700 + i, 1.0, cvs[i], cvs[i]), Verdict.NEUTRAL);
            System.out.printf("neutral share, ratio 1.0, CV %.1f%% / %.1f%%, n=10, %d reps: %.4f%n",
                    100 * cvs[i], 100 * cvs[i], REPS, neutral[i]);
        }
        assertThat(neutral[0]).as("CV 2%").isGreaterThanOrEqualTo(0.90);
        assertThat(neutral[1]).as("CV 3%").isGreaterThan(0.5);
        assertThat(neutral[4]).as("CV 5%").isLessThan(0.5);
        assertThat(neutral[5]).as("CV 5.5%").isLessThanOrEqualTo(0.15);
        assertThat(neutral[7]).as("CV 7%").isLessThanOrEqualTo(0.02);
        for (int i = 1; i < neutral.length; i++) {
            assertThat(neutral[i]).isLessThanOrEqualTo(neutral[i - 1]);
        }
    }

    /** Ten runs with geometric mean 50 whose logarithms have sample standard deviation {@code sigmaForCv(cv)}. */
    private static double[] exactSample(double cv) {
        double[] z = {-1.5, -1.0, -0.6, -0.3, -0.1, 0.1, 0.3, 0.6, 1.0, 1.5};
        double sd = Math.sqrt(Stats.sampleVariance(z));
        double sigma = LogNormalRuns.sigmaForCv(cv);
        double[] x = new double[z.length];
        for (int i = 0; i < z.length; i++) {
            x[i] = Math.exp(Math.log(MEDIAN_BEFORE) + sigma * z[i] / sd);
        }
        return x;
    }

    private static double coverage(long seed, double trueRatio, double cvBefore, double cvAfter) {
        LogNormalRuns runs = new LogNormalRuns(seed);
        int covered = 0;
        for (int rep = 0; rep < COVERAGE_REPS; rep++) {
            double[] before = runs.draw(N, MEDIAN_BEFORE, cvBefore);
            double[] after = runs.draw(N, MEDIAN_BEFORE * trueRatio, cvAfter);
            VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);
            if (r.ciLower() <= trueRatio && trueRatio <= r.ciUpper()) {
                covered++;
            }
        }
        return (double) covered / COVERAGE_REPS;
    }

    private static Map<Verdict, Integer> verdicts(long seed, double trueRatio, double cvBefore, double cvAfter) {
        LogNormalRuns runs = new LogNormalRuns(seed);
        Map<Verdict, Integer> counts = new EnumMap<>(Verdict.class);
        for (Verdict v : Verdict.values()) {
            counts.put(v, 0);
        }
        for (int rep = 0; rep < REPS; rep++) {
            double[] before = runs.draw(N, MEDIAN_BEFORE, cvBefore);
            double[] after = runs.draw(N, MEDIAN_BEFORE * trueRatio, cvAfter);
            counts.merge(VerdictCalculator.evaluate(before, after, CONFIG).verdict(), 1, Integer::sum);
        }
        return counts;
    }

    private static double share(Map<Verdict, Integer> counts, Verdict v) {
        return (double) counts.get(v) / REPS;
    }

    private static void print(String label, Map<Verdict, Integer> counts) {
        System.out.printf("verdicts, %s, n=10, %d reps: %s%n", label, REPS, counts);
    }
}
