package io.github.akulebyakin.qopt.api.suggestion;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * ADR 0034 (defect E2E-6) through the API: one index suggestion addresses two problems and is listed once, with both
 * problems; each problem shows it; a duplicate merged by V20 is not listed, still opens by id, and verifying or
 * deciding it gives 409 {@code SUGGESTION_MERGED}.
 */
class OneIndexSuggestionApiIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();

    static long developerId;
    static long leadId;
    static Project project;
    static long listProblem;
    static long countProblem;
    static long survivor;
    static long merged;

    @BeforeAll
    static void data() {
        developerId = FIXTURES.user("Dana Developer", "DEVELOPER");
        leadId = FIXTURES.user("Lars Lead", "TECH_LEAD");
        project = FIXTURES.project("DONE");
        listProblem = FIXTURES.fullScanProblem(project, "select o.id from owners o where o.last_name like ?",
                "owners", 100010, 3000, 0.4);
        countProblem = FIXTURES.fullScanProblem(project, "select count(o.id) from owners o where o.last_name like ?",
                "owners", 100010, 2000, 0.3);
        survivor = FIXTURES.indexSuggestion(project, listProblem, "Add an index on owners.last_name");
        FIXTURES.jdbc().update("INSERT INTO recommendation_problem (recommendation_id, problem_id, project_id)"
                + " VALUES (?, ?, ?)", survivor, countProblem, project.id());
        // a copy for the count problem as the worker wrote it before ADR 0034, merged into the survivor by V20
        merged = FIXTURES.indexSuggestion(project, countProblem, "Add an index on owners.last_name");
        FIXTURES.jdbc().update("UPDATE recommendation SET merged_into_id = ? WHERE id = ?", survivor, merged);
    }

    @Test
    void theIndexIsListedOnceWithBothProblems() throws Exception {
        mvc.perform(get("/api/v1/projects/{projectId}/suggestions", project.id())
                        .with(SignedIn.as(developerId, PlatformRole.DEVELOPER)).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains((int) survivor)))
                .andExpect(jsonPath("$.items[0].problemId").value(listProblem))
                .andExpect(jsonPath("$.items[0].problemIds").value(contains((int) listProblem, (int) countProblem)))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void bothProblemsShowTheSameSuggestion() throws Exception {
        for (long problem : new long[] {listProblem, countProblem}) {
            mvc.perform(get("/api/v1/problems/{id}", problem)
                            .with(SignedIn.as(developerId, PlatformRole.DEVELOPER)).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.suggestions[*].id").value(contains((int) survivor)))
                    .andExpect(jsonPath("$.suggestions[0].problemIds")
                            .value(contains((int) listProblem, (int) countProblem)))
                    .andExpect(jsonPath("$.suggestions[0].mergedIntoId").value(nullValue()));
        }
    }

    @Test
    void aMergedDuplicateOpensByIdButCannotBeVerifiedOrDecided() throws Exception {
        mvc.perform(get("/api/v1/suggestions/{id}", merged)
                        .with(SignedIn.as(developerId, PlatformRole.DEVELOPER)).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedIntoId").value(survivor));
        mvc.perform(post("/api/v1/suggestions/{id}/verifications", merged)
                        .with(SignedIn.as(developerId, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"snapshotId\":" + project.snapshotId() + ",\"workloadId\":\"" + project.endpoint()
                                + "|24h\",\"repetitions\":10}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUGGESTION_MERGED"));
        mvc.perform(post("/api/v1/suggestions/{id}/decision", merged)
                        .with(SignedIn.as(leadId, PlatformRole.TECH_LEAD)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"reason\":\"Duplicate of the other index\","
                                + "\"expectedStatus\":\"UNVERIFIED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUGGESTION_MERGED"));
    }
}
