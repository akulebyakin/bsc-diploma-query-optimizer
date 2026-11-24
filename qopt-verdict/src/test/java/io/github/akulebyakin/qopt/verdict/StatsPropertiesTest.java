package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Arrays;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.DoubleRange;

/** Properties of the descriptive statistics and of the BCa sensitivity interval. Fixed seeds. */
class StatsPropertiesTest {

    private static final String SEED = "20261124";

    @Provide
    Arbitrary<double[]> samples() {
        return Arbitraries.doubles().between(0.01, 10_000).ofScale(3).array(double[].class).ofMinSize(2).ofMaxSize(40);
    }

    @Property(seed = SEED, tries = 500)
    void percentileIsMonotoneAndBoundedByTheExtremes(@ForAll("samples") double[] x,
                                                     @ForAll @DoubleRange(min = 0, max = 1) double p,
                                                     @ForAll @DoubleRange(min = 0, max = 1) double q) {
        double min = Arrays.stream(x).min().orElseThrow();
        double max = Arrays.stream(x).max().orElseThrow();
        double lo = Math.min(p, q);
        double hi = Math.max(p, q);

        assertThat(Stats.percentile(x, lo)).isBetween(min, max).isLessThanOrEqualTo(Stats.percentile(x, hi));
        assertThat(Stats.percentile(x, 0)).isEqualTo(min);
        assertThat(Stats.percentile(x, 1)).isEqualTo(max);
    }

    @Property(seed = SEED, tries = 500)
    void summaryIsOrderedLikeTheMeansOfPositiveData(@ForAll("samples") double[] x) {
        VariantSummary s = Stats.summarize(x);
        double min = Arrays.stream(x).min().orElseThrow();
        double max = Arrays.stream(x).max().orElseThrow();

        assertThat(s.n()).isEqualTo(x.length);
        // AM-GM: geometric mean <= arithmetic mean, both within [min, max]
        assertThat(s.geometricMean()).isLessThanOrEqualTo(s.arithmeticMean() * (1 + 1e-12));
        assertThat(s.geometricMean()).isBetween(min * (1 - 1e-12), max * (1 + 1e-12));
        assertThat(s.arithmeticMean()).isBetween(min * (1 - 1e-12), max * (1 + 1e-12));
        assertThat(s.median()).isLessThanOrEqualTo(s.p95());
        assertThat(Stats.sampleVariance(x)).isGreaterThanOrEqualTo(0);
        assertThat(Stats.coefficientOfVariation(x)).isGreaterThanOrEqualTo(0);
    }

    @Property(seed = SEED, tries = 300)
    void varianceIsShiftInvariantAndScalesWithTheSquare(@ForAll("samples") double[] x,
                                                         @ForAll @DoubleRange(min = 0.1, max = 10) double c) {
        double[] shifted = Arrays.stream(x).map(v -> v + 100).toArray();
        double[] scaled = Arrays.stream(x).map(v -> v * c).toArray();
        double v = Stats.sampleVariance(x);
        double tolerance = 1e-6 * Math.max(1, v);

        assertThat(Stats.sampleVariance(shifted)).isCloseTo(v, within(tolerance));
        assertThat(Stats.sampleVariance(scaled)).isCloseTo(c * c * v, within(1e-6 * Math.max(1, c * c * v)));
        // the coefficient of variation has no unit
        assertThat(Stats.coefficientOfVariation(scaled)).isCloseTo(Stats.coefficientOfVariation(x), within(1e-9));
    }

    @Property(seed = SEED, tries = 100)
    void bootstrapIntervalIsOrderedAndItsEstimateIsTheRatioOfMeans(@ForAll("samples") double[] before,
                                                                  @ForAll("samples") double[] after,
                                                                  @ForAll long seed) {
        BootstrapInterval b = BcaBootstrap.ratioOfMeans(before, after, 0.95, VerdictConfig.MIN_BOOTSTRAP_RESAMPLES,
                seed);

        assertThat(b.estimate()).isCloseTo(Stats.mean(after) / Stats.mean(before), within(1e-12 * b.estimate()));
        assertThat(b.biasCorrection()).isFinite();
        assertThat(b.acceleration()).isFinite();
        assertThat(b.resamples()).isEqualTo(VerdictConfig.MIN_BOOTSTRAP_RESAMPLES);
        assertThat(b.seed()).isEqualTo(seed);
        if (!Double.isNaN(b.lower()) && !Double.isNaN(b.upper())) {
            assertThat(b.lower()).isLessThanOrEqualTo(b.upper());
            // the bounds are replicates (or between two), so they lie within the range of possible ratios
            double minRatio = Arrays.stream(after).min().orElseThrow() / Arrays.stream(before).max().orElseThrow();
            double maxRatio = Arrays.stream(after).max().orElseThrow() / Arrays.stream(before).min().orElseThrow();
            assertThat(b.lower()).isGreaterThanOrEqualTo(minRatio * (1 - 1e-12));
            assertThat(b.upper()).isLessThanOrEqualTo(maxRatio * (1 + 1e-12));
        }
        // same seed, same interval
        assertThat(BcaBootstrap.ratioOfMeans(before, after, 0.95, VerdictConfig.MIN_BOOTSTRAP_RESAMPLES, seed))
                .isEqualTo(b);
    }
}
