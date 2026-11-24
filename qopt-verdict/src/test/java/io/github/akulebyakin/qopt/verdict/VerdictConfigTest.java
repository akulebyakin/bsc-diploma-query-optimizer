package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Exact edges of every {@link VerdictConfig} constraint: the smallest accepted and the largest rejected value. */
class VerdictConfigTest {

    private static final VerdictConfig D = VerdictConfig.defaults();

    private static VerdictConfig with(double confidence, double cvLimit, double neutralLower, double neutralUpper,
                                      double harmful) {
        return new VerdictConfig(10, confidence, cvLimit, neutralLower, neutralUpper, harmful, 10_000, 1);
    }

    @Test
    void defaultsAreTheAdr0006Values() {
        assertThat(D).isEqualTo(new VerdictConfig(10, 0.95, 0.10, 0.95, 1.05, 1.05, 10_000, 20261028L));
    }

    @Test
    void minRunsOfTwoIsTheSmallestAccepted() {
        assertThat(D.withMinRuns(2).minRuns()).isEqualTo(2);
        assertThatThrownBy(() -> D.withMinRuns(1)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("minRuns must be at least 2, was 1");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -0.5, 1.0, 1.5, Double.NaN})
    void confidenceOutsideTheOpenUnitIntervalIsRejected(double confidence) {
        assertThatThrownBy(() -> with(confidence, 0.1, 0.95, 1.05, 1.05))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("confidence must be in (0, 1)");
    }

    @Test
    void confidenceJustInsideTheUnitIntervalIsAccepted() {
        assertThatCode(() -> with(Double.MIN_VALUE, 0.1, 0.95, 1.05, 1.05)).doesNotThrowAnyException();
        assertThatCode(() -> with(Math.nextDown(1.0), 0.1, 0.95, 1.05, 1.05)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -0.1, Double.NaN, Double.POSITIVE_INFINITY})
    void cvLimitMustBePositiveAndFinite(double cvLimit) {
        assertThatThrownBy(() -> D.withCvLimit(cvLimit)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cvLimit must be positive and finite");
    }

    @Test
    void withCvLimitChangesOnlyTheCvLimit() {
        VerdictConfig c = D.withCvLimit(Double.MIN_VALUE);
        assertThat(c.cvLimit()).isEqualTo(Double.MIN_VALUE);
        assertThat(c.withCvLimit(D.cvLimit())).isEqualTo(D);
    }

    @Test
    void withersKeepEveryOtherField() {
        assertThat(D.withMinRuns(12).withMinRuns(10)).isEqualTo(D);
        VerdictConfig b = D.withBootstrap(VerdictConfig.MIN_BOOTSTRAP_RESAMPLES, 7);
        assertThat(b.bootstrapResamples()).isEqualTo(500);
        assertThat(b.bootstrapSeed()).isEqualTo(7);
        assertThat(b.withBootstrap(D.bootstrapResamples(), D.bootstrapSeed())).isEqualTo(D);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -0.95, 1.0, 1.2, Double.NaN})
    void neutralLowerMustLieStrictlyBetweenZeroAndOne(double lower) {
        assertThatThrownBy(() -> with(0.95, 0.1, lower, 1.05, 1.05))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("neutral zone");
    }

    @ParameterizedTest
    @ValueSource(doubles = {1.0, 0.99, Double.NaN, Double.POSITIVE_INFINITY})
    void neutralUpperMustBeFiniteAndAboveOne(double upper) {
        assertThatThrownBy(() -> with(0.95, 0.1, 0.95, upper, 1.05))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("neutral zone");
    }

    @Test
    void neutralEdgesJustInsideAreAccepted() {
        assertThatCode(() -> with(0.95, 0.1, Double.MIN_VALUE, Math.nextUp(1.0), 1.05)).doesNotThrowAnyException();
        assertThatCode(() -> with(0.95, 0.1, Math.nextDown(1.0), Double.MAX_VALUE, 1.05)).doesNotThrowAnyException();
    }

    @Test
    void harmfulThresholdOfExactlyOneIsAcceptedBelowOrInfiniteIsNot() {
        assertThat(with(0.95, 0.1, 0.95, 1.05, 1.0).harmfulThreshold()).isEqualTo(1.0);
        for (double bad : new double[] {Math.nextDown(1.0), Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThatThrownBy(() -> with(0.95, 0.1, 0.95, 1.05, bad))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("harmfulThreshold");
        }
    }

    @Test
    void minimumNumberOfBootstrapResamplesIsAccepted() {
        assertThat(D.withBootstrap(VerdictConfig.MIN_BOOTSTRAP_RESAMPLES, 1).bootstrapResamples()).isEqualTo(500);
        assertThatThrownBy(() -> D.withBootstrap(VerdictConfig.MIN_BOOTSTRAP_RESAMPLES - 1, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least 500, was 499");
    }
}
