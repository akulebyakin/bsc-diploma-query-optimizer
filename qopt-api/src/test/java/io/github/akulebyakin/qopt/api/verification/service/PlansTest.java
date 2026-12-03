package io.github.akulebyakin.qopt.api.verification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class PlansTest {

    static Map<String, Object> plan(String label, String sql, String json) {
        return Map.of("label", label, "sql", sql, "json", json);
    }

    @Test
    void anNPlusOneFixPairsTheParentsAndTheChildWithTheBatch() {
        Map<String, Object> evidence = Map.of(
                "beforePlans", List.of(plan("parent", "select p", "[1]"), plan("child", "select c", "[2]")),
                "afterPlans", List.of(plan("parent", "select p", "[3]"), plan("batch", "select b", "[4]")));

        assertThat(Plans.pairs(evidence)).containsExactly(
                new PlanPair("parent", "select p", "select p", "[1]", "[3]"),
                new PlanPair("child -> batch", "select c", "select b", "[2]", "[4]"));
        assertThat(Plans.first(evidence, "beforePlans")).isEqualTo("[1]");
    }

    @Test
    void aMissingSideIsNull() {
        Map<String, Object> evidence = Map.of("beforePlans", List.of(plan("statement 1", "select 1", "[1]")));

        assertThat(Plans.pairs(evidence))
                .containsExactly(new PlanPair("statement 1", "select 1", null, "[1]", null));
        assertThat(Plans.first(evidence, "afterPlans")).isNull();
    }

    @Test
    void noEvidenceOrMalformedEntriesGiveNoPairs() {
        assertThat(Plans.pairs(null)).isEmpty();
        assertThat(Plans.pairs(Map.of("beforePlans", "text"))).isEmpty();
        assertThat(Plans.pairs(Map.of("beforePlans", List.of("x"), "afterPlans", List.of()))).isEmpty();
        assertThat(Plans.pairs(Map.of("beforePlans", List.of(Map.of()))))
                .containsExactly(new PlanPair("plan 1", null, null, null, null));
    }
}
