package io.github.akulebyakin.qopt.api.live;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures.Suggestion;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Operation {@code getEndpointAnalytics} on PostgreSQL: periods, sources, unmeasured requests and findings (ADR 0076). */
class EndpointAnalyticsIT extends AbstractApiIT {

    final PlatformFixtures fixtures = new PlatformFixtures();
    long developer;
    long project;
    long owners;
    long oups;
    Suggestion suggestion;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
        suggestion = fixtures.suggestion(project);
        owners = suggestion.endpointId();
        detected(suggestion.problemId());
        oups = fixtures.admin().queryForObject(
                "INSERT INTO endpoint (project_id, name) VALUES (?, 'GET /oups') RETURNING id", Long.class, project);
        // GET /owners: 10, 20, ..., 200 ms two hours ago, a quarter of it the database, 4 queries each
        requests(owners, "APPLICATION", "2 hours", 20, "g * 10000000", "g * 2500000", 4);
        // GET /oups: no SQL, two requests of a test run just now
        requests(oups, "TESTS", "1 second", 2, "3000000", "0", 0);
        fixtures.admin().query("SELECT rebuild_endpoint_hourly(?)", rs -> { }, project);
    }

    @Test
    void allTimeListsEveryEndpointTheSlowestFirst() throws Exception {
        analytics("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests").value(22))
                .andExpect(jsonPath("$.measuredRequests").value(22))
                .andExpect(jsonPath("$.meanResponseMs").value(closeTo(2106 / 22.0, 0.001)))
                .andExpect(jsonPath("$.series[*].requests").value(contains(20, 2)))
                // the same definition as per endpoint, for each step
                .andExpect(jsonPath("$.series[0].p95ResponseMs").value(closeTo(190, 5)))
                .andExpect(jsonPath("$.series[1].p95ResponseMs").value(3.0))
                .andExpect(jsonPath("$.endpoints[*].name").value(contains("GET /owners", "GET /oups")))
                .andExpect(jsonPath("$.endpoints[0].meanResponseMs").value(105.0))
                .andExpect(jsonPath("$.endpoints[0].meanDatabaseMs").value(26.25))
                .andExpect(jsonPath("$.endpoints[0].minResponseMs").value(10.0))
                .andExpect(jsonPath("$.endpoints[0].maxResponseMs").value(200.0))
                // the 19th of 20 requests: 190 ms; the histogram keeps the ends of each bucket
                .andExpect(jsonPath("$.endpoints[0].p95ResponseMs").value(closeTo(190, 5)))
                .andExpect(jsonPath("$.endpoints[0].queriesPerRequest").value(4.0))
                .andExpect(jsonPath("$.endpoints[0].totalDatabaseMs").value(525.0))
                // a project of one day has no "new" endpoints
                .andExpect(jsonPath("$.endpoints[0].isNew").value(false))
                .andExpect(jsonPath("$.endpoints[0].lastRequestAt").exists())
                .andExpect(jsonPath("$.endpoints[1].p95ResponseMs").value(3.0))
                .andExpect(jsonPath("$.endpoints[1].meanDatabaseMs").value(0.0))
                .andExpect(jsonPath("$.endpoints[1].problems").value(hasSize(0)));
    }

    @Test
    void anEndpointNamesItsOpenProblemsAndSuggestions() throws Exception {
        analytics("")
                .andExpect(jsonPath("$.endpoints[0].problems").value(hasSize(1)))
                .andExpect(jsonPath("$.endpoints[0].problems[0].title").isNotEmpty())
                .andExpect(jsonPath("$.endpoints[0].suggestions").value(hasSize(1)))
                .andExpect(jsonPath("$.endpoints[0].suggestions[0].verdict").doesNotExist());

        fixtures.admin().update("UPDATE problem SET status = 'NOT_DETECTED' WHERE project_id = ?", project);
        analytics("")
                .andExpect(jsonPath("$.endpoints[0].problems").value(hasSize(0)))
                .andExpect(jsonPath("$.endpoints[0].suggestions").value(hasSize(0)));
    }

    @Test
    void periodSourceAndEndpointNarrowTheRequests() throws Exception {
        analytics("?period=1h").andExpect(jsonPath("$.endpoints[*].name").value(contains("GET /oups")));
        analytics("?period=24h").andExpect(jsonPath("$.requests").value(22));
        analytics("?source=TESTS").andExpect(jsonPath("$.endpoints[*].name").value(contains("GET /oups")));
        analytics("?source=APPLICATION").andExpect(jsonPath("$.requests").value(20));
        analytics("?endpoint=GET /oups").andExpect(jsonPath("$.requests").value(2))
                .andExpect(jsonPath("$.endpoints").value(hasSize(1)));
        analytics("?period=2w").andExpect(status().isUnprocessableContent());
        analytics("?source=CI").andExpect(status().isUnprocessableContent());
    }

    @Test
    void backgroundWorkIsFilteredByKindAndMarkedWhenItIsNewOrSlower() throws Exception {
        requests(owners, "APPLICATION", "20 days", 1, "10000000", "5000000", 1);
        long job = endpoint("JOB InvoiceJob.sendPending");
        requests(job, "APPLICATION", "3 days", 3, "200000000", "100000000", 7);
        requests(job, "APPLICATION", "1 hour", 1, "400000000", "300000000", 21);
        long thread = endpoint("OTHER ReportThread.run");
        requests(thread, "APPLICATION", "1 hour", 1, "NULL", "50000000", 1);
        fixtures.admin().query("SELECT rebuild_endpoint_hourly(?)", rs -> { }, project);

        analytics("?kind=JOB")
                .andExpect(jsonPath("$.requests").value(4))
                .andExpect(jsonPath("$.endpoints").value(hasSize(1)))
                .andExpect(jsonPath("$.endpoints[0].kind").value("JOB"))
                .andExpect(jsonPath("$.endpoints[0].totalDatabaseMs").value(600.0))
                .andExpect(jsonPath("$.endpoints[0].isNew").value(true))
                .andExpect(jsonPath("$.endpoints[0].databaseGrowth").value(3.0));
        analytics("?kind=HTTP")
                .andExpect(jsonPath("$.endpoints[*].name").value(contains("GET /owners", "GET /oups")))
                .andExpect(jsonPath("$.endpoints[0].isNew").value(false))
                .andExpect(jsonPath("$.endpoints[0].databaseGrowth").doesNotExist());
        analytics("?kind=OTHER").andExpect(jsonPath("$.endpoints[*].name").value(contains("OTHER ReportThread.run")));
        analytics("?kind=CRON").andExpect(status().isUnprocessableContent());
    }

    private long endpoint(String name) {
        return fixtures.admin().queryForObject("INSERT INTO endpoint (project_id, name) VALUES (?, ?) RETURNING id",
                Long.class, project, name);
    }

    @Test
    void theHourlyTotalsGiveTheSameFigures() throws Exception {
        analytics("?period=7d")
                .andExpect(jsonPath("$.stepSeconds").value(21600))
                .andExpect(jsonPath("$.requests").value(22))
                .andExpect(jsonPath("$.endpoints[0].meanResponseMs").value(105.0))
                .andExpect(jsonPath("$.endpoints[0].maxResponseMs").value(200.0))
                .andExpect(jsonPath("$.endpoints[0].p95ResponseMs").value(closeTo(190, 5)));
        // older than a day: "all time" reads the hourly totals too, in steps of whole hours
        requests(owners, "APPLICATION", "72 hours", 1, "10000000", "5000000", 1);
        fixtures.admin().query("SELECT rebuild_endpoint_hourly(?)", rs -> { }, project);
        analytics("").andExpect(jsonPath("$.requests").value(23)).andExpect(jsonPath("$.stepSeconds").value(14400));
    }

    @Test
    void unmeasuredRequestsHaveOnlyADatabaseTime() throws Exception {
        long vets = fixtures.admin().queryForObject(
                "INSERT INTO endpoint (project_id, name) VALUES (?, 'GET /vets') RETURNING id", Long.class, project);
        requests(vets, "APPLICATION", "3 hours", 2, "NULL", "400000000", 2);
        analytics("?endpoint=GET /vets").andExpect(jsonPath("$.series").value(hasSize(1)))
                .andExpect(jsonPath("$.series[0].p95ResponseMs").doesNotExist());
        analytics("")
                .andExpect(jsonPath("$.endpoints[0].name").value("GET /vets"))
                .andExpect(jsonPath("$.endpoints[0].measuredRequests").value(0))
                .andExpect(jsonPath("$.endpoints[0].meanResponseMs").doesNotExist())
                .andExpect(jsonPath("$.endpoints[0].p95ResponseMs").doesNotExist())
                .andExpect(jsonPath("$.endpoints[0].meanDatabaseMs").value(400.0))
                .andExpect(jsonPath("$.requests").value(24))
                .andExpect(jsonPath("$.measuredRequests").value(22))
                .andExpect(jsonPath("$.meanResponseMs").value(closeTo(2106 / 22.0, 0.001)));
    }

    @Test
    void aProjectWithoutRequestsAnswersEmpty() throws Exception {
        project = fixtures.project();
        analytics("").andExpect(status().isOk())
                .andExpect(jsonPath("$.firstRequestAt").doesNotExist())
                .andExpect(jsonPath("$.requests").value(0))
                .andExpect(jsonPath("$.meanDatabaseMs").doesNotExist())
                .andExpect(jsonPath("$.series").value(hasSize(0)))
                .andExpect(jsonPath("$.endpoints").value(hasSize(0)));
        project = 987_654_321L;
        analytics("").andExpect(status().isNotFound());
    }

    @Test
    void theLiveSnapshotCountsTheRequestsOfTheLastMinute() throws Exception {
        requests(oups, "APPLICATION", "5 seconds", 58, "3000000", "0", 0);
        mvc.perform(get("/api/v1/projects/{id}/live", project).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.requestsPerSecond").value(1.0));
    }

    private ResultActions analytics(String query) throws Exception {
        return mvc.perform(get(URI.create("/api/v1/projects/" + project + "/live/analytics" + query.replace(" ", "%20")))
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    /** A problem is listed with the figures of the analysis run that found it. */
    private void detected(long problemId) {
        fixtures.admin().update("""
                WITH run AS (
                    INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                                              n_plus_one_threshold, full_scan_row_threshold, full_scan_status)
                    VALUES (?, now() - interval '1 minute', now(), 100, 10, 10, 10000, 'SKIPPED') RETURNING id)
                INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns,
                                               share_of_endpoint_time)
                SELECT ?, id, ?, 20, 50000000, 0.5 FROM run""", project, problemId, project);
    }

    /** {@code count} requests as the ingest service stores them; times are fixed SQL expressions of this class. */
    private void requests(long endpoint, String source, String age, int count, String durationNs, String databaseNs,
            int statements) {
        fixtures.admin().update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                           database_ns, statement_count)
                SELECT ?, 'r-' || gen_random_uuid(), ?, ?, now() - interval '%s', %s, %s, ?
                  FROM generate_series(1, ?) AS g""".formatted(age, durationNs, databaseNs), project, endpoint, source,
                statements, count);
    }
}
