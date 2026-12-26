package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

class TimeComparisonTest {

    private static final ResultDifference SAME = new ResultDifference(Set.of(), Set.of());

    /** 30 runs around a mean with 2 % noise. */
    static double[] runs(double mean, long seed) {
        Random random = new Random(seed);
        return random.doubles(30).map(d -> mean * (0.98 + 0.04 * d)).toArray();
    }

    static Outcome outcome(double control, double after) {
        return TimeComparison.of(runs(100, 1), runs(control, 2), runs(after, 3)).outcome(SAME);
    }

    @Test
    void decidesWhenBothOldProcessesAgree() {
        assertThat(outcome(100, 180)).isEqualTo(Outcome.SLOWER);
        assertThat(outcome(100, 50)).isEqualTo(Outcome.FASTER);
        assertThat(outcome(100, 100)).isEqualTo(Outcome.NO_DIFFERENCE);
    }

    @Test
    void aDifferenceAsSmallAsBetweenTheOldProcessesIsNoVerdict() {
        // 7 % slower than one old process, 3 % slower than the other
        assertThat(outcome(104, 107)).isEqualTo(Outcome.INCONCLUSIVE);
    }

    @Test
    void aMachineThatSlowsDownChangesNothing() {
        double[] before = runs(100, 1);
        double[] control = runs(100, 2);
        double[] after = runs(100, 3);
        for (int i = 0; i < before.length; i++) {
            double drift = 1 + i / 10.0;
            before[i] *= drift;
            control[i] *= drift;
            after[i] *= drift;
        }
        assertThat(TimeComparison.of(before, control, after).outcome(SAME)).isEqualTo(Outcome.NO_DIFFERENCE);
    }

    @Test
    void anOldVersionThatDiffersFromItselfMakesTheComparisonUseless() {
        TimeComparison noisy = TimeComparison.of(runs(100, 1), runs(120, 2), runs(300, 3));
        assertThat(noisy.tooNoisy()).isTrue();
        assertThat(noisy.outcome(SAME)).isEqualTo(Outcome.TOO_NOISY);
    }

    @Test
    void anotherResultCountsMoreThanAnySpeed() {
        ResultDifference different = new ResultDifference(Set.of("response a"), Set.of());
        assertThat(TimeComparison.of(runs(100, 1), runs(100, 2), runs(10, 3)).outcome(different))
                .isEqualTo(Outcome.DIFFERENT_RESULT);
    }

    @Test
    void theRangeCoversBothComparisons() {
        TimeComparison t = TimeComparison.of(runs(100, 1), runs(103, 2), runs(200, 3));
        assertThat(t.ciLower()).isLessThan(200 / 103.0);
        assertThat(t.ciUpper()).isGreaterThan(1.99);
        assertThat(t.ratio()).isBetween(1.94, 2.0);
    }
}
