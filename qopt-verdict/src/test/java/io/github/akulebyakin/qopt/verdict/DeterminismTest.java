package io.github.akulebyakin.qopt.verdict;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DeterminismTest {

    private final double[] before = new LogNormalRuns(1).draw(12, 40, 0.04);
    private final double[] after = new LogNormalRuns(2).draw(10, 30, 0.06);

    @Test
    void sameInputGivesSameResult() {
        VerdictResult first = VerdictCalculator.evaluate(before, after);
        VerdictResult second = VerdictCalculator.evaluate(before.clone(), after.clone());
        assertThat(second).isEqualTo(first);
        assertThat(second.bootstrap().lower()).isEqualTo(first.bootstrap().lower());
        assertThat(second.bootstrap().upper()).isEqualTo(first.bootstrap().upper());
    }

    @Test
    void seedChangesOnlyTheBootstrapInterval() {
        VerdictResult a = VerdictCalculator.evaluate(before, after);
        VerdictResult b = VerdictCalculator.evaluate(before, after, VerdictConfig.defaults().withBootstrap(10_000, 7));
        assertThat(b.bootstrap().lower()).isNotEqualTo(a.bootstrap().lower());
        assertThat(b.ciLower()).isEqualTo(a.ciLower());
        assertThat(b.ciUpper()).isEqualTo(a.ciUpper());
        assertThat(b.verdict()).isEqualTo(a.verdict());
    }

    @Test
    void inputArraysAreNotModified() {
        double[] b = before.clone();
        double[] a = after.clone();
        VerdictCalculator.evaluate(b, a);
        assertThat(b).containsExactly(before);
        assertThat(a).containsExactly(after);
    }
}
