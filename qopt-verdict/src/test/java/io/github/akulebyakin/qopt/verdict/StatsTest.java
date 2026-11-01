package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class StatsTest {

    @Test
    void percentileType7ByHand() {
        // sorted 1..10: h = 9 p; p = 0.5 -> 4.5 -> 5.5; p = 0.95 -> 8.55 -> 9.55
        double[] x = {7, 3, 10, 1, 5, 9, 2, 8, 4, 6};
        assertThat(Stats.percentile(x, 0.5)).isEqualTo(5.5);
        assertThat(Stats.percentile(x, 0.95)).isCloseTo(9.55, within(1e-12));
        assertThat(Stats.percentile(x, 0.0)).isEqualTo(1.0);
        assertThat(Stats.percentile(x, 1.0)).isEqualTo(10.0);
    }

    @Test
    void percentileDoesNotReorderInput() {
        double[] x = {3, 1, 2};
        Stats.percentile(x, 0.5);
        assertThat(x).containsExactly(3, 1, 2);
    }

    @Test
    void cvUsesSampleStandardDeviation() {
        // mean 5, deviations -2..2 -> sum of squares 10, n - 1 = 4 -> sd sqrt(2.5)
        double[] x = {3, 4, 5, 6, 7};
        assertThat(Stats.coefficientOfVariation(x)).isCloseTo(Math.sqrt(2.5) / 5, within(1e-15));
    }
}
