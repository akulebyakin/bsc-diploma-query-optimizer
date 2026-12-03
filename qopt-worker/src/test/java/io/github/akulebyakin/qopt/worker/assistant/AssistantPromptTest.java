package io.github.akulebyakin.qopt.worker.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.junit.jupiter.api.Test;

/** The prompt holds the stored facts of a full scan only and is the same text every time (ADR 0027). */
class AssistantPromptTest {

    static Problem scan(String reason) {
        return new Problem(7L, Problem.FULL_SCAN, Problem.OPEN, "GET /owners", "f".repeat(64),
                "select o1_0.id from owners o1_0 where o1_0.last_name like ? escape '\\'", 3, 1_000_000, 0.4,
                new StatementRow.Location("org.example.OwnerController", "processFindForm", 112), null,
                new Problem.FullScan("public", "owners", 100_010, 12, "(last_name ~~ 'a%'::text)", reason));
    }

    @Test
    void thePromptNamesTheStatementTheTableAndTheFilterAndNothingElse() {
        String prompt = AssistantPrompt.of(scan(null));
        assertThat(prompt).startsWith("qopt assistant prompt v1")
                .contains("Statement: select o1_0.id from owners o1_0 where o1_0.last_name like ? escape '\\'")
                .contains("Scanned table: public.owners, about 100010 rows")
                .contains("Filter of the sequential scan: (last_name ~~ 'a%'::text)")
                .contains("Endpoint: GET /owners")
                .contains("Code location: org.example.OwnerController.processFindForm()")
                .doesNotContain("advisor");
        assertThat(AssistantPrompt.of(scan("a pattern with a leading wildcard")))
                .contains("Why the rule-based advisor proposed no index: a pattern with a leading wildcard");
    }

    @Test
    void theSameProblemGivesTheSameHash() {
        assertThat(AssistantPrompt.sha256(AssistantPrompt.of(scan(null))))
                .isEqualTo(AssistantPrompt.sha256(AssistantPrompt.of(scan(null)))).hasSize(64)
                .isNotEqualTo(AssistantPrompt.sha256(AssistantPrompt.of(scan("other"))));
    }

    @Test
    void theSummaryOfACandidateSaysItIsGeneratedAndUnverified() {
        assertThat(AssistantRepository.summary("index", "Use a pattern index. It helps prefix searches."))
                .isEqualTo("Generated, unverified index: Use a pattern index.");
        assertThat(AssistantRepository.summary("rewrite", null)).isEqualTo("Generated, unverified rewrite");
        assertThat(AssistantRepository.summary("index", "x".repeat(300))).hasSize("Generated, unverified index: ".length() + 200);
    }
}
