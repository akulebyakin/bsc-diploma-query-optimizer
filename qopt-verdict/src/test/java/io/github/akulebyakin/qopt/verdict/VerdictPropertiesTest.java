package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Scale;

/**
 * Properties of the ADR 0006 verdict that follow from its definition (Welch interval of the difference of mean log
 * times, ratio {@code R = exp(mean(ln a) - mean(ln b))}, rules in {@link VerdictCalculator}), checked on generated
 * run times. Every property has a fixed seed, so a run is repeatable and a failure reproduces.
 *
 * <p>Floating point sums depend on the order of the summands, so values that are equal in exact arithmetic are
 * compared with a relative tolerance, and a verdict is compared only when no interval bound lies within that
 * tolerance of a rule boundary (1, the neutral edges, the CV limit), where a last-bit difference may legitimately
 * change the outcome.
 */
class VerdictPropertiesTest {

    private static final String SEED = "20261124";
    private static final double REL = 1e-9;
    /** Bootstrap with the minimum number of resamples: these properties concern the Welch interval. */
    private static final VerdictConfig CONFIG = VerdictConfig.defaults().withBootstrap(
            VerdictConfig.MIN_BOOTSTRAP_RESAMPLES, VerdictConfig.DEFAULT_SEED);

    @Provide
    Arbitrary<double[]> runs() {
        // positive run times in milliseconds, from fast point lookups to slow scans; 10..30 runs
        return Arbitraries.doubles().between(0.05, 5_000).ofScale(4)
                .array(double[].class).ofMinSize(CONFIG.minRuns()).ofMaxSize(30);
    }

    /** Low-noise runs around a median, so that every verdict (not only INCONCLUSIVE) occurs. */
    @Provide
    Arbitrary<double[]> quietRuns() {
        Arbitrary<Double> median = Arbitraries.doubles().between(0.5, 500);
        Arbitrary<Long> seed = Arbitraries.longs();
        Arbitrary<Integer> size = Arbitraries.integers().between(CONFIG.minRuns(), 25);
        Arbitrary<Double> cv = Arbitraries.doubles().between(0.001, 0.08).ofScale(4);
        return Combinators.combine(median, seed, size, cv).as((m, s, n, c) -> new LogNormalRuns(s).draw(n, m, c));
    }

    @Property(seed = SEED, tries = 300)
    void intervalContainsThePointEstimateAndIsOrdered(@ForAll("runs") double[] before, @ForAll("runs") double[] after) {
        VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);

