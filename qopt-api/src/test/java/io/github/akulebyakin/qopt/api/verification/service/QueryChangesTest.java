package io.github.akulebyakin.qopt.api.verification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class QueryChangesTest {

    static Map<String, Object> query(String label, int statements, long nanos) {
        return Map.of("label", label, "sql", "select " + label, "statements", statements, "nanos", nanos);
    }

    @Test
    void oneRequestIsOneParameterSetAndTheTimesAddUpToTheMedian() {
        Map<String, Object> evidence = Map.of("statements", List.of(Map.of("parameterSets", 4)),
                "beforeQueries", List.of(query("parent", 4, 100), query("child", 14, 300)),
                "afterQueries", List.of(query("parent", 4, 100), query("batch", 4, 100)));

        List<QueryChange> changes = QueryChanges.of(evidence, 8.0, 5.0);

        assertThat(changes).containsExactly(
                new QueryChange("parent", "select parent", new QueryChange.Load(1, 2), new QueryChange.Load(1, 2.5)),
                new QueryChange("child", "select child", new QueryChange.Load(3.5, 6), null),
                new QueryChange("batch", "select batch", null, new QueryChange.Load(1, 2.5)));
        assertThat(changes.stream().filter(c -> c.before() != null).mapToDouble(c -> c.before().ms()).sum())
                .isCloseTo(8.0, within(1e-9));
    }

    @Test
    void aBatchWriteHasNoParameterSetsAndIsOneRequest() {
        Map<String, Object> evidence = Map.of("statements", List.of(), "beforeQueries",
                List.of(query("insert", 50, 10)), "afterQueries", List.of(query("insert batch", 1, 10)));
        assertThat(QueryChanges.of(evidence, 5, 1)).extracting(QueryChange::label)
                .containsExactly("insert", "insert batch");
        assertThat(QueryChanges.of(evidence, 5, 1).getFirst().before()).isEqualTo(new QueryChange.Load(50, 5));
    }

    @Test
    void olderAndBrokenResultsHaveNone() {
        assertThat(QueryChanges.of(null, 1, 1)).isEmpty();
        assertThat(QueryChanges.of(Map.of(), 1, 1)).isEmpty();
        assertThat(QueryChanges.of(Map.of("beforeQueries", List.of(query("parent", 1, 5))), 1, 1)).isEmpty();
        assertThat(QueryChanges.of(Map.of("beforeQueries", List.of("x"), "afterQueries", "y"), 1, 1)).isEmpty();
        assertThat(QueryChanges.of(Map.of("beforeQueries", List.of(query("parent", 1, 0)),
                "afterQueries", List.of(query("parent", 1, 5))), 1, 1)).isEmpty();
    }
}
