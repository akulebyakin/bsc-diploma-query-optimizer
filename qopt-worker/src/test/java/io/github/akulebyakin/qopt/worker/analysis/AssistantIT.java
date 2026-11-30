package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.assistant.Assistant;
import io.github.akulebyakin.qopt.worker.assistant.AssistantPrompt;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * T3 against the recorded provider (ADR 0027 amendment): after the worker's analysis of the spike-shaped PetClinic
 * statements (two full scans of owners), the assistant is asked about both. One prompt has a recorded answer with an
 * index (the same DDL as the detector's) and a rewrite; the other has none. Needs Docker.
 */
class AssistantIT extends AbstractWorkerIT {

    static final Path ANSWERS;

    static {
        try {
            ANSWERS = Files.createTempDirectory("qopt-assistant-answers");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static final String ANALYSIS_URL = createDatabase("petclinic_assistant", "/petclinic/schema.sql",
            "/petclinic/scale-data.sql");

    @DynamicPropertySource
    static void assistant(DynamicPropertyRegistry registry) {
        registry.add("qopt.analysis.jdbc-url", () -> ANALYSIS_URL);
        registry.add("qopt.analysis.username", AbstractWorkerIT::databaseUser);
        registry.add("qopt.analysis.password", AbstractWorkerIT::databasePassword);
        registry.add("qopt.assistant.enabled", () -> "true");
        registry.add("qopt.assistant.answers-dir", ANSWERS::toString);
    }

    @Autowired
    AnalysisService analysis;

    @Autowired
    Assistant assistant;

    @Test
    void recordedAnswersBecomeGeneratedUnverifiedSuggestionsAndAreAskedOnce() throws Exception {
        long project = fixtures.project("petclinic");
        SpikeBatches s = SpikeBatches.start();
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2));
        analysis.analyze(project).orElseThrow();
        List<Problem> scans = readModelAsOwner().problems(project, null, Problem.FULL_SCAN, Problem.OPEN);
        assertThat(scans).hasSize(2);
        Problem list = scans.stream().filter(p -> p.statementSql().equals(Rows.OWNERS_SQL)).findFirst().orElseThrow();
        String detectorDdl = jdbc.queryForObject("SELECT DISTINCT index_ddl FROM index_recommendation", String.class);
        Files.writeString(ANSWERS.resolve(AssistantPrompt.sha256(AssistantPrompt.of(list)) + ".json"), """
                {"model": "recorded-test-model", "inputTokens": 310, "outputTokens": 95,
                 "answer": {"explanation": "A prefix LIKE cannot use the default B-tree index. A pattern index can.",
                            "candidates": [{"kind": "CREATE_INDEX", "sql": %s},
                                           {"kind": "QUERY_REWRITE", "sql": "select o1_0.id from owners o1_0"}]}}"""
                .formatted(json.writeValueAsString(detectorDdl)));

        assertThat(assistant.consult(project)).isEqualTo(2);

        List<Map<String, Object>> stored = jdbc.queryForList("""
                SELECT problem_id, provider, model, input_tokens, output_tokens, outcome, answer IS NOT NULL AS has_answer
                FROM assistant_answer WHERE project_id = ? ORDER BY problem_id""", project);
        assertThat(stored).hasSize(2);
        Map<String, Object> used = stored.stream().filter(r -> r.get("problem_id").equals(list.id())).findFirst()
                .orElseThrow();
        assertThat(used).containsEntry("provider", "recorded").containsEntry("model", "recorded-test-model")
                .containsEntry("input_tokens", 310).containsEntry("output_tokens", 95)
                .containsEntry("outcome", "USED").containsEntry("has_answer", true);
        assertThat(stored).filteredOn(r -> !r.get("problem_id").equals(list.id())).singleElement()
                .satisfies(r -> assertThat(r).containsEntry("outcome", "NO_ANSWER").containsEntry("has_answer", false));

        // the index is the detector's recommendation (one per DDL, ADR 0034): linked, origin kept; the rewrite is new
        assertThat(jdbc.queryForList("""
                SELECT r.kind || ':' || r.origin || ':' || r.status
                FROM assistant_recommendation a JOIN recommendation r ON r.id = a.recommendation_id
                ORDER BY r.kind""", String.class))
                .containsExactly("CREATE_INDEX:DETECTOR:UNVERIFIED", "QUERY_REWRITE:ASSISTANT:UNVERIFIED");
        assertThat(jdbc.queryForObject("""
                SELECT r.summary FROM recommendation r WHERE r.origin = 'ASSISTANT'""", String.class))
                .isEqualTo("Generated, unverified rewrite: A prefix LIKE cannot use the default B-tree index.");
        assertThat(jdbc.queryForObject("SELECT rewritten_sql FROM rewrite_recommendation", String.class))
                .isEqualTo("select o1_0.id from owners o1_0");

        // the same prompts are not asked again (cache by prompt hash), however often the analysis runs
        analysis.analyze(project).orElseThrow();
        assertThat(assistant.consult(project)).isZero();
        assertThat(count("assistant_answer")).isEqualTo(2);
    }
}
