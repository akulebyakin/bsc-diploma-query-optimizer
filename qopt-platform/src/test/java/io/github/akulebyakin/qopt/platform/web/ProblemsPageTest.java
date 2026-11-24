package io.github.akulebyakin.qopt.platform.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisRun;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.analysis.StatementRow;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;

import org.hamcrest.Matcher;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SCR-05 Problems and SCR-06 Problem details (issue #60): states, filters, sort, roles and htmx fragments. */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class})
class ProblemsPageTest {

    static final String BASE = "/projects/7/problems";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ProblemBrowser problems;

    @MockitoBean
    AnalysisRepository analysis;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    SnapshotService snapshotService;

    @MockitoBean
    UserAdminService userAdminService;

    @MockitoBean
    VerificationService verificationService;

    @MockitoBean
    AnalysisService analysisService;

    static final ProblemBrowser.Row VISITS = new ProblemBrowser.Row(11, "N_PLUS_ONE", "OPEN", "GET /owners",
            "select v.id from visits v where v.pet_id = ?", 1840, 0.62,
            new StatementRow.Location("org.example.OwnerController", "processFindForm", 92), "visits", 14, 0, 0, null);
    static final ProblemBrowser.Row OWNERS = new ProblemBrowser.Row(12, "FULL_SCAN", "OPEN", "GET /owners",
            "select o.id from owners o where o.last_name like ?", 1840, 0.31,
            new StatementRow.Location("org.example.OwnerRepository", "findByLastNameStartingWith", null), "owners", 0,
            100010, 500, "(o.last_name ~~ 'a%'::text)");

    private static PlatformUser withRole(String role) {
        return new PlatformUser(2, "someone@example.org", "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)), "Dana Developer");
    }

    private static AnalysisRun run(String fullScanStatus) {
        return new AnalysisRun(1L, 7, Instant.parse("2026-11-23T10:00:00Z"), Instant.parse("2026-11-23T10:00:04Z"),
                65, 3, 10, 10000, fullScanStatus, null, 5, 0, 1, 2, 3);
    }

    private ResultActions page(String url, String role) throws Exception {
        return mvc.perform(get(url).with(user(withRole(role))));
    }

    private static Matcher<String> has(String text) {
        return Matchers.containsString(text);
    }

    @BeforeEach
    void project() {
        when(analysis.projectExists(7)).thenReturn(true);
        when(analysis.latestRun(7)).thenReturn(Optional.of(run("DONE")));
        when(problems.endpoints(7)).thenReturn(List.of("GET /owners", "GET /owners/{ownerId}"));
        when(problems.hasStatements(7)).thenReturn(true);
    }

    @Test
    void filledListShowsTheColumnsOfSpecification55() throws Exception {
        when(problems.list(eq(7L), any())).thenReturn(List.of(VISITS, OWNERS));
        page(BASE, "DEVELOPER")
                .andExpect(status().isOk())
                .andExpect(content().string(has("<title>Problems - Query Optimizer</title>")))
                .andExpect(content().string(has("Found in queries collected in the last 24 hours")))
                .andExpect(content().string(has("Repeated queries on visits")))
                .andExpect(content().string(has("14 repeated queries per request")))
                .andExpect(content().string(has("Full scan of owners")))
                .andExpect(content().string(has("about 100,010 rows read")))
                .andExpect(content().string(has("OwnerController.processFindForm()")))
                .andExpect(content().string(has("1,840")))
                .andExpect(content().string(has("62%")))
                .andExpect(content().string(has("<span>N+1</span>")))
                .andExpect(content().string(has("<span>Full table scan</span>")))
                .andExpect(content().string(Matchers.matchesPattern("(?s).*<th scope=\"col\" aria-sort=\"descending\">"
                        + "\\s*<a class=\"sort\" href=\"/projects/7/problems\".*Share of time.*")))
                .andExpect(content().string(Matchers.not(has("Clear filters"))));
        verify(problems).list(7, new ProblemBrowser.Filter(null, null, "OPEN", 1, ProblemBrowser.Sort.SHARE));
    }

    @Test
    void filtersAndSortAreReadFromTheAddress() throws Exception {
        when(problems.list(eq(7L), any())).thenReturn(List.of(OWNERS));
        page(BASE + "?endpoint=GET /owners&type=FULL_SCAN&status=all&period=7d&sort=calls", "DEVELOPER")
                .andExpect(content().string(has("Found in queries collected in the last 7 days")))
                .andExpect(content().string(has("Clear filters")))
                .andExpect(content().string(has("<option value=\"GET /owners\" selected=\"selected\">")))
                .andExpect(content().string(Matchers.matchesPattern("(?s).*<th scope=\"col\" class=\"num\" aria-sort=\"descending\">.*Calls.*")));
        verify(problems).list(7, new ProblemBrowser.Filter("GET /owners", "FULL_SCAN", null, 7, ProblemBrowser.Sort.CALLS));
    }

    @Test
    void unknownFilterValuesFallBackToDefaults() throws Exception {
        when(problems.list(eq(7L), any())).thenReturn(List.of(VISITS));
        page(BASE + "?type=LOCKING&status=x&period=1y&sort=x", "DEVELOPER").andExpect(status().isOk());
        verify(problems).list(7, new ProblemBrowser.Filter(null, null, "OPEN", 1, ProblemBrowser.Sort.SHARE));
    }

    @Test
    void htmxFilterChangeGetsOnlyTheWorkspace() throws Exception {
        when(problems.list(eq(7L), any())).thenReturn(List.of(VISITS));
        mvc.perform(get(BASE + "?type=N_PLUS_ONE").with(user(withRole("DEVELOPER")))
                        .header("HX-Request", "true").header("HX-Target", "problem-workspace"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.startsWith("<div id=\"problem-workspace\"")))
                .andExpect(content().string(has("hx-swap-oob=\"true\"")))
                .andExpect(content().string(Matchers.not(has("<html"))));
    }

    @Test
    void emptyStatesE03E04E05() throws Exception {
        when(problems.list(eq(7L), any())).thenReturn(List.of());
        when(problems.hasStatements(7)).thenReturn(false);
        page(BASE, "DEVELOPER").andExpect(content().string(has("No queries collected yet. Connect your application to start.")));
        when(problems.hasStatements(7)).thenReturn(true);
        page(BASE + "?type=FULL_SCAN", "DEVELOPER")
                .andExpect(content().string(has("No problems match these filters.")))
                .andExpect(content().string(has("data-empty=\"E-04\"")));
        page(BASE, "DEVELOPER").andExpect(content().string(has("No problems found in the queries of the selected period.")));
    }

    @Test
    void loadErrorShowsErr11WithTryAgainAndKeepsFilters() throws Exception {
        when(problems.list(eq(7L), any())).thenThrow(new DataAccessResourceFailureException("connection refused"));
        page(BASE + "?type=FULL_SCAN", "DEVELOPER")
                .andExpect(status().isOk())
                .andExpect(content().string(has("Could not load the problems. Check your connection and try again.")))
                .andExpect(content().string(has("href=\"/projects/7/problems?type=FULL_SCAN\"")))
                .andExpect(content().string(has("Try again")))
                .andExpect(content().string(Matchers.not(has("connection refused"))))
                .andExpect(content().string(has("<option value=\"FULL_SCAN\" selected=\"selected\">")));
    }

    @Test
    void databaseFailureDuringAFilterChangeShowsErr11InPlaceOfTheTable() throws Exception {
        when(analysis.projectExists(7)).thenThrow(new DataAccessResourceFailureException("connection refused"));
        mvc.perform(get(BASE + "?type=N_PLUS_ONE").with(user(withRole("DEVELOPER")))
                        .header("HX-Request", "true").header("HX-Target", "problem-workspace"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.startsWith("<div id=\"problem-workspace\"")))
                .andExpect(content().string(has("Could not load the problems.")))
                .andExpect(content().string(has("Try again")));
    }

    @Test
    void bannerI03WhenFullScansWereNotChecked() throws Exception {
        when(problems.list(eq(7L), any())).thenReturn(List.of(VISITS));
        when(analysis.latestRun(7)).thenReturn(Optional.of(run("SKIPPED")));
        page(BASE, "DEVELOPER").andExpect(content().string(has("Full table scans are not checked because this project has no database copy.")));
        when(analysis.latestRun(7)).thenReturn(Optional.of(run("DONE")));
        page(BASE, "DEVELOPER").andExpect(content().string(Matchers.not(has("Full table scans are not checked"))));
    }

    @Test
    void unknownProjectIsNotFound() throws Exception {
        page("/projects/99/problems", "DEVELOPER").andExpect(status().isNotFound());
        page("/projects/7/problems/404", "DEVELOPER").andExpect(status().isNotFound());
    }

    private void detailsOfVisits(List<ProblemBrowser.Suggestion> suggestions) {
        when(problems.list(eq(7L), any())).thenReturn(List.of(VISITS, OWNERS));
        when(problems.problem(7, 11)).thenReturn(Optional.of(VISITS));
        when(problems.requestStrip(7, 11)).thenReturn(new ProblemBrowser.RequestStrip(List.of(
                false, false, false, true, true, true, false, true, true, true, false, true, true)));
        when(problems.suggestions(7, 11)).thenReturn(suggestions);
    }

    static final ProblemBrowser.Suggestion BATCH = new ProblemBrowser.Suggestion(31, "N_PLUS_ONE_FIX", "UNVERIFIED",
            "Load visits in batches", "@BatchSize(size = 20) on Pet.visits", false, null, null);

    @Test
    void selectedProblemOpensTheDetailPane() throws Exception {
        detailsOfVisits(List.of(BATCH));
        page(BASE + "?selected=11", "DEVELOPER")
                .andExpect(content().string(has("class=\"detail-pane card\"")))
                .andExpect(content().string(has("problem-row is-selected")))
                .andExpect(content().string(has("aria-label=\"Close details\"")))
                .andExpect(content().string(has("aria-label=\"Open full page\"")))
                .andExpect(content().string(has("13 queries; queries 4-6, 8-10, 12-13 are the same repeated query")))
                .andExpect(content().string(has("Repeated query (<span>8</span>)")))
                .andExpect(content().string(has("Other (<span>5</span>)")))
                .andExpect(content().string(has("detection threshold")))
                .andExpect(content().string(has("data-copy=\"#sql-11\"")))
                .andExpect(content().string(has("org.example.OwnerController.processFindForm() line 92")))
                .andExpect(content().string(has("Load visits in batches")))
                .andExpect(content().string(has("Not tested")))
                .andExpect(content().string(has("href=\"/projects/7/suggestions/31/verify\"")))
                // with the pane open the place in code moves under the title and the status into the pane header
                .andExpect(content().string(Matchers.not(has("<th scope=\"col\">Place in code</th>"))));
    }

    @Test
    void verifyIsHiddenForAnAdministratorOnly() throws Exception {
        detailsOfVisits(List.of(BATCH));
        page(BASE + "/11", "ADMINISTRATOR").andExpect(content().string(Matchers.not(has("/suggestions/31/verify"))));
        page(BASE + "/11", "TECH_LEAD").andExpect(content().string(has("/suggestions/31/verify")));
        page(BASE + "/11", "DBA").andExpect(content().string(has("/suggestions/31/verify")));
    }

    @Test
    void dataChangingSuggestionHasVerifyDisabledWithI06() throws Exception {
        detailsOfVisits(List.of(new ProblemBrowser.Suggestion(32, "QUERY_REWRITE", "UNVERIFIED", "Update in one statement",
                "update visits set ...", true, null, null)));
        page(BASE + "/11", "DEVELOPER")
                .andExpect(content().string(has("disabled aria-describedby=\"i06-32\"")))
                .andExpect(content().string(has("Verification covers read queries in this release.")))
                .andExpect(content().string(Matchers.not(has("/suggestions/32/verify"))));
    }

    @Test
    void noSuggestionShowsI05() throws Exception {
        detailsOfVisits(List.of());
        page(BASE + "/11", "DEVELOPER").andExpect(content().string(has("No suggestion could be generated for this problem")));
    }

    @Test
    void testedSuggestionShowsTheVerdictAndOpenResult() throws Exception {
        detailsOfVisits(List.of(new ProblemBrowser.Suggestion(31, "N_PLUS_ONE_FIX", "VERIFIED", "Load visits in batches",
                null, false, 5L, "IMPROVES")));
        page(BASE + "/11", "DEVELOPER")
                .andExpect(content().string(has("<span>Improves</span>")))
                .andExpect(content().string(has("href=\"/projects/7/verifications/5\"")));
    }

    @Test
    void fullPageHasBreadcrumbBackToTheFilteredList() throws Exception {
        detailsOfVisits(List.of(BATCH));
        mvc.perform(get(BASE + "/11").param("back", "/projects/7/problems?type=N_PLUS_ONE").with(user(withRole("DEVELOPER"))))
                .andExpect(content().string(has("<title>Repeated queries on visits - ")))
                .andExpect(content().string(has("<h1>Repeated queries on visits</h1>")))
                .andExpect(content().string(has("<a href=\"/projects/7/problems?type=N_PLUS_ONE\">Problems</a>")));
        // an address outside the project's list is ignored
        page(BASE + "/11?back=https://example.org/", "DEVELOPER")
                .andExpect(content().string(has("<a href=\"/projects/7/problems\">Problems</a>")));
    }

    @Test
    void fullScanDetailsShowTheTableAndTheScanNode() throws Exception {
        when(problems.problem(7, 12)).thenReturn(Optional.of(OWNERS));
        when(problems.suggestions(anyLong(), anyLong())).thenReturn(List.of());
        page(BASE + "/12", "DEVELOPER")
                .andExpect(content().string(has("rows in the table (estimate)")))
                .andExpect(content().string(has("Show execution plan")))
                .andExpect(content().string(has("Seq Scan on owners  (rows=500)")))
                .andExpect(content().string(has("Filter: (o.last_name ~~ &#39;a%&#39;::text)")));
    }
}
