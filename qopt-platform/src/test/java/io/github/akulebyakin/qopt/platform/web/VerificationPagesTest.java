package io.github.akulebyakin.qopt.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;

import org.hamcrest.Matcher;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Pages of issue #61 (SCR-07 to SCR-11) on an in-memory verification service: validation, roles, lifecycle rules
 * checked on the server, the four verdicts and the progress states.
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class, VerificationPagesTest.Fake.class})
class VerificationPagesTest {

    @TestConfiguration
    static class Fake {
        @Bean
        InMemoryVerificationService verificationService() {
            return new InMemoryVerificationService();
        }
    }

    static final String VERIFY = "/projects/7/suggestions/31/verify";
    static final String DECIDE = "/projects/7/suggestions/31/decision";

    @Autowired
    MockMvc mvc;

    @Autowired
    InMemoryVerificationService service;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    SnapshotService snapshotService;

    @MockitoBean
    UserAdminService userAdminService;

    @MockitoBean
    AnalysisService analysisService;

    @MockitoBean
    AnalysisRepository analysisRepository;

    @MockitoBean
    ProblemBrowser problemBrowser;

    @BeforeEach
    void data() {
        service.reset();
        service.addSuggestion(31, "UNVERIFIED", false);
        service.snapshots.add(new VerificationService.Snapshot(5, "petclinic-copy.dump", 858_993_459, "18.0",
                Instant.parse("2026-10-29T08:00:00Z")));
    }