        assertThat(r.ciLower()).isPositive().isFinite();
        assertThat(r.ciUpper()).isFinite();
        assertThat(r.ciLower()).isLessThanOrEqualTo(r.ratio());
        assertThat(r.ratio()).isLessThanOrEqualTo(r.ciUpper());
        assertThat(r.speedupLower()).isLessThanOrEqualTo(r.speedup());
        assertThat(r.speedup()).isLessThanOrEqualTo(r.speedupUpper());
        assertThat(r.speedup() * r.ratio()).isCloseTo(1.0, within(REL));
        // Welch-Satterthwaite: min(n_a, n_b) - 1 <= df <= n_a + n_b - 2
        assertThat(r.welchDf()).isBetween(Math.min(before.length, after.length) - 1.0 - REL,
                before.length + after.length - 2.0 + REL);
        // the interval is symmetric around R on the log scale
        assertThat(Math.log(r.ratio()) - Math.log(r.ciLower()))
                .isCloseTo(Math.log(r.ciUpper()) - Math.log(r.ratio()), within(1e-9));
    }

    @Property(seed = SEED, tries = 300)
    void resultIsConsistentWithTheRule(@ForAll("quietRuns") double[] before, @ForAll("quietRuns") double[] after) {
        VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);

        assertThat(r.verdict()).isEqualTo(
                VerdictCalculator.decide(r.baselineCv(), r.ciLower(), r.ciUpper(), CONFIG));
        assertThat(r.harmful()).isEqualTo(r.ciLower() > CONFIG.harmfulThreshold());
        switch (r.verdict()) {
            case IMPROVES -> assertThat(r.ciUpper()).isLessThan(1.0);
            case DEGRADES -> assertThat(r.ciLower()).isGreaterThan(1.0);
            case NEUTRAL -> {
                assertThat(r.ciLower()).isGreaterThanOrEqualTo(CONFIG.neutralLower());
                assertThat(r.ciUpper()).isLessThanOrEqualTo(CONFIG.neutralUpper());
            }
            case INCONCLUSIVE -> assertThat(r.baselineCv() > CONFIG.cvLimit()
                    || (r.ciLower() <= 1 && r.ciUpper() >= 1
                    && (r.ciLower() < CONFIG.neutralLower() || r.ciUpper() > CONFIG.neutralUpper()))).isTrue();
        }
        // the generator must reach every outcome, otherwise the property would be vacuous for some rules
        Statistics.collect(r.verdict());
        Statistics.coverage(c -> {
            for (Verdict v : Verdict.values()) {
                c.check(v).count((Integer n) -> n >= 5);
            }
        });
        if (r.harmful()) {
            // harmful means lower bound > 1.05 > 1: never an improvement or neutral, whatever the CV
            assertThat(r.verdict()).isIn(Verdict.DEGRADES, Verdict.INCONCLUSIVE);
        }
    }

    @Property(seed = SEED, tries = 200)
    void orderOfTheRunsDoesNotMatter(@ForAll("runs") double[] before, @ForAll("runs") double[] after,
                                     @ForAll long shuffleSeed) {
        VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);
        VerdictResult shuffled = VerdictCalculator.evaluate(shuffle(before, shuffleSeed),
                shuffle(after, shuffleSeed + 1), CONFIG);

        assertRelativelyClose(shuffled.ratio(), r.ratio());
        assertRelativelyClose(shuffled.ciLower(), r.ciLower());
        assertRelativelyClose(shuffled.ciUpper(), r.ciUpper());
        assertRelativelyClose(shuffled.welchDf(), r.welchDf());
        assertRelativelyClose(shuffled.baselineCv(), r.baselineCv());
        assertThat(shuffled.before()).usingRecursiveComparison()
                .withComparatorForType((x, y) -> relativelyClose(x, y) ? 0 : Double.compare(x, y), Double.class)
                .isEqualTo(r.before());
        if (!nearABoundary(r)) {
            assertThat(shuffled.verdict()).isEqualTo(r.verdict());
            assertThat(shuffled.harmful()).isEqualTo(r.harmful());
        }
        // the bootstrap resamples by position, so its interval may change; its estimate (ratio of means) may not
        assertRelativelyClose(shuffled.bootstrap().estimate(), r.bootstrap().estimate());
    }

    @Property(seed = SEED, tries = 300)
    void swappingTheVariantsInvertsTheRatioAndTheInterval(@ForAll("quietRuns") double[] before,
                                                          @ForAll("quietRuns") double[] after) {
        VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);
        VerdictResult swapped = VerdictCalculator.evaluate(after, before, CONFIG);

        assertRelativelyClose(swapped.ratio(), 1 / r.ratio());
        assertRelativelyClose(swapped.ciLower(), 1 / r.ciUpper());
        assertRelativelyClose(swapped.ciUpper(), 1 / r.ciLower());
        assertRelativelyClose(swapped.welchDf(), r.welchDf());
        assertRelativelyClose(swapped.speedup(), r.ratio());

        boolean bothQuiet = r.baselineCv() <= CONFIG.cvLimit() && swapped.baselineCv() <= CONFIG.cvLimit();
        if (bothQuiet && !nearABoundary(r) && !nearABoundary(swapped)) {
            switch (r.verdict()) {
                case IMPROVES -> assertThat(swapped.verdict()).isEqualTo(Verdict.DEGRADES);
                case DEGRADES -> assertThat(swapped.verdict()).isEqualTo(Verdict.IMPROVES);
                // the neutral zone [0.95, 1.05] is not symmetric on the log scale (1 / 0.95 = 1.0526 > 1.05):
                // a neutral interval mirrored still contains 1, but may leave the zone at the upper edge
                case NEUTRAL -> assertThat(swapped.verdict()).isIn(Verdict.NEUTRAL, Verdict.INCONCLUSIVE);
                case INCONCLUSIVE -> assertThat(swapped.verdict()).isIn(Verdict.NEUTRAL, Verdict.INCONCLUSIVE);
            }
        }
    }

    @Property(seed = SEED, tries = 200)
    void multiplyingAllTimesByAPositiveConstantChangesNothing(
            @ForAll("runs") double[] before, @ForAll("runs") double[] after,
            @ForAll @DoubleRange(min = 1e-3, max = 1e3) @Scale(4) double factor) {
        VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);
        VerdictResult scaled = VerdictCalculator.evaluate(times(before, factor), times(after, factor), CONFIG);

        assertRelativelyClose(scaled.ratio(), r.ratio());
        assertRelativelyClose(scaled.ciLower(), r.ciLower());
        assertRelativelyClose(scaled.ciUpper(), r.ciUpper());
        assertRelativelyClose(scaled.welchDf(), r.welchDf());
        assertRelativelyClose(scaled.baselineCv(), r.baselineCv());
        assertRelativelyClose(scaled.before().geometricMean(), factor * r.before().geometricMean());
        assertRelativelyClose(scaled.after().median(), factor * r.after().median());
        // same lengths and seed: the bootstrap draws the same positions, and a ratio of means is scale free
        assertRelativelyClose(scaled.bootstrap().estimate(), r.bootstrap().estimate());
        if (!nearABoundary(r)) {
            assertThat(scaled.verdict()).isEqualTo(r.verdict());
            assertThat(scaled.harmful()).isEqualTo(r.harmful());
        }
    }

    @Property(seed = SEED, tries = 200)
    void slowingOnlyTheAfterRunsScalesTheRatioAndTheInterval(
            @ForAll("runs") double[] before, @ForAll("runs") double[] after,
            @ForAll @DoubleRange(min = 0.01, max = 100) double factor) {
        VerdictResult r = VerdictCalculator.evaluate(before, after, CONFIG);
        VerdictResult slower = VerdictCalculator.evaluate(before, times(after, factor), CONFIG);

        assertRelativelyClose(slower.ratio(), factor * r.ratio());
        assertRelativelyClose(slower.ciLower(), factor * r.ciLower());
        assertRelativelyClose(slower.ciUpper(), factor * r.ciUpper());
        // the baseline is untouched, so is its CV
        assertThat(slower.baselineCv()).isEqualTo(r.baselineCv());
    }

    @Property(seed = SEED, tries = 200)
    void identicalSamplesGiveRatioOneAndNeverASignificantChange(@ForAll("runs") double[] runs) {
        VerdictResult r = VerdictCalculator.evaluate(runs, runs.clone(), CONFIG);

        assertThat(r.ratio()).isEqualTo(1.0);
        assertRelativelyClose(r.ciLower() * r.ciUpper(), 1.0);
        assertThat(r.verdict()).isIn(Verdict.NEUTRAL, Verdict.INCONCLUSIVE);
        assertThat(r.harmful()).isFalse();
    }

    @Property(seed = SEED, tries = 100)
    void fewerThanMinRunsIsAlwaysRejected(@ForAll @IntRange(min = 2, max = 30) int minRuns,
                                          @ForAll @IntRange(min = 0, max = 29) int shortBy,
                                          @ForAll boolean shortBefore) {
        Assume.that(shortBy < minRuns);
        VerdictConfig config = CONFIG.withMinRuns(minRuns);
        double[] enough = new LogNormalRuns(minRuns).draw(minRuns, 10, 0.05);
        double[] tooFew = new LogNormalRuns(shortBy).draw(minRuns - 1 - shortBy, 10, 0.05);

        assertThatThrownBy(() -> VerdictCalculator.evaluate(shortBefore ? tooFew : enough,
                shortBefore ? enough : tooFew, config))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining((shortBefore ? "before" : "after") + " has " + tooFew.length + " runs")
                .hasMessageContaining("at least " + minRuns);
        // exactly minRuns is accepted
        assertThat(VerdictCalculator.evaluate(enough, enough, config).before().n()).isEqualTo(minRuns);
    }

    @Property(seed = SEED, tries = 100)
    void anyInvalidRunTimeIsRejected(@ForAll("runs") double[] runs, @ForAll @IntRange(min = 0, max = 29) int at,
                                     @ForAll("invalidTimes") double bad) {
        double[] broken = runs.clone();
        broken[at % broken.length] = bad;
        assertThatThrownBy(() -> VerdictCalculator.evaluate(runs, broken, CONFIG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("after[" + (at % broken.length) + "]");
    }

    @Provide
    Arbitrary<Double> invalidTimes() {
        return Arbitraries.oneOf(Arbitraries.of(0.0, -0.0, Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY, -Double.MIN_VALUE), Arbitraries.doubles().between(-1e6, -1e-3).ofScale(3));
    }

    @Property(seed = SEED, tries = 500)
    void narrowingANeutralIntervalKeepsItNeutral(@ForAll @DoubleRange(min = 0.95, max = 1.0) double lower,
                                                 @ForAll @DoubleRange(min = 1.0, max = 1.05) double upper,
                                                 @ForAll @DoubleRange(min = 0, max = 1) double shrink,
                                                 @ForAll @DoubleRange(min = 0, max = 0.10) double cv) {
        // [lower, upper] lies in the zone and contains 1; any sub-interval that still contains 1 is neutral too
        assertThat(VerdictCalculator.decide(cv, lower, upper, CONFIG)).isEqualTo(Verdict.NEUTRAL);
        double l = lower + shrink * (1 - lower);
        double u = upper - shrink * (upper - 1);
        assertThat(VerdictCalculator.decide(cv, l, u, CONFIG)).isEqualTo(Verdict.NEUTRAL);
        // the CV gate overrides a neutral interval
        assertThat(VerdictCalculator.decide(Math.nextUp(CONFIG.cvLimit()) + cv, l, u, CONFIG))
                .isEqualTo(Verdict.INCONCLUSIVE);
    }

    private static boolean nearABoundary(VerdictResult r) {
        double[] edges = {1.0, CONFIG.neutralLower(), CONFIG.neutralUpper(), CONFIG.harmfulThreshold(),
                0.80, 1.25};
        for (double edge : edges) {
            if (relativelyClose(r.ciLower(), edge) || relativelyClose(r.ciUpper(), edge)) {
                return true;
            }
        }
        return relativelyClose(r.baselineCv(), CONFIG.cvLimit());
    }

    private static boolean relativelyClose(double x, double y) {
        return Math.abs(x - y) <= REL * Math.max(Math.abs(x), Math.abs(y)) + 1e-300;
    }

    private static void assertRelativelyClose(double actual, double expected) {
        assertThat(actual).isCloseTo(expected, within(REL * Math.max(1.0, Math.abs(expected))));
    }

    private static double[] shuffle(double[] x, long seed) {
        List<Double> list = new ArrayList<>();
        for (double v : x) {
            list.add(v);
        }
        Collections.shuffle(list, new Random(seed));
        return list.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static double[] times(double[] x, double factor) {
        double[] out = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            out[i] = x[i] * factor;
        }
        return out;
    }
}
