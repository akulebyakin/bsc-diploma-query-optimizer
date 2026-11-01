package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/**
 * Deterministic parts of the BCa interval. Reference levels from Python 3.9.6 {@code statistics.NormalDist}:
 * <pre>
 * N = NormalDist()
 * def lvl(z0, a, q):
 *     z = z0 + N.inv_cdf(q); return N.cdf(z0 + z / (1 - a * z))
 * for z0, a in [(0.0, 0.0), (0.1, 0.05), (-0.2, 0.1), (0.3, -0.08)]:
 *     print(z0, a, repr(lvl(z0, a, 0.025)), repr(lvl(z0, a, 0.975)))
 * </pre>
 * Output:
 * <pre>
 * 0.0 0.0 0.025000000000000022 0.975
 * 0.1 0.05 0.05461007689835956 0.9917237368688839
 * -0.2 0.1 0.024060889696710608 0.9735581438656281
 * 0.3 -0.08 0.053246498229009176 0.9865832305012749
 * </pre>
 */
class BcaBootstrapTest {

    private static final double TIGHT = 1e-9;

    @Test
    void adjustedLevelMatchesHandComputedValues() {
        assertThat(BcaBootstrap.adjustedLevel(0.0, 0.0, 0.025)).isCloseTo(0.025, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(0.0, 0.0, 0.975)).isCloseTo(0.975, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(0.1, 0.05, 0.025)).isCloseTo(0.05461007689835956, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(0.1, 0.05, 0.975)).isCloseTo(0.9917237368688839, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(-0.2, 0.1, 0.025)).isCloseTo(0.024060889696710608, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(-0.2, 0.1, 0.975)).isCloseTo(0.9735581438656281, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(0.3, -0.08, 0.025)).isCloseTo(0.053246498229009176, within(TIGHT));
        assertThat(BcaBootstrap.adjustedLevel(0.3, -0.08, 0.975)).isCloseTo(0.9865832305012749, within(TIGHT));
    }

    @Test
    void boundsReadAdjustedLevelsFromSortedReplicates() {
        // replicates 0, 1, ..., 1000: the type 7 percentile at level p is exactly 1000 p
        double[] sorted = new double[1001];
        for (int i = 0; i < sorted.length; i++) {
            sorted[i] = i;
        }
        double[] plain = BcaBootstrap.bounds(sorted, 0.0, 0.0, 0.95);
        assertThat(plain[0]).isCloseTo(25.0, within(1e-9));
        assertThat(plain[1]).isCloseTo(975.0, within(1e-9));

        double[] adjusted = BcaBootstrap.bounds(sorted, 0.1, 0.05, 0.95);
        assertThat(adjusted[0]).isCloseTo(54.61007689835956, within(1e-6));
        assertThat(adjusted[1]).isCloseTo(991.7237368688839, within(1e-6));

        // flipping the sign of z0 moves both bounds the other way
        double[] flipped = BcaBootstrap.bounds(sorted, -0.1, 0.05, 0.95);
        assertThat(flipped[0]).isLessThan(plain[0]);
        assertThat(flipped[1]).isLessThan(plain[1]);
    }

    @Test
    void biasCorrectionCountsTiesHalf() {
        // estimate 2: one value below, two equal, one above -> (1 + 3) / 8 = 0.5 -> z0 = 0
        assertThat(BcaBootstrap.biasCorrection(new double[] {1, 2, 2, 3}, 2.0)).isCloseTo(0.0, within(1e-12));
        // all replicates above the estimate: proportion clamped to 0.5 / B, so z0 is finite and negative
        double z0 = BcaBootstrap.biasCorrection(new double[] {3, 4, 5, 6}, 2.0);
        assertThat(z0).isNegative().isFinite();
    }

    @Test
    void undefinedAdjustedLevelGivesNaN() {
        // z = 0 + 1.96 at level 0.975; a = 1 makes 1 - a z negative
        assertThat(BcaBootstrap.adjustedLevel(0.0, 1.0, 0.975)).isNaN();
        double[] sorted = {1, 2, 3, 4};
        double[] bounds = BcaBootstrap.bounds(sorted, 0.0, 1.0, 0.95);
        assertThat(bounds[0]).isFinite();
        assertThat(bounds[1]).isNaN();
    }
}