    private static PlatformUser as(String role) {
        return new PlatformUser(4, "someone@example.org", "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)), "Dana Developer");
    }

    private ResultActions run(MockHttpServletRequestBuilder request, String role) throws Exception {
        return mvc.perform(request.with(user(as(role))).with(csrf()));
    }

    private static Matcher<String> has(String text) {
        return Matchers.containsString(text);
    }

    // ---- SCR-07 ----

    @Test
    void verifyFormHasTheThreeInputsTheStepsAndTheSafetyNote() throws Exception {
        run(get(VERIFY), "DEVELOPER")
                .andExpect(status().isOk())
                .andExpect(content().string(has("Recorded requests of GET /owners - 1,840 requests, values hidden")))
                .andExpect(content().string(has("petclinic-copy.dump")))
                .andExpect(content().string(has("value=\"10\"")))
                .andExpect(content().string(has("More runs give a more certain result but take longer.")))
                .andExpect(content().string(has("Run the workload <span data-runs-echo>10</span> times without the change")))
                .andExpect(content().string(has("The production database is not touched.")))
                .andExpect(content().string(has("Start verification")));
    }

    @Test
    void invalidRunsShowV08OrV07AndStartNothing() throws Exception {
        for (String runs : List.of("9", "51", "ten")) {
            run(post(VERIFY).param("runs", runs).param("snapshotId", "5"), "DEVELOPER")
                    .andExpect(status().isBadRequest())
                    .andExpect(content().string(has("Enter a whole number from 10 to 50.")));
        }
        run(post(VERIFY).param("runs", "").param("snapshotId", "5"), "DEVELOPER")
                .andExpect(status().isBadRequest())
                .andExpect(content().string(has("Enter the number of runs.")));
        assertThat(service.started).isZero();
    }

    @Test
    void validStartQueuesAndOpensProgress() throws Exception {
        run(post(VERIFY).param("runs", "20").param("snapshotId", "5"), "DEVELOPER")
                .andExpect(redirectedUrl("/projects/7/verifications/100"));
        assertThat(service.started).isEqualTo(1);
    }

    @Test
    void secondStartWhileOneIsActiveShowsErr06() throws Exception {
        run(post(VERIFY).param("runs", "10").param("snapshotId", "5"), "DEVELOPER");
        run(post(VERIFY).param("runs", "10").param("snapshotId", "5"), "TECH_LEAD")
                .andExpect(status().isConflict())
                .andExpect(content().string(has("This suggestion is already being verified.")))
                .andExpect(content().string(has("href=\"/projects/7/verifications/100\"")));
        assertThat(service.started).isEqualTo(1);
    }

    @Test
    void missingCopyWorkloadOrPermissionAreExplained() throws Exception {
        run(post(VERIFY).param("runs", "10"), "DEVELOPER")
                .andExpect(content().string(has("Select a database copy.")));
        service.workload = 0;
        run(post(VERIFY).param("runs", "10").param("snapshotId", "5"), "DEVELOPER")
                .andExpect(content().string(has("No recorded requests contain this query")));
        service.snapshots.clear();
        run(get(VERIFY), "DEVELOPER").andExpect(content().string(has("This project has no database copy")));
        run(get(VERIFY), "ADMINISTRATOR").andExpect(content().string(has("You do not have permission to start a verification.")));
        run(post(VERIFY).param("runs", "10").param("snapshotId", "5"), "ADMINISTRATOR").andExpect(status().isForbidden());
        assertThat(service.started).isZero();
    }

    @Test
    void dataChangingSuggestionCannotBeStarted() throws Exception {
        service.addSuggestion(31, "UNVERIFIED", true);
        run(get(VERIFY), "DEVELOPER").andExpect(content().string(has("Verification covers read queries in this release.")));
        run(post(VERIFY).param("runs", "10").param("snapshotId", "5"), "DEVELOPER").andExpect(status().isBadRequest());
        assertThat(service.started).isZero();
    }

    // ---- SCR-08 ----

    @Test
    void progressStates() throws Exception {
        service.put(100, 31, "QUEUED", null, null);
        run(get("/projects/7/verifications/100"), "DEVELOPER")
                .andExpect(content().string(has("Waiting for a free worker. 1 verification ahead.")))
                .andExpect(content().string(has("hx-trigger=\"every 5s\"")))
                .andExpect(content().string(has("You can leave this page.")))
                .andExpect(content().string(Matchers.not(has("Cancel verification"))));
        service.put(100, 31, "FAILED", "the database copy could not be started", null);
        run(get("/projects/7/verifications/100"), "DEVELOPER")
                .andExpect(content().string(has("The verification stopped: the database copy could not be started. The production database was not touched.")))
                .andExpect(content().string(has("href=\"/projects/7/suggestions/31/verify?runs=10\"")))
                .andExpect(content().string(Matchers.not(has("every 5s"))));
        service.put(100, 31, "REFUSED", "the database copy is no longer available", null);
        run(get("/projects/7/verifications/100"), "DEVELOPER")
                .andExpect(content().string(has("The verification did not start: the database copy is no longer available.")));
    }

    @Test
    void pollingAFinishedVerificationRedirectsToTheResult() throws Exception {
        service.put(100, 31, "RUNNING", null, null);
        mvc.perform(get("/projects/7/verifications/100").with(user(as("DEVELOPER")))
                        .header("HX-Request", "true").header("HX-Target", "progress"))
                .andExpect(content().string(Matchers.startsWith("<section id=\"progress\"")));
        service.put(100, 31, "DONE", null, new VerificationService.Verdict("IMPROVES", 0.22, 0.21, 0.23, 0.03));
        mvc.perform(get("/projects/7/verifications/100").with(user(as("DEVELOPER")))
                        .header("HX-Request", "true").header("HX-Target", "progress"))
                .andExpect(header().string("HX-Redirect", "/projects/7/verifications/100?finished=1"));
        run(get("/projects/7/verifications/100?finished=1"), "DEVELOPER")
                .andExpect(content().string(has("Verification finished. Verdict: Improves.")));
    }

    // ---- SCR-09 ----

    private void done(String verdict, double ratio, double lo, double hi, double cv) {
        service.setStatus(31, "VERIFIED");
        service.put(100, 31, "DONE", null, new VerificationService.Verdict(verdict, ratio, lo, hi, cv));
    }

    @Test
    void improvesTechLeadView() throws Exception {
        done("IMPROVES", 0.22, 0.21, 0.23, 0.03);
        run(get("/projects/7/verifications/100"), "TECH_LEAD")
                .andExpect(content().string(has("<span>Improves</span>")))
                .andExpect(content().string(has("chip chip-success")))
                .andExpect(content().string(has("#check")))
                .andExpect(content().string(has("The change makes the query faster, and the measurements are consistent enough to be sure.")))
                .andExpect(content().string(has("4.5x faster")))
                .andExpect(content().string(has("21 → 8")))
                .andExpect(content().string(has("95% range <strong>0.21 to 0.23</strong>")))
                .andExpect(content().string(has("Baseline variation 3% (limit 10%)")))
                .andExpect(content().string(has("data-dialog-open=\"accept-dialog\">Accept</button>")))
                .andExpect(content().string(has("Measured runs")))
                .andExpect(content().string(has("Conditions of the run")));
    }

    @Test
    void neutralVerdict() throws Exception {
        done("NEUTRAL", 0.99, 0.96, 1.02, 0.03);
        run(get("/projects/7/verifications/100"), "TECH_LEAD")
                .andExpect(content().string(has("<span>No meaningful effect</span>")))
                .andExpect(content().string(has("#equal")))
                .andExpect(content().string(has("The change does not make a noticeable difference: less than 5% faster or slower.")))
                .andExpect(content().string(has("Try another suggestion")))
                .andExpect(content().string(has("Only suggestions with the verdict")));
    }

    @Test
    void degradesVerdict() throws Exception {
        done("DEGRADES", 1.4, 1.3, 1.5, 0.03);
        run(get("/projects/7/verifications/100"), "TECH_LEAD")
                .andExpect(content().string(has("<span>Makes it worse</span>")))
                .andExpect(content().string(has("chip chip-danger")))
                .andExpect(content().string(has("#arrow-up")))
                .andExpect(content().string(has("The change makes the query slower. Do not apply it.")))
                .andExpect(content().string(has("data-dialog-open=\"reject-dialog\">Reject</button>")));
    }

    @Test
    void inconclusiveVerdictHasTwoSentences() throws Exception {
        done("INCONCLUSIVE", 0.9, 0.7, 1.1, 0.25);
        run(get("/projects/7/verifications/100"), "DEVELOPER")
                .andExpect(content().string(has("<span>Inconclusive</span>")))
                .andExpect(content().string(has("#circle-help")))
                .andExpect(content().string(has("The measurements varied too much to decide.")))
                .andExpect(content().string(has("Verify again with more runs")))
                .andExpect(content().string(has("href=\"/projects/7/suggestions/31/verify?runs=20\"")))
                // a developer sees status and history, not the decision buttons
                .andExpect(content().string(Matchers.not(has("data-dialog-open=\"reject-dialog\""))));
        done("INCONCLUSIVE", 0.9, 0.7, 1.1, 0.04);
        run(get("/projects/7/verifications/100"), "DEVELOPER")
                .andExpect(content().string(has("The result is not certain enough to decide.")));
    }

    @Test
    void nonTechLeadCannotDecide() throws Exception {
        done("IMPROVES", 0.22, 0.21, 0.23, 0.03);
        for (String role : List.of("DEVELOPER", "DBA", "ADMINISTRATOR")) {
            run(post(DECIDE).param("action", "accept").param("expectedStatus", "VERIFIED").param("verificationId", "100"), role)
                    .andExpect(status().isForbidden());
        }
        assertThat(service.suggestions.get(31L).status()).isEqualTo("VERIFIED");
    }

    @Test
    void acceptIsRefusedUnlessTheVerdictImproves() throws Exception {
        done("NEUTRAL", 0.99, 0.96, 1.02, 0.03);
        run(post(DECIDE).param("action", "accept").param("expectedStatus", "VERIFIED").param("verificationId", "100"), "TECH_LEAD")
                .andExpect(redirectedUrl("/projects/7/verifications/100"))
                .andExpect(flash().attribute("decisionError", "Only suggestions with the verdict \"Improves\" can be accepted."));
        assertThat(service.suggestions.get(31L).status()).isEqualTo("VERIFIED");
    }

    @Test
    void acceptWithImprovesSucceeds() throws Exception {
        done("IMPROVES", 0.22, 0.21, 0.23, 0.03);
        run(post(DECIDE).param("action", "accept").param("expectedStatus", "VERIFIED").param("verificationId", "100")
                .param("reason", "Ship with the next release"), "TECH_LEAD")
                .andExpect(flash().attribute("toast", "Suggestion accepted. Apply the change in your code or a migration."));
        assertThat(service.suggestions.get(31L).status()).isEqualTo("ACCEPTED");
    }

    @Test
    void rejectNeedsAReasonOf10To500Characters() throws Exception {
        done("DEGRADES", 1.4, 1.3, 1.5, 0.03);
        run(post(DECIDE).param("action", "reject").param("expectedStatus", "VERIFIED").param("verificationId", "100")
                .param("reason", "too slow"), "TECH_LEAD")
                .andExpect(flash().attribute("dialog", "reject"))
                .andExpect(flash().attribute("dialogError", "Write why you reject this suggestion (at least 10 characters). The team will see it."));
        run(post(DECIDE).param("action", "reject").param("expectedStatus", "VERIFIED").param("verificationId", "100")
                .param("reason", "x".repeat(501)), "TECH_LEAD")
                .andExpect(flash().attribute("dialogError", "Use at most 500 characters. Now: 501."));
        assertThat(service.suggestions.get(31L).status()).isEqualTo("VERIFIED");
        run(post(DECIDE).param("action", "reject").param("expectedStatus", "VERIFIED").param("verificationId", "100")
                .param("reason", "Makes the owner search slower"), "TECH_LEAD")
                .andExpect(flash().attribute("toast", "Suggestion rejected. The reason is saved in the history."));
        assertThat(service.suggestions.get(31L).status()).isEqualTo("REJECTED");
    }

    @Test
    void rejectDialogReopensWithTheErrorAndTheText() throws Exception {
        done("DEGRADES", 1.4, 1.3, 1.5, 0.03);
        mvc.perform(get("/projects/7/verifications/100").with(user(as("TECH_LEAD")))
                        .flashAttr("dialog", "reject").flashAttr("dialogError",
                                "Write why you reject this suggestion (at least 10 characters). The team will see it.")
                        .flashAttr("reason", "too slow"))
                .andExpect(content().string(has("id=\"reject-dialog\" class=\"dialog\" aria-labelledby=\"reject-title\" data-open-on-load=\"true\"")))
                .andExpect(content().string(has(">too slow</textarea>")));
    }

    @Test
    void concurrentDecisionShowsErr09AndOverwritesNothing() throws Exception {
        done("IMPROVES", 0.22, 0.21, 0.23, 0.03);
        service.setStatus(31, "ACCEPTED");
        run(post(DECIDE).param("action", "reject").param("expectedStatus", "VERIFIED").param("verificationId", "100")
                .param("reason", "Makes the owner search slower"), "TECH_LEAD")
                .andExpect(flash().attribute("decisionError", Matchers.startsWith("This suggestion was already accepted by T. L. at ")));
        assertThat(service.suggestions.get(31L).status()).isEqualTo("ACCEPTED");
    }

    @Test
    void reopenOfferedAfterADecision() throws Exception {
        done("IMPROVES", 0.22, 0.21, 0.23, 0.03);
        service.setStatus(31, "ACCEPTED");
        run(get("/projects/7/verifications/100"), "TECH_LEAD")
                .andExpect(content().string(has("Reopen decision")))
                .andExpect(content().string(has("Reopen the decision?")));
        run(post(DECIDE).param("action", "reopen").param("expectedStatus", "ACCEPTED").param("verificationId", "100"), "TECH_LEAD");
        assertThat(service.suggestions.get(31L).status()).isEqualTo("VERIFIED");
    }

    @Test
    void detailsStateComesFromTheAddress() throws Exception {
        done("IMPROVES", 0.22, 0.21, 0.23, 0.03);
        run(get("/projects/7/verifications/100?open=runs,plans,bogus"), "DEVELOPER")
                .andExpect(content().string(has("<details data-detail=\"runs\" open=\"open\">")))
                .andExpect(content().string(has("<details data-detail=\"plans\" open=\"open\">")))
                .andExpect(content().string(has("<details data-detail=\"conditions\">")));
    }

    // ---- SCR-10, SCR-11 ----

    @Test
    void listsAndTheirEmptyStates() throws Exception {
        run(get("/projects/7/suggestions"), "DEVELOPER")
                .andExpect(content().string(has("Load visits in batches")))
                .andExpect(content().string(has("<span>Not tested</span>")));
        run(get("/projects/7/verifications"), "DEVELOPER")
                .andExpect(content().string(has("No verifications yet. Start one from a suggestion.")));
        service.put(100, 31, "RUNNING", null, null);
        run(get("/projects/7/verifications"), "DEVELOPER")
                .andExpect(content().string(has("<span>Running</span>")))
                .andExpect(content().string(has("D. K.")));
        service.suggestions.clear();
        run(get("/projects/7/suggestions"), "DEVELOPER")
                .andExpect(content().string(has("No suggestions yet. Suggestions appear when problems are found.")));
    }
}
