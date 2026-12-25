package io.github.akulebyakin.qopt.api.suggestion;

import static io.github.akulebyakin.qopt.api.testsupport.PageBounds.assertPageIsBounded;
import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Operations {@code listSuggestions}, {@code getSuggestion} and {@code decide} end to end on the migrated database
 * (step B9): filters and pages, the change of every kind, the history with masked names, the decision rules, the
 * conflict answers and constant statement counts.
 */
class SuggestionsApiIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    // plus one for the further problems of the suggestions (ADR 0034)
    static final int LIST_STATEMENTS = 5;
    static final int DETAIL_STATEMENTS = 6;

    static long viewerId;
    static long leadId;
    static Project project;
    static long problemId;
    static long indexSuggestion;
    static long ormSuggestion;
    static long rewriteSuggestion;
    static long indexVerification;
    static long queuedVerification;

    @BeforeAll
    static void data() {
        viewerId = FIXTURES.user("Vera Viewer", "DEVELOPER");
        leadId = FIXTURES.user("Lena Lead", "TECH_LEAD");
        project = FIXTURES.project("DONE");
        problemId = FIXTURES.fullScanProblem(project, "select o.id from owners o where o.last_name like ?", "owners",
                100010, 3000, 0.4);
        indexSuggestion = FIXTURES.indexSuggestion(project, problemId, "Add an index on owners.last_name");
        ormSuggestion = FIXTURES.ormSuggestion(project, problemId, "Load visits in batches");
        rewriteSuggestion = FIXTURES.rewriteSuggestion(project, problemId, "Update the owners in one statement",
                "update owners set city = ? where id = ?");
        FIXTURES.finishedVerification(project, indexSuggestion, "DEGRADES", 1.5);
        indexVerification = FIXTURES.finishedVerification(project, indexSuggestion, "IMPROVES", 0.25);
        FIXTURES.finishedVerification(project, ormSuggestion, "INCONCLUSIVE", 0.9);
        queuedVerification = FIXTURES.queuedVerification(project, ormSuggestion);
    }

    static MockHttpServletRequestBuilder list(long projectId) {
        return get("/api/v1/projects/{projectId}/suggestions", projectId)
                .with(SignedIn.as(viewerId, PlatformRole.DEVELOPER)).accept(MediaType.APPLICATION_JSON);
    }

    static MockHttpServletRequestBuilder detail(long suggestionId) {
        return get("/api/v1/suggestions/{suggestionId}", suggestionId)
                .with(SignedIn.as(viewerId, PlatformRole.DEVELOPER)).accept(MediaType.APPLICATION_JSON);
    }

    static MockHttpServletRequestBuilder decide(long suggestionId, long userId, String body) {
        return post("/api/v1/suggestions/{suggestionId}/decision", suggestionId)
                .with(SignedIn.as(userId, PlatformRole.TECH_LEAD)).with(SignedIn.csrfToken())
                .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON).content(body);
    }

    static String decision(String decision, String reason, String expectedStatus) {
        return "{\"decision\":\"" + decision + "\"," + (reason == null ? "" : "\"reason\":\"" + reason + "\",")
                + "\"expectedStatus\":\"" + expectedStatus + "\"}";
    }

    // ---------------------------------------------------------------- lists

    @Test
    void listsTheSuggestionsOfAProjectWithTheLatestFinishedVerdict() throws Exception {
        mvc.perform(list(project.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains((int) indexSuggestion, (int) ormSuggestion,
                        (int) rewriteSuggestion)))
                .andExpect(jsonPath("$.items[0].problemId").value(problemId))
                .andExpect(jsonPath("$.items[0].problemTitle").value("Full scan of owners by last_name"))
                .andExpect(jsonPath("$.items[0].kind").value("CREATE_INDEX"))
                .andExpect(jsonPath("$.items[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$.items[0].title").value("Add an index on owners.last_name"))
                .andExpect(jsonPath("$.items[0].verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.items[0].speedup").value(closeTo(4.0, 1e-9)))
                .andExpect(jsonPath("$.items[0].lastVerificationId").value(indexVerification))
                .andExpect(jsonPath("$.items[0].lastTestedAt").isString())
                // the latest verification is queued; the verdict is the one of the latest finished verification
                .andExpect(jsonPath("$.items[1].verdict").value("INCONCLUSIVE"))
                .andExpect(jsonPath("$.items[1].lastVerificationId").value(queuedVerification))
                .andExpect(jsonPath("$.items[2].verdict").value(nullValue()))
                .andExpect(jsonPath("$.items[2].speedup").value(nullValue()))
                .andExpect(jsonPath("$.items[2].lastTestedAt").value(nullValue()))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    void filtersByStatusKindAndLatestVerdictAndPages() throws Exception {
        mvc.perform(list(project.id()).param("status", "UNVERIFIED"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) rewriteSuggestion)));
        mvc.perform(list(project.id()).param("kind", "N_PLUS_ONE_FIX"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) ormSuggestion)));
        // DEGRADES was an earlier verdict of the index suggestion, not its latest one
        mvc.perform(list(project.id()).param("verdict", "DEGRADES"))
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(list(project.id()).param("verdict", "IMPROVES"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) indexSuggestion)));
        mvc.perform(list(project.id()).param("size", "2").param("page", "1"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) rewriteSuggestion)))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void unknownProjectHasNoSuggestions() throws Exception {
        mvc.perform(list(Long.MAX_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void wrongFiltersAreFieldErrors() throws Exception {
        mvc.perform(list(project.id()).param("kind", "MAGIC"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("kind"));
        mvc.perform(list(project.id()).param("size", "500"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
    }

    // ---------------------------------------------------------------- detail

    @Test
    void aPageWhoseOffsetOverflowsIsAFieldError() throws Exception {
        assertPageIsBounded(mvc, () -> list(project.id()));
    }

    @Test
    void indexSuggestionShowsTheDdlAsChangeAndDiff() throws Exception {
        mvc.perform(detail(indexSuggestion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change").value("CREATE INDEX owners_last_name_idx ON owners (last_name)"))
                .andExpect(jsonPath("$.diff").value("+CREATE INDEX owners_last_name_idx ON owners (last_name);"))
                .andExpect(jsonPath("$.expectedEffect").value(nullValue()))
                .andExpect(jsonPath("$.changesData").value(false))
                .andExpect(jsonPath("$.runningVerificationId").value(nullValue()))
                .andExpect(jsonPath("$.history[*].newStatus").value(contains("UNVERIFIED", "VERIFIED")))
                .andExpect(jsonPath("$.history[0].oldStatus").value(nullValue()))
                .andExpect(jsonPath("$.history[1].oldStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.history[1].changedBy").value(nullValue()));
    }

    @Test
    void ormSuggestionShowsTheChangeAndItsRunningVerification() throws Exception {
        mvc.perform(detail(ormSuggestion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change").value("@BatchSize(size = 20) on Pet.visits"))
                .andExpect(jsonPath("$.diff").value("+@BatchSize(size = 20)\n"
                        + "-select v.id from visits v where v.pet_id = ?\n"
                        + "+select v.id from visits v where v.pet_id = any(?)\n"
                        + "+CREATE INDEX visits_pet_id_idx ON visits (pet_id);"))
                .andExpect(jsonPath("$.runningVerificationId").value(queuedVerification));
    }

    @Test
    void rewriteOfAWriteStatementCannotBeVerified() throws Exception {
        mvc.perform(detail(rewriteSuggestion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change").value("update owners set city = ? where id = any(?)"))
                .andExpect(jsonPath("$.diff").value("-update owners set city = ? where id = ?\n"
                        + "+update owners set city = ? where id = any(?)"))
                .andExpect(jsonPath("$.expectedEffect").value("One statement instead of one per row"))
                .andExpect(jsonPath("$.changesData").value(true));
    }

    @Test
    void unknownSuggestionIsNotFound() throws Exception {
        mvc.perform(detail(Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void listAndDetailStatementCountsDoNotGrowWithTheRows() throws Exception {
        Project small = FIXTURES.project("DONE");
        long smallProblem = FIXTURES.problem(small, "FULL_SCAN", "select 1", 1, 0.1);
        long one = FIXTURES.indexSuggestion(small, smallProblem, "One");
        FIXTURES.finishedVerification(small, one, "IMPROVES", 0.5);
        Project large = FIXTURES.project("DONE");
        long largeProblem = FIXTURES.problem(large, "FULL_SCAN", "select 1", 1, 0.1);
        for (int i = 0; i < 50; i++) {
            long suggestion = i % 2 == 0 ? FIXTURES.indexSuggestion(large, largeProblem, "Index " + i)
                    : FIXTURES.ormSuggestion(large, largeProblem, "Fix " + i);
            FIXTURES.finishedVerification(large, suggestion, "NEUTRAL", 1.0);
        }

        assertStatementCount(mvc, statements, list(small.id()), LIST_STATEMENTS)
                .andExpect(jsonPath("$.items", hasSize(1)));
        long smallCount = statements.count();
        assertStatementCount(mvc, statements, list(large.id()), LIST_STATEMENTS)
                .andExpect(jsonPath("$.items", hasSize(50)));
        assertThat(statements.count()).isEqualTo(smallCount);
        assertStatementCount(mvc, statements, list(large.id()).param("verdict", "NEUTRAL"), LIST_STATEMENTS)
                .andExpect(jsonPath("$.items", hasSize(50)));

        assertStatementCount(mvc, statements, detail(one), DETAIL_STATEMENTS).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- decisions

    @Test
    void techLeadAcceptsAnImprovingSuggestionAndTheHistoryNamesThemAndTheReason() throws Exception {
        Project p = FIXTURES.project("DONE");
        long problem = FIXTURES.problem(p, "FULL_SCAN", "select 1", 1, 0.1);
        long suggestion = FIXTURES.indexSuggestion(p, problem, "Index");
        FIXTURES.finishedVerification(p, suggestion, "IMPROVES", 0.5);

        mvc.perform(decide(suggestion, leadId, decision("ACCEPT", "  Clear win on the owners page  ", "VERIFIED")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(suggestion))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.history", hasSize(3)))
                .andExpect(jsonPath("$.history[2].oldStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.history[2].newStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.history[2].changedBy").value("L. L."))
                .andExpect(jsonPath("$.history[2].reason").value("Clear win on the owners page"));
        assertThat(FIXTURES.status(suggestion)).isEqualTo("ACCEPTED");
        Map<String, Object> history = FIXTURES.jdbc().queryForMap("SELECT changed_by_user_id, reason FROM "
                + "recommendation_status_history WHERE recommendation_id = ? AND new_status = 'ACCEPTED'", suggestion);
        assertThat(history).containsEntry("changed_by_user_id", leadId)
                .containsEntry("reason", "Clear win on the owners page");

        // reopen an accepted suggestion: tested again, without a reason
        mvc.perform(decide(suggestion, leadId, decision("REOPEN", null, "ACCEPTED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.history[3].reason").value(nullValue()));
    }

    @Test
    void rejectNeedsAReasonOfTenCharactersAndReopenGoesBackToNotTested() throws Exception {
        Project p = FIXTURES.project("DONE");
        long problem = FIXTURES.problem(p, "FULL_SCAN", "select 1", 1, 0.1);
        long suggestion = FIXTURES.indexSuggestion(p, problem, "Index");

        mvc.perform(decide(suggestion, leadId, decision("REJECT", null, "UNVERIFIED")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(decide(suggestion, leadId, decision("REJECT", "too short", "UNVERIFIED")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_SHORT"));
        mvc.perform(decide(suggestion, leadId, decision("REJECT", "x".repeat(501), "UNVERIFIED")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"));
        assertThat(FIXTURES.status(suggestion)).isEqualTo("UNVERIFIED");

        mvc.perform(decide(suggestion, leadId, decision("REJECT", "The table is tiny, no index needed", "UNVERIFIED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(decide(suggestion, leadId, decision("REOPEN", null, "REJECTED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNVERIFIED"));
    }

    /**
     * Boundary values of the reject reason (contract: at most 500 characters, REJECT needs at least 10 after
     * trimming; V-10, V-11): 9 characters padded with spaces is too short, exactly 10 and exactly 500 are accepted.
     */
    @Test
    void rejectReasonBoundariesCountTheTrimmedText() throws Exception {
        Project p = FIXTURES.project("DONE");
        long ten = FIXTURES.indexSuggestion(p, FIXTURES.problem(p, "FULL_SCAN", "select 1", 1, 0.1), "Index ten");
        long fiveHundred = FIXTURES.indexSuggestion(p, FIXTURES.problem(p, "FULL_SCAN", "select 2", 1, 0.1),
                "Index five hundred");

        mvc.perform(decide(ten, leadId, decision("REJECT", "   " + "n".repeat(9) + "   ", "UNVERIFIED")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_SHORT"));
        assertThat(FIXTURES.status(ten)).isEqualTo("UNVERIFIED");

        mvc.perform(decide(ten, leadId, decision("REJECT", "t".repeat(10), "UNVERIFIED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(decide(fiveHundred, leadId, decision("REJECT", "f".repeat(500), "UNVERIFIED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void acceptNeedsTheVerdictImprovesOfTheLatestFinishedVerification() throws Exception {
        Project p = FIXTURES.project("DONE");
        long problem = FIXTURES.problem(p, "FULL_SCAN", "select 1", 1, 0.1);
        long suggestion = FIXTURES.indexSuggestion(p, problem, "Index");
        FIXTURES.finishedVerification(p, suggestion, "IMPROVES", 0.5);
        FIXTURES.finishedVerification(p, suggestion, "NEUTRAL", 1.0);

        mvc.perform(decide(suggestion, leadId, decision("ACCEPT", null, "VERIFIED")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(FIXTURES.status(suggestion)).isEqualTo("VERIFIED");
    }

    @Test
    void staleExpectedStatusIsADecisionConflictWithWhoAndWhen() throws Exception {
        Project p = FIXTURES.project("DONE");
        long problem = FIXTURES.problem(p, "FULL_SCAN", "select 1", 1, 0.1);
        long suggestion = FIXTURES.indexSuggestion(p, problem, "Index");
        FIXTURES.finishedVerification(p, suggestion, "IMPROVES", 0.5);
        mvc.perform(decide(suggestion, leadId, decision("ACCEPT", null, "VERIFIED"))).andExpect(status().isOk());
        long otherLead = FIXTURES.user("Oleg Other", "TECH_LEAD");

        mvc.perform(decide(suggestion, otherLead, decision("REJECT", "Not worth the write cost", "VERIFIED")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("DECISION_CONFLICT"))
                .andExpect(jsonPath("$.currentStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.decidedBy").value("L. L."))
                .andExpect(jsonPath("$.decidedAt").isString());
        assertThat(FIXTURES.status(suggestion)).isEqualTo("ACCEPTED");
    }

    /** A transition the database refuses (trigger {@code recommendation_status_check}) is a 409, never a 500. */
    @Test
    void transitionsTheDatabaseRefusesAreConflictsNotServerErrors() throws Exception {
        Project p = FIXTURES.project("DONE");
        long problem = FIXTURES.problem(p, "FULL_SCAN", "select 1", 1, 0.1);
        long suggestion = FIXTURES.indexSuggestion(p, problem, "Index");
        FIXTURES.finishedVerification(p, suggestion, "IMPROVES", 0.5);
        mvc.perform(decide(suggestion, leadId, decision("ACCEPT", null, "VERIFIED"))).andExpect(status().isOk());

        // ACCEPTED -> REJECTED is not in recommendation_status_transition
        mvc.perform(decide(suggestion, leadId, decision("REJECT", "Changed my mind after all", "ACCEPTED")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_CONFLICT"))
                .andExpect(jsonPath("$.currentStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.decidedBy").value("L. L."));
        // VERIFIED -> UNVERIFIED is not allowed either; REOPEN of a suggestion that was never decided
        long verified = FIXTURES.indexSuggestion(p, problem, "Other index");
        FIXTURES.finishedVerification(p, verified, "NEUTRAL", 1.0);
        mvc.perform(decide(verified, leadId, decision("REOPEN", null, "VERIFIED")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentStatus").value("VERIFIED"));
        // nothing to reopen: the status would not change
        long untested = FIXTURES.indexSuggestion(p, problem, "Third index");
        mvc.perform(decide(untested, leadId, decision("REOPEN", null, "UNVERIFIED")))
                .andExpect(status().isConflict());
        assertThat(FIXTURES.status(suggestion)).isEqualTo("ACCEPTED");
        assertThat(FIXTURES.status(verified)).isEqualTo("VERIFIED");
    }

    @ParameterizedTest
    @EnumSource(value = PlatformRole.class, names = "TECH_LEAD", mode = EnumSource.Mode.EXCLUDE)
    void onlyATechLeadDecides(PlatformRole role) throws Exception {
        mvc.perform(post("/api/v1/suggestions/{suggestionId}/decision", indexSuggestion)
                        .with(SignedIn.as(viewerId, role)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decision("ACCEPT", null, "VERIFIED")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(FIXTURES.status(indexSuggestion)).isEqualTo("VERIFIED");
    }

    @Test
    void decisionNeedsCsrfSignInAKnownSuggestionAndAValidBody() throws Exception {
        mvc.perform(post("/api/v1/suggestions/{suggestionId}/decision", indexSuggestion)
                        .with(SignedIn.as(leadId, PlatformRole.TECH_LEAD))
                        .contentType(MediaType.APPLICATION_JSON).content(decision("ACCEPT", null, "VERIFIED")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/suggestions/{suggestionId}/decision", indexSuggestion).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).content(decision("ACCEPT", null, "VERIFIED")))
                .andExpect(status().isUnauthorized());
        mvc.perform(decide(Long.MAX_VALUE, leadId, decision("ACCEPT", null, "VERIFIED")))
                .andExpect(status().isNotFound());
        mvc.perform(decide(indexSuggestion, leadId, "{\"decision\":\"ACCEPT\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("expectedStatus"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(decide(indexSuggestion, leadId, "{\"decision\":\"MAYBE\",\"expectedStatus\":\"VERIFIED\"}"))
                .andExpect(status().isUnprocessableContent());
        assertThat(FIXTURES.status(indexSuggestion)).isEqualTo("VERIFIED");
    }
}
