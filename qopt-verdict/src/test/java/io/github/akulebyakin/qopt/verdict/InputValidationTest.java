package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class InputValidationTest {

    private static final double[] TEN = {10, 11, 10.5, 10.2, 10.8, 10.1, 10.4, 10.9, 10.3, 10.6};

    @Test
    void rejectsTooFewRuns() {
        double[] nine = Arrays.copyOf(TEN, 9);
        assertThatThrownBy(() -> VerdictCalculator.evaluate(nine, TEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("before has 9 runs, at least 10 are required");
        assertThatThrownBy(() -> VerdictCalculator.evaluate(TEN, nine))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("after has 9 runs");
    }

    @Test
    void minRunsIsConfigurable() {
        double[] five = Arrays.copyOf(TEN, 5);
        VerdictConfig config = VerdictConfig.defaults().withMinRuns(5);
        assertThatCode(() -> VerdictCalculator.evaluate(five, five, config)).doesNotThrowAnyException();
    }

    @Test
    void rejectsNonPositiveAndNonFiniteValues() {
        for (double bad : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            double[] runs = TEN.clone();
            runs[3] = bad;
            assertThatThrownBy(() -> VerdictCalculator.evaluate(runs, TEN))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("before[3] = " + bad)
                    .hasMessageContaining("positive and finite");
            assertThatThrownBy(() -> VerdictCalculator.evaluate(TEN, runs))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("after[3]");
        }
    }

    @Test
    void rejectsNullArguments() {
        assertThatThrownBy(() -> VerdictCalculator.evaluate(null, TEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VerdictCalculator.evaluate(TEN, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VerdictCalculator.evaluate(TEN, TEN, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidConfig() {
        VerdictConfig d = VerdictConfig.defaults();
        assertThatThrownBy(() -> d.withMinRuns(1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> d.withCvLimit(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> d.withCvLimit(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> d.withBootstrap(499, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VerdictConfig(10, 1.0, 0.1, 0.95, 1.05, 1.05, 10_000, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VerdictConfig(10, 0.95, 0.1, 1.0, 1.05, 1.05, 10_000, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VerdictConfig(10, 0.95, 0.1, 0.95, 1.0, 1.05, 10_000, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VerdictConfig(10, 0.95, 0.1, 0.95, 1.05, 0.99, 10_000, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ruleRejectsNonFiniteValues() {
        VerdictConfig c = VerdictConfig.defaults();
        assertThatThrownBy(() -> VerdictCalculator.decide(Double.NaN, 0.4, 0.5, c))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("baselineCv");
        assertThatThrownBy(() -> VerdictCalculator.decide(0.02, Double.NaN, 0.5, c))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ciLower");
        assertThatThrownBy(() -> VerdictCalculator.decide(0.02, 0.4, Double.POSITIVE_INFINITY, c))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ciUpper");
        assertThatThrownBy(() -> VerdictCalculator.isHarmful(Double.NaN, c))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ciLower");
    }

    @Test
    void rejectsRunTimesThatOverflow() {
        double[] huge = TEN.clone();
        Arrays.fill(huge, 0, 5, Double.MAX_VALUE / 2);
        assertThatThrownBy(() -> VerdictCalculator.evaluate(huge, TEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("before run times are too large");
        assertThatThrownBy(() -> VerdictCalculator.evaluate(TEN, huge))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("after run times are too large");
    }
}
