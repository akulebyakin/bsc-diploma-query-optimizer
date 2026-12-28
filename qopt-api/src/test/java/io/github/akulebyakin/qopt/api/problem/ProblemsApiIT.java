package io.github.akulebyakin.qopt.api.problem;

import static io.github.akulebyakin.qopt.api.testsupport.PageBounds.assertPageIsBounded;
import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Operations {@code listProblems} and {@code getProblem} end to end on the migrated database (step B9): filters,
 * search, sort, pages, evidence, embedded suggestions, refusals, and constant statement counts for 1 and 50 rows.
 */
class ProblemsApiIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    static final String VISITS_SQL = "select v.id, v.visit_date from visits v where v.pet_id = ?";
    static final String OWNERS_SQL = "select o.id from owners o where o.last_name like ?";

    // plus one for the activity series of the page (ADR 0062) and one for the membership (ADR 0073)
    static final int LIST_STATEMENTS = 6;
    // plus one for the further problems of the suggestions (ADR 0034), the trace measures (ADR 0065), the activity
    // series (ADR 0062) and the membership (ADR 0073)
    static final int DETAIL_STATEMENTS = 12;
    // the detail of a problem without own suggestions: the facts, the repeated queries, their findings, and the
    // suggestions of those with their tests and links in an own transaction (ADR 0081)
    static final int CHATTY_STATEMENTS = 15;

    static long userId;
    static Project project;
    static long visitsProblem;
    static long ownersProblem;
    static long oldProblem;
    static long goneProblem;

    @BeforeAll
    static void data() {
        userId = FIXTURES.user("Pavel Viewer", "DEVELOPER");
        project = FIXTURES.project("DONE");
        visitsProblem = FIXTURES.nPlusOneProblem(project, VISITS_SQL, 1840, 0.62, 14);
        ownersProblem = FIXTURES.fullScanProblem(project, OWNERS_SQL, "owners", 100010, 3000, 0.25);
        oldProblem = FIXTURES.problem(project, "FULL_SCAN", "select p.id from pets p where p.name = ?", 10, 0.05);
        FIXTURES.detectedDaysAgo(oldProblem, 3);
        goneProblem = FIXTURES.problem(project, "N_PLUS_ONE", "select s.id from specialties s where s.vet_id = ?",
                20, 0.10);
        FIXTURES.markNotDetected(goneProblem);
        FIXTURES.request(project, visitsProblem, false, true, true, false, true);
    }

    static RequestPostProcessor viewer() {
        return SignedIn.as(userId, PlatformRole.DEVELOPER);
    }

    static MockHttpServletRequestBuilder list(long projectId) {
        return get("/api/v1/projects/{projectId}/problems", projectId).with(viewer()).accept(MediaType.APPLICATION_JSON);
    }

    @Test
    void listsTheOpenProblemsOfTheLastDayByShareOfTime() throws Exception {
        mvc.perform(list(project.id()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) visitsProblem, (int) ownersProblem)))
                .andExpect(jsonPath("$.items[0].type").value("N_PLUS_ONE"))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"))
                .andExpect(jsonPath("$.items[0].title").value("Same query repeated: visits"))
                .andExpect(jsonPath("$.items[0].measure.value").value(14.0))
                .andExpect(jsonPath("$.items[0].measure.unit").value("TIMES"))
                .andExpect(jsonPath("$.items[0].summary").value("14 repeated queries per request"))
                .andExpect(jsonPath("$.items[0].endpoint").value(project.endpoint()))
                .andExpect(jsonPath("$.items[0].placeInCode").value("OwnerController.showOwner()"))
                .andExpect(jsonPath("$.items[0].calls").value(1840))
                .andExpect(jsonPath("$.items[0].shareOfTime").value(0.62))
                .andExpect(jsonPath("$.items[0].totalDurationMs").value(1840 * 2.5))
                .andExpect(jsonPath("$.items[1].title").value("Search without an index: owners by last_name"))
                .andExpect(jsonPath("$.items[1].measure.value").value(100010.0))
                .andExpect(jsonPath("$.items[1].measure.unit").value("ROWS"))
                .andExpect(jsonPath("$.items[1].summary").value("about 100,010 rows read"))
                .andExpect(jsonPath("$.hasQueries").value(true))
                .andExpect(jsonPath("$.fullScanSkipped").value(false))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(50))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.totalPages").value(1));
    }

    @Test
    void aProblemOfNoEndpointCountsItsQueryAtEveryEndpoint() throws Exception {
        Project own = FIXTURES.project("DONE");
        long eager = FIXTURES.problem(own, "EAGER_FETCH", VISITS_SQL, 3, 0.1);
        FIXTURES.jdbc().update("UPDATE problem SET endpoint_id = NULL WHERE id = ?", eager);
        FIXTURES.request(own, eager, false, true, true, true);

        mvc.perform(list(own.id()))
                .andExpect(jsonPath("$.items[0].id").value((int) eager))
                .andExpect(jsonPath("$.items[0].activity", hasItem(3)));
    }

    @Test
    void filtersByStatusPeriodTypeAndEndpoint() throws Exception {
        mvc.perform(list(project.id()).param("status", "ALL"))
                .andExpect(jsonPath("$.items", hasSize(3)));
        mvc.perform(list(project.id()).param("status", "NOT_DETECTED"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) goneProblem)))
                .andExpect(jsonPath("$.items[0].status").value("NOT_DETECTED"));
        mvc.perform(list(project.id()).param("period", "7d"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) visitsProblem, (int) ownersProblem,
                        (int) oldProblem)));
        mvc.perform(list(project.id()).param("type", "FULL_SCAN").param("period", "30d"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) ownersProblem, (int) oldProblem)));
        // a problem with a fix in the plan stays in the list of every period (ADR 0107)
        FIXTURES.jdbc().update("INSERT INTO fix_plan_item (project_id, problem_id) VALUES (?, ?)", project.id(),
                oldProblem);
        mvc.perform(list(project.id()).param("period", "24h"))
                .andExpect(jsonPath("$.items[*].id").value(hasItem((int) oldProblem)));
        FIXTURES.jdbc().update("DELETE FROM fix_plan_item WHERE problem_id = ?", oldProblem);
        mvc.perform(list(project.id()).param("endpoint", project.endpoint()))
                .andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(list(project.id()).param("endpoint", "GET /nowhere"))
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void searchesQueryTextEndpointAndPlaceInCodeLiterally() throws Exception {
        mvc.perform(list(project.id()).param("q", "VISIT_DATE"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) visitsProblem)));
        mvc.perform(list(project.id()).param("q", "ownercontroller"))
                .andExpect(jsonPath("$.items", hasSize(2)));
        // wildcards of LIKE are matched as characters
        mvc.perform(list(project.id()).param("q", "%"))
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(list(project.id()).param("q", "last_name"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) ownersProblem)));
    }

    @Test
    void sortsByCallsAndDirectionAndPages() throws Exception {
        mvc.perform(list(project.id()).param("sort", "calls"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) ownersProblem, (int) visitsProblem)));
        mvc.perform(list(project.id()).param("order", "asc"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) ownersProblem, (int) visitsProblem)));
        mvc.perform(list(project.id()).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) ownersProblem)))
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.size").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void aPageWhoseOffsetOverflowsIsAFieldError() throws Exception {
        assertPageIsBounded(mvc, () -> list(project.id()));
    }

    @Test
    void tellsWhenNothingWasCollectedAndWhenTheFullScanStepWasSkipped() throws Exception {
        Project empty = FIXTURES.project("SKIPPED");

        mvc.perform(list(empty.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.hasQueries").value(false))
                .andExpect(jsonPath("$.fullScanSkipped").value(true));
    }

    @Test
    void unknownProjectIsNotFound() throws Exception {
        mvc.perform(list(Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=0", "size=201", "page=-1", "period=1y", "status=OPENED", "sort=time",
        "order=up", "type=SLOW"})
    void wrongQueryParametersAreFieldErrors(String parameter) throws Exception {
        String[] nameAndValue = parameter.split("=");
        mvc.perform(list(project.id()).param(nameAndValue[0], nameAndValue[1]))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(nameAndValue[0]));
    }

    /** Valid boundary values of the paging parameters (contract: size 1 to 200, page from 0). */
    @ParameterizedTest
    @ValueSource(ints = {1, 200})
    void pageSizeAtTheLimitsIsAccepted(int size) throws Exception {
        mvc.perform(list(project.id()).param("size", Integer.toString(size)).param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(size))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.items.length()").value(Math.min(size, 2)));
    }

    @Test
    void guestsGetUnauthenticated() throws Exception {
        mvc.perform(get("/api/v1/projects/{projectId}/problems", project.id()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/problems/{problemId}", visitsProblem).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @EnumSource(PlatformRole.class)
    void everyRoleMayReadProblems(PlatformRole role) throws Exception {
        mvc.perform(get("/api/v1/problems/{problemId}", ownersProblem).with(SignedIn.as(userId, role)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/projects/{projectId}/problems", project.id()).with(SignedIn.as(userId, role)))
                .andExpect(status().isOk());
    }

    @Test
    void nPlusOneDetailShowsTheEvidenceAndTheSampleRequest() throws Exception {
        long suggestion = FIXTURES.ormSuggestion(project, visitsProblem, "Load visits in batches");

        mvc.perform(get("/api/v1/problems/{problemId}", visitsProblem).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(visitsProblem))
                .andExpect(jsonPath("$.projectId").value(project.id()))
                .andExpect(jsonPath("$.title").value("Same query repeated: visits"))
                .andExpect(jsonPath("$.query").value(VISITS_SQL))
                .andExpect(jsonPath("$.isReadQuery").value(true))
                .andExpect(jsonPath("$.callPath").value(contains("OwnerController.showOwner()")))
                .andExpect(jsonPath("$.nPlusOne.repeated").value(14))
                .andExpect(jsonPath("$.nPlusOne.queriesInRequest").value(5))
                .andExpect(jsonPath("$.nPlusOne.threshold").value(10))
                .andExpect(jsonPath("$.nPlusOne.affectedRequests").value(7))
                .andExpect(jsonPath("$.nPlusOne.sequence").value(contains(false, true, true, false, true)))
                .andExpect(jsonPath("$.fullScan").doesNotExist())
                .andExpect(jsonPath("$.noSuggestionReason").value(nullValue()))
                .andExpect(jsonPath("$.suggestions[*].id").value(contains((int) suggestion)))
                .andExpect(jsonPath("$.suggestions[0].kind").value("N_PLUS_ONE_FIX"))
                .andExpect(jsonPath("$.suggestions[0].problemTitle").value("Same query repeated: visits"))
                .andExpect(jsonPath("$.suggestions[0].change").value("@BatchSize(size = 20) on Pet.visits"))
                .andExpect(jsonPath("$.suggestions[0].history[0].newStatus").value("UNVERIFIED"));
    }

    @Test
    void fullScanDetailShowsTheTableAndTheEstimates() throws Exception {
        mvc.perform(get("/api/v1/problems/{problemId}", ownersProblem).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("FULL_SCAN"))
                .andExpect(jsonPath("$.fullScan.table").value("owners"))
                .andExpect(jsonPath("$.fullScan.tableRows").value(100010.0))
                .andExpect(jsonPath("$.fullScan.planRows").value(12.0))
                .andExpect(jsonPath("$.fullScan.filter").value("(last_name ~~ 'D%')"))
                .andExpect(jsonPath("$.fullScan.plan").doesNotExist())
                .andExpect(jsonPath("$.nPlusOne").doesNotExist())
                .andExpect(jsonPath("$.suggestions", hasSize(0)));
    }

    @Test
    void aFullScanWithoutSuggestionServesTheReasonOfItsDetection() throws Exception {
        // V21: the worker stores why it proposed no index; before, noSuggestionReason was always null
        String reason = "a pattern with a leading wildcard (LIKE '%...') on last_name cannot use a B-tree index";
        ApiDatabase.adminJdbc().update("UPDATE full_scan_evidence SET no_suggestion_reason = ? WHERE problem_id = ?",
                reason, ownersProblem);
        try {
            mvc.perform(get("/api/v1/problems/{problemId}", ownersProblem).with(viewer()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.suggestions", hasSize(0)))
                    .andExpect(jsonPath("$.noSuggestionReason").value(reason));
        } finally {
            ApiDatabase.adminJdbc().update(
                    "UPDATE full_scan_evidence SET no_suggestion_reason = NULL WHERE problem_id = ?", ownersProblem);
        }
    }

    @Test
    void aChattyRequestLinksItsRepeatedQueriesToTheirFindingsAndBestFix() throws Exception {
        // ADR 0081: the worker stores the text on one line and cut to 120 characters
        Project p = FIXTURES.project("DONE");
        String columns = "select v.id, v.pet_id, v.visit_date, v.description, v.vet_id, v.room, v.price, v.notes_one,"
                + "\n v.notes_two, v.created_at from visits v where ";
        String repeated = columns + "v.pet_id = ?";
        String ambiguous = "select o.first_name, o.last_name, o.address, o.city, o.telephone, o.created_at, o.changed_at,"
                + " o.note, o.id, o.region from owners o where ";
        long chatty = FIXTURES.problem(p, "CHATTY_REQUEST", "select 1", 440, 1.0);
        long nPlusOne = FIXTURES.nPlusOneProblem(p, repeated, 210, 0.5, 21);
        long scan = FIXTURES.fullScanProblem(p, ambiguous + "o.city = ?", "owners", 20000, 10, 0.1);
        long other = FIXTURES.fullScanProblem(p, ambiguous + "o.telephone = ?", "owners", 20000, 10, 0.1);
        for (long problem : new long[] {nPlusOne, scan, other}) {
            FIXTURES.request(p, problem, true);
        }
        long suggestion = FIXTURES.ormSuggestion(p, nPlusOne, "Load visits in batches");
        FIXTURES.finishedVerification(p, suggestion, "IMPROVES", 0.25);
        FIXTURES.fact(p, chatty, 1, "statements_median", "44");
        FIXTURES.fact(p, chatty, 2, "top_1", "21.0 per request: " + cut(repeated));
        FIXTURES.fact(p, chatty, 3, "top_2", "2.0 per request: " + cut(ambiguous + "o.city = ?"));

        assertStatementCount(mvc, statements, get("/api/v1/problems/{problemId}", chatty).with(viewer()),
                CHATTY_STATEMENTS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topQueries", hasSize(2)))
                .andExpect(jsonPath("$.topQueries[0].perRequest").value(21.0))
                .andExpect(jsonPath("$.topQueries[0].query").value(repeated))
                .andExpect(jsonPath("$.topQueries[0].problem.id").value(nPlusOne))
                .andExpect(jsonPath("$.topQueries[0].problem.type").value("N_PLUS_ONE"))
                .andExpect(jsonPath("$.topQueries[0].suggestion.id").value(suggestion))
                .andExpect(jsonPath("$.topQueries[0].suggestion.speedup").value(4.0))
                // the cut text fits two queries of the endpoint, so none is named
                .andExpect(jsonPath("$.topQueries[1].query").value(cut(ambiguous + "o.city = ?")))
                .andExpect(jsonPath("$.topQueries[1].problem").doesNotExist())
                .andExpect(jsonPath("$.topQueries[1].suggestion").doesNotExist());
        mvc.perform(get("/api/v1/problems/{problemId}", nPlusOne).with(viewer()))
                .andExpect(jsonPath("$.topQueries", hasSize(0)));
        // the list reads the numbers of the catalog checks with one more statement, whatever the number of rows
        assertStatementCount(mvc, statements, list(p.id()), LIST_STATEMENTS + 1)
                .andExpect(jsonPath("$.items[0].id").value(chatty))
                .andExpect(jsonPath("$.items[0].measure.value").value(44.0))
                .andExpect(jsonPath("$.items[0].measure.unit").value("QUERIES"));
    }

    /** As SqlShapes.shorten of the worker. */
    private static String cut(String sql) {
        String flat = sql.replaceAll("\\s+", " ").trim();
        return flat.length() <= 120 ? flat : flat.substring(0, 119) + "…";
    }

    @Test
    void theDetailComparesTheTraceOfTheFirstDetectionWithTheNewestLaterAnalysis() throws Exception {
        // ADR 0065: found with 19 executions per request; a later run without the problem measured 2
        Project p = FIXTURES.project("DONE");
        long problem = FIXTURES.nPlusOneProblem(p, VISITS_SQL, 190, 0.5, 19);
        mvc.perform(get("/api/v1/problems/{problemId}", problem).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trace").doesNotExist());
        long later = FIXTURES.analysisRun(p.id(), null, "DONE");
        String measure = "INSERT INTO problem_trace_measure (problem_id, analysis_run_id, requests, executions,"
                + " endpoint_statements, max_batch_size) VALUES (?, ?, ?, ?, ?, ?)";
        ApiDatabase.adminJdbc().update(measure, problem, p.runId(), 10, 190, 210, 1);
        ApiDatabase.adminJdbc().update(measure, problem, later, 8, 16, 32, 1);

        mvc.perform(get("/api/v1/problems/{problemId}", problem).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trace.before.analysisRunId").value(p.runId()))
                .andExpect(jsonPath("$.trace.before.requests").value(10))
                .andExpect(jsonPath("$.trace.before.executionsPerRequest").value(19.0))
                .andExpect(jsonPath("$.trace.before.statementsPerRequest").value(21.0))
                .andExpect(jsonPath("$.trace.after.analysisRunId").value(later))
                .andExpect(jsonPath("$.trace.after.executionsPerRequest").value(2.0))
                .andExpect(jsonPath("$.trace.after.maxBatchSize").value(1))
                .andExpect(jsonPath("$.trace.change").value("FEWER"));
    }

    @Test
    void nPlusOneWithoutRecordedRequestHasAnEmptySample() throws Exception {
        mvc.perform(get("/api/v1/problems/{problemId}", goneProblem).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_DETECTED"))
                .andExpect(jsonPath("$.summary").value("Repeated queries (N+1)"))
                .andExpect(jsonPath("$.nPlusOne.repeated").value(0))
                .andExpect(jsonPath("$.nPlusOne.queriesInRequest").value(0))
                .andExpect(jsonPath("$.nPlusOne.threshold").value(10))
                .andExpect(jsonPath("$.nPlusOne.affectedRequests").doesNotExist())
                .andExpect(jsonPath("$.nPlusOne.sequence", hasSize(0)));
    }

    // ---------------------------------------------------------------- won't fix (ADR 0099)

    static MockHttpServletRequestBuilder markWontFix(long problemId, PlatformRole role, String reason) {
        return put("/api/v1/problems/{problemId}/wont-fix", problemId).with(SignedIn.as(userId, role))
                .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content(reason == null ? "{}" : "{\"reason\":\"" + reason + "\"}");
    }

    static MockHttpServletRequestBuilder clearWontFix(long problemId, PlatformRole role) {
        return delete("/api/v1/problems/{problemId}/wont-fix", problemId).with(SignedIn.as(userId, role))
                .with(SignedIn.csrfToken());
    }

    @Test
    void aProblemThatWillNotBeFixedLeavesTheOpenOnesUntilTheMarkIsTakenBack() throws Exception {
        Project own = FIXTURES.project("DONE");
        long problem = FIXTURES.nPlusOneProblem(own, VISITS_SQL, 190, 0.5, 19);
        long other = FIXTURES.fullScanProblem(own, OWNERS_SQL, "owners", 100010, 3000, 0.25);

        mvc.perform(markWontFix(problem, PlatformRole.TECH_LEAD, "  Runs once a year for the audit  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WONT_FIX"))
                .andExpect(jsonPath("$.wontFix.reason").value("Runs once a year for the audit"))
                .andExpect(jsonPath("$.wontFix.markedBy").value("P. V."))
                .andExpect(jsonPath("$.wontFix.markedAt").isString());
        mvc.perform(list(own.id()))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) other)));
        mvc.perform(list(own.id()).param("status", "WONT_FIX"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) problem)))
                .andExpect(jsonPath("$.items[0].status").value("WONT_FIX"))
                .andExpect(jsonPath("$.items[0].wontFix.reason").value("Runs once a year for the audit"))
                .andExpect(jsonPath("$.items[0].wontFix.markedBy").value("P. V."));
        // a decision does not end with the period
        FIXTURES.jdbc().update("UPDATE problem SET first_detected_at = now() - interval '40 days', "
                + "last_detected_at = now() - interval '40 days' WHERE id = ?", problem);
        mvc.perform(list(own.id()).param("status", "WONT_FIX").param("period", "24h"))
                .andExpect(jsonPath("$.items", hasSize(1)));
        mvc.perform(get("/api/v1/projects/{projectId}", own.id()).with(viewer()))
                .andExpect(jsonPath("$.openProblems").value(1));

        // again: only the reason changes
        mvc.perform(markWontFix(problem, PlatformRole.TECH_LEAD, "The page is removed in May"))
                .andExpect(jsonPath("$.wontFix.reason").value("The page is removed in May"));

        mvc.perform(clearWontFix(problem, PlatformRole.TECH_LEAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.wontFix").doesNotExist());
    }

    @Test
    void withoutTheMarkAProblemIsAsTheLatestAnalysisSays() throws Exception {
        Project own = FIXTURES.project("DONE");
        long problem = FIXTURES.nPlusOneProblem(own, VISITS_SQL, 190, 0.5, 19);
        mvc.perform(markWontFix(problem, PlatformRole.TECH_LEAD, "Runs once a year")).andExpect(status().isOk());
        FIXTURES.analysisRun(own.id(), null, "DONE");

        mvc.perform(clearWontFix(problem, PlatformRole.TECH_LEAD))
                .andExpect(jsonPath("$.status").value("NOT_DETECTED"));
        // nothing to take back
        mvc.perform(clearWontFix(problem, PlatformRole.TECH_LEAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_DETECTED"));
    }

    @Test
    void onlyATechLeadMarksAProblemAndGivesAReason() throws Exception {
        mvc.perform(markWontFix(visitsProblem, PlatformRole.DEVELOPER, "Runs once a year"))
                .andExpect(status().isForbidden());
        mvc.perform(clearWontFix(visitsProblem, PlatformRole.DBA)).andExpect(status().isForbidden());
        mvc.perform(markWontFix(visitsProblem, PlatformRole.TECH_LEAD, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(markWontFix(visitsProblem, PlatformRole.TECH_LEAD, "   too short   "))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_SHORT"));
        mvc.perform(markWontFix(visitsProblem, PlatformRole.TECH_LEAD, "x".repeat(501)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"));
        mvc.perform(markWontFix(Long.MAX_VALUE, PlatformRole.TECH_LEAD, "Runs once a year"))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownProblemIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/problems/{problemId}", Long.MAX_VALUE).with(viewer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /**
     * ADR 0016: the list costs the same number of statements for 1 and for 50 rows (no N+1 in the API): the user ID
     * for the audit triggers ({@code set_config}, once per transaction), the project facts, the page, the count and the activity series.
     */
    @Test
    void listStatementCountDoesNotGrowWithTheRows() throws Exception {
        Project small = FIXTURES.project("DONE");
        FIXTURES.nPlusOneProblem(small, VISITS_SQL, 5, 0.5, 3);
        Project large = FIXTURES.project("DONE");
        for (int i = 0; i < 50; i++) {
            if (i % 2 == 0) {
                FIXTURES.nPlusOneProblem(large, VISITS_SQL + " and v.n = " + i, 5 + i, 0.01 * i, 3);
            } else {
                FIXTURES.fullScanProblem(large, OWNERS_SQL + " and o.n = " + i, "owners", 1000, 5 + i, 0.01 * i);
            }
        }

        assertStatementCount(mvc, statements, list(small.id()), LIST_STATEMENTS).andExpect(jsonPath("$.items", hasSize(1)));
        long one = statements.count();
        assertStatementCount(mvc, statements, list(large.id()), LIST_STATEMENTS).andExpect(jsonPath("$.items", hasSize(50)));
        assertThat(statements.count()).isEqualTo(one);
    }

    /**
     * The detail costs the same for a problem with 1 and with 50 suggestions: two read transactions (problem, then its
     * suggestions), each with its {@code set_config}; the problem row and the sample request; the suggestion rows with
     * their kind tables, the finished verifications and the histories.
     */
    @Test
    void detailStatementCountDoesNotGrowWithTheSuggestions() throws Exception {
        Project p = FIXTURES.project("DONE");
        long few = FIXTURES.nPlusOneProblem(p, VISITS_SQL, 5, 0.5, 3);
        FIXTURES.request(p, few, true, true);
        long fewSuggestion = FIXTURES.ormSuggestion(p, few, "One");
        FIXTURES.finishedVerification(p, fewSuggestion, "IMPROVES", 0.5);
        long many = FIXTURES.nPlusOneProblem(p, VISITS_SQL + " and 1 = 1", 5, 0.5, 3);
        FIXTURES.request(p, many, true, true);
        for (int i = 0; i < 50; i++) {
            long suggestion = switch (i % 3) {
                case 0 -> FIXTURES.ormSuggestion(p, many, "Fix " + i);
                case 1 -> FIXTURES.indexSuggestion(p, many, "Index " + i);
                default -> FIXTURES.rewriteSuggestion(p, many, "Rewrite " + i, "select 1");
            };
            FIXTURES.finishedVerification(p, suggestion, "IMPROVES", 0.5);
        }

        assertStatementCount(mvc, statements, get("/api/v1/problems/{problemId}", few).with(viewer()), DETAIL_STATEMENTS)
                .andExpect(jsonPath("$.suggestions", hasSize(1)));
        long one = statements.count();
        assertStatementCount(mvc, statements, get("/api/v1/problems/{problemId}", many).with(viewer()), DETAIL_STATEMENTS)
                .andExpect(jsonPath("$.suggestions", hasSize(50)))
                .andExpect(jsonPath("$.suggestions[49].history", hasSize(2)));
        assertThat(statements.count()).isEqualTo(one);
    }

    /** ADR 0098: only a held connection that names the setting, in the service where the setting is on. */
    @Test
    void aHeldConnectionIsLedByTheOpenSessionInViewOfItsService() {
        Project shop = FIXTURES.project("SKIPPED");
        long setting = FIXTURES.problem(shop, "OPEN_SESSION_IN_VIEW", "open in view", 1, 0.1);
        FIXTURES.fact(shop, setting, 1, "service", "shop");
        long held = heldConnection(shop, "select 1", "shop", true);
        long other = heldConnection(shop, "select 2", "billing", true);
        long inTransaction = heldConnection(shop, "select 3", "shop", false);

        assertThat(lead(held)).isEqualTo(setting);
        assertThat(lead(other)).isEqualTo(other);
        assertThat(lead(inTransaction)).isEqualTo(inTransaction);
        assertThat(lead(setting)).isEqualTo(setting);
    }

    /** ADR 0098: the full scan and the foreign key behind it are one missing index. */
    @Test
    void aForeignKeyWithoutIndexIsGroupedWithTheFullScanThatNeedsIt() throws Exception {
        Project shop = FIXTURES.project("SKIPPED");
        long scan = FIXTURES.problem(shop, "FULL_SCAN", "select * from pets where owner_id=?", 1, 0.1);
        long key = FIXTURES.problem(shop, "FK_WITHOUT_INDEX", "delete from owners where id=?", 1, 0.1);
        FIXTURES.fact(shop, key, 1, "table", "public.pets");
        FIXTURES.fact(shop, key, 2, "foreign_key", "pets.owner_id");
        long index = FIXTURES.indexSuggestion(shop, scan, "Index on owner_id");
        FIXTURES.jdbc().update("INSERT INTO recommendation_problem (recommendation_id, problem_id, project_id)"
                + " VALUES (?, ?, ?)", index, key, shop.id());

        assertThat(lead(key)).isEqualTo(scan);
        assertThat(FIXTURES.jdbc().queryForObject("SELECT subject FROM v_problem_list WHERE problem_id = ?",
                String.class, key)).isEqualTo("pets.owner_id");
    }

    private static long heldConnection(Project project, String sql, String service, boolean openSession) {
        long id = FIXTURES.problem(project, "HELD_CONNECTION", sql, 3, 0.1);
        FIXTURES.fact(project, id, 1, "service", service);
        if (openSession) {
            FIXTURES.fact(project, id, 2, "cause_type", "OPEN_SESSION_IN_VIEW");
        }
        return id;
    }

    private static Long lead(long problemId) {
        return FIXTURES.jdbc().queryForObject("SELECT lead_problem_id FROM v_problem_list WHERE problem_id = ?",
                Long.class, problemId);
    }
}
