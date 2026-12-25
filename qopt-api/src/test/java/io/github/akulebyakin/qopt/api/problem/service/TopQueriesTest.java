package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.akulebyakin.qopt.api.problem.persistence.ProblemFactRow;
import io.github.akulebyakin.qopt.api.problem.persistence.TopStatementRow;
import org.junit.jupiter.api.Test;

/** The repeated queries of a chatty request, read from the worker's facts (ADR 0081). */
class TopQueriesTest {

    private static ProblemFactRow fact(String name, String value) {
        return new ProblemFactRow(name, name, value, null);
    }

    @Test
    void readsTheTopFactsInTheirOrderAndSkipsTheRest() {
        assertThat(TopQueries.parse(List.of(fact("statements_median", "44"),
                fact("top_1", "21.5 per request: select v.id from visits v where v.pet_id=?"),
                fact("top_2", "1.0 per request: select '3 per request: x'"),
                fact("top_3", "a value of a newer worker"), fact("advice", "2.0 per request: no"))))
                .containsExactly(new TopQueries.Top(21.5, "select v.id from visits v where v.pet_id=?"),
                        new TopQueries.Top(1.0, "select '3 per request: x'"));
    }

    @Test
    void aTextNamesTheOneQueryBehindIt() {
        TopStatementRow a1 = new TopStatementRow("a", "a", 1, 10L);
        TopStatementRow a2 = new TopStatementRow("a", "a", 1, 11L);
        TopStatementRow b = new TopStatementRow("b", "b", 2, null);
        List<TopStatementRow> statements = List.of(a1, a2, b);
        assertThat(TopQueries.matches("a", statements)).containsExactly(a1, a2);
        assertThat(TopQueries.matches("b", statements)).containsExactly(b);
        assertThat(TopQueries.matches("c", statements)).isEmpty();
    }

    @Test
    void aCutTextThatFitsTwoQueriesNamesNone() {
        assertThat(TopQueries.matches("a…", List.of(new TopStatementRow("a…", "a1", 1, 10L),
                new TopStatementRow("a…", "a2", 2, null)))).isEmpty();
    }
}
