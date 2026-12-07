package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.api.assistant.service.tool.PlanDiff;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PlanDiffTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    static final String SEQ_SCAN = """
            [{"Plan": {"Node Type": "Seq Scan", "Relation Name": "owners", "Alias": "o", "Total Cost": 2137.0,
              "Plan Rows": 120, "Filter": "((last_name)::text ~~ 'Dav%'::text)"}}]""";
    static final String INDEX_SCAN = """
            [{"Plan": {"Node Type": "Index Scan", "Index Name": "owners_last_name_idx", "Relation Name": "owners",
              "Total Cost": 12.1, "Plan Rows": 120, "Actual Total Time": 0.081, "Actual Rows": 118, "Actual Loops": 1,
              "Index Cond": "(((last_name)::text ~>=~ 'Dav'::text) AND (id > 42))"}}]""";
    static final String NESTED = """
            [{"Plan": {"Node Type": "Nested Loop", "Join Type": "Inner", "Total Cost": 50.0, "Plan Rows": 10, "Plans": [
              {"Node Type": "Seq Scan", "Relation Name": "vets", "Total Cost": 1.0, "Plan Rows": 6},
              {"Node Type": "Index Scan", "Index Name": "vet_specialties_pkey", "Relation Name": "vet_specialties",
               "Total Cost": 4.0, "Plan Rows": 2}]}}]""";

    @Test
    void reportsTheAccessChangeOfEachTable() {
        PlanDiff.Result diff = PlanDiff.compare(SEQ_SCAN, INDEX_SCAN, JSON, 10);
        assertThat(diff.changes()).containsExactly("owners: Seq Scan -> Index Scan using owners_last_name_idx");
        assertThat(diff.costBefore()).isEqualTo(2137.0);
        assertThat(diff.costAfter()).isEqualTo(12.1);
        assertThat(diff.actualMsBefore()).isNull();
        assertThat(diff.actualMsAfter()).isEqualTo(0.081);
    }

    @Test
    void masksAVeryLongLiteralWithoutStackOverflow() {
        // SonarQube java:S5998 on main (CI run 47639759288): the literal pattern recursed once per character
        String condition = "(note = '" + "x".repeat(200_000) + "''y'::text)";

        assertThat(PlanDiff.mask(condition)).isEqualTo("(note = ?::text)");
    }

    @Test
    void masksLiteralsInConditions() {
        PlanDiff.Result diff = PlanDiff.compare(SEQ_SCAN, INDEX_SCAN, JSON, 10);
        assertThat(String.join("\n", diff.outlineBefore())).contains("Filter: ((last_name)::text ~~ ?::text)")
                .doesNotContain("Dav");
        assertThat(String.join("\n", diff.outlineAfter())).doesNotContain("Dav").doesNotContain("42")
                .contains("actual 0.081 ms x 1 loops");
    }

    @Test
    void walksNestedPlansAndReportsTablesOnOneSideOnly() {
        PlanDiff.Result diff = PlanDiff.compare(NESTED, SEQ_SCAN, JSON, 2);
        assertThat(diff.outlineBefore()).containsExactly("Nested Loop Inner (cost 50.0, rows 10)",
                "  Seq Scan on vets (cost 1.0, rows 6)", "... 1 more nodes");
        assertThat(diff.changes()).containsExactly("vets: Seq Scan -> not read",
                "vet_specialties: Index Scan using vet_specialties_pkey -> not read", "owners: not read -> Seq Scan");
    }

    @Test
    void anUnreadablePlanHasNoNodes() {
        assertThat(PlanDiff.nodes("not json", JSON)).isEmpty();
        assertThat(PlanDiff.nodes(null, JSON)).isEmpty();
        assertThat(PlanDiff.compare(null, null, JSON, 5).changes()).isEmpty();
    }
}
