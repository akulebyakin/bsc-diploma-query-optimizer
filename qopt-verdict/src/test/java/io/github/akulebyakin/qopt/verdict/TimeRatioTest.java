package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The interval and the verdict without the bootstrap (ADR 0090) are those of {@link VerdictCalculator#evaluate}. */
class TimeRatioTest {

    private static double[] times(long seed, double mean) {
        Random random = new Random(seed);
        return IntStream.range(0, 30).mapToDouble(i -> mean * Math.exp(0.1 * random.nextGaussian())).toArray();
    }

    @Test
    void equalsTheFullEvaluation() {
        double[] before = times(1, 40);
        double[] after = times(2, 72);
        VerdictResult full = VerdictCalculator.evaluate(before, after);

        TimeRatio ratio = VerdictCalculator.ratio(before, after, VerdictConfig.defaults());

        assertThat(ratio).isEqualTo(new TimeRatio(full.ratio(), full.ciLower(), full.ciUpper(),
                full.welchDf(), Verdict.DEGRADES));
        assertThat(full.verdict()).isEqualTo(Verdict.DEGRADES);
    }

    @Test
    void checksTheRunsLikeTheFullEvaluation() {
        double[] before = times(1, 40);
        assertThatThrownBy(() -> VerdictCalculator.ratio(before, new double[] {1}, VerdictConfig.defaults()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("after has 1 runs");
    }
}
