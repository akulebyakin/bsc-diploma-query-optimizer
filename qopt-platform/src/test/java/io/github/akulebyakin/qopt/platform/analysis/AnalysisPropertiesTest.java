package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/** Thresholds have the same bounds as the CHECK constraints of {@code analysis_run} (V8). */
class AnalysisPropertiesTest {

    private static AnalysisProperties of(int nPlusOne, long fullScan) {
        return new AnalysisProperties(null, null, null, nPlusOne, fullScan, Duration.ofSeconds(5),
                Duration.ofSeconds(60), 1000);
    }

    @Test
    void thresholdsBelowTheDatabaseBoundsStopStartup() {
        assertThatThrownBy(() -> of(1, 10_000)).hasMessageContaining("n-plus-one-threshold must be at least 2");
        assertThatThrownBy(() -> of(10, 0)).hasMessageContaining("full-scan-row-threshold must be at least 1");
        assertThatCode(() -> of(2, 1)).doesNotThrowAnyException();
    }
}
