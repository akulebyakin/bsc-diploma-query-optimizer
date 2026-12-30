package io.github.akulebyakin.qopt.api.fixplan;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The fix plan end to end on the migrated database (ADR 0091): from adding a suggestion to the live check. */
class FixPlanApiIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    static final String PLAN = "/api/v1/projects/{projectId}/fix-plan";

    long developer;
    long lead;
    Project project;
    long problem;
    long fix;

    @BeforeEach
    void data() {
        developer = FIXTURES.user("Dev Eloper", "DEVELOPER");
        lead = FIXTURES.user("Lena Lead", "TECH_LEAD");
        project = FIXTURES.project("DONE");
        problem = FIXTURES.nPlusOneProblem(project, "select v.id from visits v where v.pet_id = ?", 30, 0.6, 3);
        FIXTURES.request(project, problem, false, true, true, true);
        fix = FIXTURES.ormSuggestion(project, problem, "Load visits in batches");
    }

    @Test
    void aFixGoesFromTheTestToTheLiveCheck() throws Exception {
        plan().andExpect(jsonPath("$.fixes", hasSize(0))).andExpect(jsonPath("$.instructions").value(nullValue()));

        add(fix).andExpect(status().isOk())
                .andExpect(jsonPath("$.fixes[0].suggestion.id").value(fix))
                .andExpect(jsonPath("$.fixes[0].step").value("TEST"))
                .andExpect(jsonPath("$.fixes[0].change").value("@BatchSize(size = 20) on Pet.visits"))
                .andExpect(jsonPath("$.fixes[0].before.requests").value(1))
                .andExpect(jsonPath("$.fixes[0].before.queriesPerRequest").value(4.0))
                .andExpect(jsonPath("$.fixes[0].before.problemQueriesPerRequest").value(3.0))
                .andExpect(jsonPath("$.fixes[0].after").value(nullValue()));
        add(fix).andExpect(jsonPath("$.fixes", hasSize(1)));

        plan().andExpect(jsonPath("$.instructions").value(containsString("Tested: no; check the behaviour")));
        FIXTURES.finishedVerification(project, fix, "IMPROVES", 0.25);
        plan().andExpect(jsonPath("$.fixes[0].step").value("CHANGE_CODE"))
                .andExpect(jsonPath("$.instructions").value(containsString("## Fix " + fixId(fix) + ": Load visits in batches")))
                .andExpect(jsonPath("$.instructions").value(containsString("Change: @BatchSize(size = 20) on Pet.visits")))
                .andExpect(jsonPath("$.instructions").value(containsString("fixIds [" + fixId(fix) + "]")));

        codeChanged(fix).andExpect(status().isOk())
                .andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"))
                .andExpect(jsonPath("$.fixes[0].live").value("WAITING"))
                .andExpect(jsonPath("$.fixes[0].liveSeen").value(0))
                .andExpect(jsonPath("$.fixes[0].liveNeeded").value(1))
                .andExpect(jsonPath("$.fixes[0].codeChangedBy").value("D. E."))
                .andExpect(jsonPath("$.instructions").value(nullValue()));

        requestAfter("1 second", false, true, true, true);
        plan().andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"))
                .andExpect(jsonPath("$.fixes[0].live").value("NO_CHANGE"));

        // the application started again: only the requests after its start count
        startedAfter("5 seconds");
        plan().andExpect(jsonPath("$.fixes[0].live").value("WAITING"))
                .andExpect(jsonPath("$.fixes[0].restartedAt").isString());
        requestAfter("10 seconds", false, true);
        plan().andExpect(jsonPath("$.fixes[0].step").value("DONE"))
                .andExpect(jsonPath("$.fixes[0].live").value("WORKS"))
                .andExpect(jsonPath("$.fixes[0].before.queriesPerRequest").value(4.0))
                .andExpect(jsonPath("$.fixes[0].after.queriesPerRequest").value(2.0))
                .andExpect(jsonPath("$.fixes[0].fixedAt").isString())
                .andExpect(jsonPath("$.fixes[0].mergedPullRequest").value(nullValue()));

        // the result stays when the traffic it was seen in is gone, and "Won't fix" does not remove it
        FIXTURES.jdbc().update("DELETE FROM statement_event WHERE project_id = ? AND started_at > now()", project.id());
        plan().andExpect(jsonPath("$.fixes[0].step").value("DONE"))
                .andExpect(jsonPath("$.fixes[0].after.queriesPerRequest").value(2.0));

        send(delete(PLAN + "/fixes/{id}/code-changed", project.id(), fixId(fix))).andExpect(status().isOk())
                .andExpect(jsonPath("$.fixes[0].step").value("CHANGE_CODE"))
                .andExpect(jsonPath("$.fixes[0].codeChangedAt").value(nullValue()))
                .andExpect(jsonPath("$.fixes[0].fixedAt").value(nullValue()))
                .andExpect(jsonPath("$.fixes[0].after").value(nullValue()));
        codeChanged(fix).andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"));

        send(delete(PLAN + "/fixes/{id}", project.id(), fixId(fix))).andExpect(jsonPath("$.fixes", hasSize(0)));
    }

    /** ADR 0114: a fix that a later version takes out again is not averaged into "works a little". */
    @Test
    void aFixThatALaterStartTakesOutIsBack() throws Exception {
        add(fix).andExpect(status().isOk());
        codeChanged(fix).andExpect(status().isOk());
        startedAfter("1 second");
        requestAfter("2 seconds", false, true);
        plan().andExpect(jsonPath("$.fixes[0].step").value("DONE"))
                .andExpect(jsonPath("$.fixes[0].lostAt").value(nullValue()));

        startedAfter("10 seconds");
        plan().andExpect(jsonPath("$.fixes[0].lostAt").value(nullValue()));
        for (int i = 11; i < 14; i++) {
            requestAfter(i + " seconds", false, true, true, true);
        }
        plan().andExpect(jsonPath("$.fixes[0].step").value("DONE"))
                .andExpect(jsonPath("$.fixes[0].lostAt").isString())
                .andExpect(jsonPath("$.fixes[0].after.queriesPerRequest").value(2.0))
                .andExpect(jsonPath("$.fixes[0].now.requests").value(3))
                .andExpect(jsonPath("$.fixes[0].now.queriesPerRequest").value(4.0));

        // the next version has the fix again
        startedAfter("20 seconds");
        requestAfter("21 seconds", false, true);
        plan().andExpect(jsonPath("$.fixes[0].lostAt").value(nullValue()))
                .andExpect(jsonPath("$.fixes[0].now").value(nullValue()));
    }

    /** The old and the new version ran before anybody looked: only the running one counts. */
    @Test
    void theLiveCheckCountsOnlyTheRunningVersion() throws Exception {
        add(fix).andExpect(status().isOk());
        codeChanged(fix).andExpect(status().isOk());
        startedAfter("1 second");
        requestAfter("2 seconds", false, true);
        startedAfter("10 seconds");
        requestAfter("11 seconds", false, true, true, true);
        plan().andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"))
                .andExpect(jsonPath("$.fixes[0].live").value("NO_CHANGE"))
                .andExpect(jsonPath("$.fixes[0].after.requests").value(1));
    }

    @Test
    void theStepFollowsTheTestAndTheDecision() throws Exception {
        long write = FIXTURES.rewriteSuggestion(project, problem, "One statement", "update owners set city = ? where id = ?");
        long tested = FIXTURES.indexSuggestion(project, problem, "Add an index");
        long queued = FIXTURES.indexSuggestion(project, problem, "Add another index");
        FIXTURES.finishedVerification(project, tested, "NEUTRAL", 1.0);
        FIXTURES.queuedVerification(project, queued);
        for (long id : new long[] {write, tested, queued}) {
            add(id).andExpect(status().isOk());
        }
        plan().andExpect(jsonPath("$.fixes[*].step").value(contains("CANNOT_TEST", "NO_EFFECT", "TESTING")))
                .andExpect(jsonPath("$.instructions").value(containsString("Tested: no, the query changes data")))
                .andExpect(jsonPath("$.instructions").value(containsString("showed no gain; leave it out")));
        codeChanged(write).andExpect(status().isOk()).andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"));
        // a test is advice, so a fix without a gain or with a running test can go into the code too
        codeChanged(tested).andExpect(status().isOk()).andExpect(jsonPath("$.fixes[1].step").value("CHECK_LIVE"));
        codeChanged(queued).andExpect(status().isOk()).andExpect(jsonPath("$.fixes[2].step").value("CHECK_LIVE"));
    }

    @Test
    void aProblemWithAdviceOnlyGoesIntoTheCodeWithoutATest() throws Exception {
        String body = "{\"problemId\":" + problem + "}";
        add(body).andExpect(status().isOk()).andExpect(jsonPath("$.fixes[0].step").value("CANNOT_TEST"))
                .andExpect(jsonPath("$.fixes[0].problemId").value(problem))
                .andExpect(jsonPath("$.fixes[0].suggestion").value(nullValue()))
                .andExpect(jsonPath("$.fixes[0].title").value("Load the rows in one query: visits"))
                .andExpect(jsonPath("$.instructions").value(containsString("a copy of the database cannot show it")));
        add(body).andExpect(jsonPath("$.fixes", hasSize(1)));
        long planned = FIXTURES.jdbc().queryForObject("SELECT id FROM fix_plan_item WHERE problem_id = ?", Long.class,
                problem);
        send(post(PLAN + "/code-changed", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fixIds\":[" + planned + "]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"));
        requestAfter("1 second", false, true);
        plan().andExpect(jsonPath("$.fixes[0].step").value("DONE"));
    }

    /** Nothing in the requests shows it, so the start of the new version does. */
    @Test
    void aFixThatNoRequestCanShowWaitsForTheNextStart() throws Exception {
        FIXTURES.jdbc().update("UPDATE problem SET endpoint_id = NULL WHERE id = ?", problem);
        FIXTURES.jdbc().update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, "
                + "collector_version, entity_count, report) VALUES (?, now() - interval '1 hour', now(), 'app', '1', 0, "
                + "'{}')", project.id());
        add("{\"problemId\":" + problem + "}");
        long planned = FIXTURES.jdbc().queryForObject("SELECT id FROM fix_plan_item WHERE problem_id = ?", Long.class,
                problem);
        send(post(PLAN + "/code-changed", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fixIds\":[" + planned + "]}")).andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"));
        FIXTURES.jdbc().update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, "
                + "collector_version, entity_count, report) VALUES (?, now() + interval '1 second', now(), 'app', '1', 0, "
                + "'{}')", project.id());
        plan().andExpect(jsonPath("$.fixes[0].step").value("DONE"));
    }

    @Test
    void aProblemIsEitherInThePlanOrRejected() throws Exception {
        add(fix).andExpect(jsonPath("$.fixes", hasSize(1)));
        mvc.perform(put("/api/v1/problems/{id}/wont-fix", problem).with(SignedIn.as(lead, PlatformRole.TECH_LEAD))
                .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Runs once a year\"}")).andExpect(status().isOk());
        plan().andExpect(jsonPath("$.fixes", hasSize(0)));
        add(fix).andExpect(status().isUnprocessableContent());
    }

    @Test
    void theAddressOfTheApplicationMakesLinks() throws Exception {
        address("\"http://localhost:8080/ \"").andExpect(status().isUnprocessableContent());
        address("\"javascript:alert(1)\"").andExpect(status().isUnprocessableContent());
        address("\"http://localhost:8080/\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationUrl").value("http://localhost:8080"));
        plan().andExpect(jsonPath("$.applicationUrl").value("http://localhost:8080"));
        address("null").andExpect(status().isOk()).andExpect(jsonPath("$.applicationUrl").value(nullValue()));
    }

    private ResultActions address(String url) throws Exception {
        return send(put(PLAN + "/application-url", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"applicationUrl\":" + url + "}"));
    }

    /** A held connection is judged by the time it was kept, not by the change of the code alone (ADR 0098). */
    @Test
    void aFixOfAHeldConnectionWaitsUntilRequestsKeepItForLess() throws Exception {
        long held = FIXTURES.problem(project, "HELD_CONNECTION", "select p.id from pets p where p.id = ?", 5, 0.1);
        long endpoint = FIXTURES.jdbc().queryForObject("SELECT endpoint_id FROM problem WHERE id = ?", Long.class, held);
        FIXTURES.request(project, held, true);
        kept(endpoint, "-1 hour", 5, "2000000000");
        String body = "{\"problemId\":" + held + "}";
        add(body).andExpect(jsonPath("$.fixes[0].before.heldMedianMs").value(2000.0))
                .andExpect(jsonPath("$.fixes[0].before.heldMaxMs").value(2000.0));
        long planned = FIXTURES.jdbc().queryForObject("SELECT id FROM fix_plan_item WHERE problem_id = ?", Long.class,
                held);
        send(post(PLAN + "/code-changed", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fixIds\":[" + planned + "]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.fixes[0].step").value("CHECK_LIVE"))
                .andExpect(jsonPath("$.fixes[0].live").value("WAITING"));

        kept(endpoint, "1 second", 5, "1900000000");
        plan().andExpect(jsonPath("$.fixes[0].live").value("NO_CHANGE"));
        kept(endpoint, "2 seconds", 9, "NULL");
        plan().andExpect(jsonPath("$.fixes[0].live").value("WORKS"))
                .andExpect(jsonPath("$.fixes[0].step").value("DONE"));
    }

    /** Runs that began this long after now and kept a connection for so many nanoseconds, as the ingest stores them. */
    private void kept(long endpoint, String delay, int runs, String nanos) {
        FIXTURES.jdbc().update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                           database_ns, statement_count, connection_ns, connection_database_ns,
                                           idle_ns, idle_since)
                SELECT ?, 'held-' || gen_random_uuid(), ?, 'APPLICATION', now() + CAST(? AS interval), 3000000000,
                       1000000, 1, k.ns, k.ns / 10, k.ns / 2, CASE WHEN k.ns IS NOT NULL THEN now() END
                  FROM generate_series(1, ?), (SELECT CAST(%s AS bigint) AS ns) k""".formatted(nanos), project.id(),
                endpoint, delay, runs);
    }

    @Test
    void onlySuggestionsOfTheProjectCanBePlanned() throws Exception {
        Project other = FIXTURES.project("DONE");
        long foreign = FIXTURES.indexSuggestion(other, FIXTURES.problem(other, "FULL_SCAN", "select 1", 1, 0.1), "Index");
        add(foreign).andExpect(status().isNotFound());
        add(Long.MAX_VALUE).andExpect(status().isNotFound());
        add("{\"problemId\":" + Long.MAX_VALUE + "}").andExpect(status().isNotFound());
        add("{}").andExpect(status().isUnprocessableContent());
        codeChanged(fix).andExpect(status().isUnprocessableContent());
        send(post(PLAN + "/code-changed", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fixIds\":[]}")).andExpect(status().isUnprocessableContent());
    }

    @Test
    void anAdministratorReadsThePlanAndDoesNotChangeIt() throws Exception {
        long admin = FIXTURES.user("Ada Admin", "ADMINISTRATOR");
        mvc.perform(get(PLAN, project.id()).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk());
        mvc.perform(post(PLAN + "/fixes", project.id()).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR))
                .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"suggestionId\":" + fix + "}")).andExpect(status().isForbidden());
    }

    /** The application started: its collector reports the mappings. */
    private void startedAfter(String delay) {
        FIXTURES.jdbc().update("INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, "
                + "collector_version, entity_count, report) VALUES (?, now() + CAST(? AS interval), now(), 'app', '1', "
                + "0, '{}')", project.id(), delay);
    }

    private ResultActions plan() throws Exception {
        return send(get(PLAN, project.id())).andExpect(status().isOk());
    }

    private ResultActions add(long suggestionId) throws Exception {
        return add("{\"suggestionId\":" + suggestionId + "}");
    }

    private ResultActions add(String body) throws Exception {
        return send(post(PLAN + "/fixes", project.id()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Id of the planned suggestion; 0 when it is not in the plan. */
    private long fixId(long suggestionId) {
        return FIXTURES.jdbc().queryForObject("SELECT coalesce(max(id), 0) FROM fix_plan_item WHERE recommendation_id = ?",
                Long.class, suggestionId);
    }

    private ResultActions codeChanged(long id) throws Exception {
        return send(post(PLAN + "/code-changed", project.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fixIds\":[" + fixId(id) + "]}"));
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(SignedIn.as(developer, PlatformRole.DEVELOPER)).with(SignedIn.csrfToken())
                .accept(MediaType.APPLICATION_JSON));
    }

    /** A request that ran this long after now. */
    private void requestAfter(String delay, boolean... statements) {
        FIXTURES.request(project, problem, statements);
        FIXTURES.jdbc().update("UPDATE statement_event SET started_at = now() + CAST(? AS interval) WHERE batch_id = "
                + "(SELECT max(id) FROM ingest_batch WHERE project_id = ?)", delay, project.id());
    }
}
