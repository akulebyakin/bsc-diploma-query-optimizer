package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import io.github.akulebyakin.qopt.api.problem.service.ProblemMeasure.Unit;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import org.junit.jupiter.api.Test;

/** The one number of a problem of the check catalog (ADR 0081). */
class ProblemMeasureTest {

    @Test
    void readsTheNumberOfTheTypeWithItsUnit() {
        assertThat(ProblemMeasure.ofFacts(ProblemType.CHATTY_REQUEST, Map.of("statements_median", "44.5",
                "statements_max", "48"))).isEqualTo(new ProblemMeasure(44.5, Unit.QUERIES));
        assertThat(ProblemMeasure.ofFacts(ProblemType.UNBOUNDED_RESULT, Map.of("estimated_rows", "1,250,000")))
                .isEqualTo(new ProblemMeasure(1_250_000, Unit.ROWS));
    }

    @Test
    void aTypeWithoutANumberAFactThatIsMissingAndATextGiveNone() {
        assertThat(ProblemMeasure.ofFacts(ProblemType.OPEN_SESSION_IN_VIEW, Map.of("endpoints", "4"))).isNull();
        assertThat(ProblemMeasure.ofFacts(ProblemType.CHATTY_REQUEST, Map.of())).isNull();
        assertThat(ProblemMeasure.ofFacts(ProblemType.CHATTY_REQUEST, Map.of("statements_median", "many"))).isNull();
    }
}
