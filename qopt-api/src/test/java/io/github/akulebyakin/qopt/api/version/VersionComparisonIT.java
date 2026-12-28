package io.github.akulebyakin.qopt.api.version;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.PlatformFixtures;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Operations {@code listVersions} and {@code compareVersions} on PostgreSQL (ADR 0090). */
class VersionComparisonIT extends AbstractApiIT {

    private static final String COMPARE = "/version-comparison?before=1.4.0&after=1.5.0";

    final PlatformFixtures fixtures = new PlatformFixtures();
    long developer;
    long project;

    @BeforeEach
    void setUp() {
        developer = fixtures.user("Dana Developer", PlatformRole.DEVELOPER);
        project = fixtures.project();
    }

    @Test
    void listsTheVersionsOfEachSourceTheNewestFirst() throws Exception {
        long ship = endpoint("POST /orders/{id}/ship");
        runs(ship, "TESTS", "1.4.0", "3 hours", 20, 44, "1000000", "2000000");
        runs(ship, "TESTS", "1.5.0", "1 hour", 21, 12, "1000000", "2000000");
        runs(ship, "APPLICATION", "1.4.0", "2 hours", 5, 44, "1000000", "2000000");
        runs(ship, "TESTS", null, "1 minute", 5, 44, "1000000", "2000000");

        read("/versions").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].version").value(contains("1.5.0", "1.4.0", "1.4.0")))
                .andExpect(jsonPath("$.items[*].source").value(contains("TESTS", "APPLICATION", "TESTS")))
                .andExpect(jsonPath("$.items[*].runs").value(contains(21, 5, 20)));
    }

    @Test
    void comparesEachWorkTheSlowerOnesFirst() throws Exception {
        long ship = endpoint("POST /orders/{id}/ship");
        long invoice = endpoint("JOB InvoiceJob.sendPending");
        long cancel = endpoint("POST /orders/{id}/cancel");
        for (String version : new String[] {"1.4.0", "1.5.0"}) {
            boolean after = "1.5.0".equals(version);
            runs(ship, "TESTS", version, "1 hour", 30, after ? 12 : 44, ms(after ? 40 : 200), ms(after ? 95 : 310));
            runs(invoice, "TESTS", version, "1 hour", 30, after ? 31 : 9, ms(after ? 60 : 25), ms(after ? 72 : 40));
            runs(cancel, "TESTS", version, "1 hour", 30, 6, ms(10), ms(21));
        }
        // the application ran as well; it is another comparison
        runs(ship, "APPLICATION", "1.5.0", "1 hour", 30, 99, ms(900), ms(1900));

        read(COMPARE + "&source=TESTS").andExpect(status().isOk())
                .andExpect(jsonPath("$.evidence").value("TWO_TEST_RUNS"))
                .andExpect(jsonPath("$.before.version").value("1.4.0"))
                .andExpect(jsonPath("$.before.runs").value(90))
                .andExpect(jsonPath("$.after.runs").value(90))
                .andExpect(jsonPath("$.minimumRuns").value(20))
                .andExpect(jsonPath("$.works[*].name").value(contains("JOB InvoiceJob.sendPending",
                        "POST /orders/{id}/cancel", "POST /orders/{id}/ship")))
                .andExpect(jsonPath("$.works[*].verdict").value(contains("DEGRADES", "NEUTRAL", "IMPROVES")))
                .andExpect(jsonPath("$.works[*].statements").value(contains("MORE", "SAME", "FEWER")))
                .andExpect(jsonPath("$.works[2].before.statementsPerRun").value(44.0))
                .andExpect(jsonPath("$.works[2].after.statementsPerRun").value(12.0))
                .andExpect(jsonPath("$.works[2].before.responseMs").value(closeTo(310, 6)))
                .andExpect(jsonPath("$.works[2].after.databaseMs").value(closeTo(40, 1)))
                .andExpect(jsonPath("$.works[2].response.ratio").value(closeTo(95 / 310.0, 0.01)))
                .andExpect(jsonPath("$.works[2].response.verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.works[2].database.verdict").value("IMPROVES"));
    }

    @Test
    void showsHowLongAConnectionWasKept() throws Exception {
        long orders = endpoint("GET /orders");
        runs(orders, "TESTS", "1.4.0", "2 hours", 25, 3, ms(10), ms(20));
        runs(orders, "TESTS", "1.5.0", "1 hour", 25, 3, ms(10), ms(20));
        fixtures.admin().update("""
                UPDATE request_event SET connection_ns = 3000000000, connection_database_ns = 1, idle_ns = 1,
                       idle_since = started_at
                 WHERE project_id = ? AND app_version = '1.4.0'""", project);

        read(COMPARE + "&source=TESTS")
                .andExpect(jsonPath("$.works[0].before.heldMedianMs").value(3000.0))
                .andExpect(jsonPath("$.works[0].before.heldMaxMs").value(3000.0))
                .andExpect(jsonPath("$.works[0].after.heldMedianMs").doesNotExist());
    }

    @Test
    void theResponseTimeDecidesNotTheDatabase() throws Exception {
        long page = endpoint("GET /orders");
        runs(page, "APPLICATION", "1.4.0", "2 hours", 25, 11, ms(30), ms(50));
        runs(page, "APPLICATION", "1.5.0", "1 hour", 25, 1, ms(10), ms(90));

        read(COMPARE + "&source=APPLICATION")
                .andExpect(jsonPath("$.evidence").value("MEASURED_IN_USE"))
                .andExpect(jsonPath("$.works[0].database.verdict").value("IMPROVES"))
                .andExpect(jsonPath("$.works[0].response.verdict").value("DEGRADES"))
                .andExpect(jsonPath("$.works[0].verdict").value("DEGRADES"));
    }

    @Test
    void withoutAResponseTimeTheDatabaseDecides() throws Exception {
        long other = endpoint("OTHER ImportRunner.run");
        runs(other, "APPLICATION", "1.4.0", "2 hours", 25, 11, ms(30), "NULL");
        runs(other, "APPLICATION", "1.5.0", "1 hour", 25, 1, ms(10), "NULL");

        read(COMPARE + "&source=APPLICATION")
                .andExpect(jsonPath("$.works[0].before.responseMs").doesNotExist())
                .andExpect(jsonPath("$.works[0].response").doesNotExist())
                .andExpect(jsonPath("$.works[0].verdict").value("IMPROVES"));
    }

    @Test
    void fewRunsGiveFiguresButNoVerdict() throws Exception {
        long page = endpoint("GET /orders");
        runs(page, "TESTS", "1.4.0", "2 hours", 19, 11, ms(30), ms(50));
        runs(page, "TESTS", "1.5.0", "1 hour", 25, 1, ms(10), ms(20));

        read(COMPARE + "&source=TESTS")
                .andExpect(jsonPath("$.works[0].before.runs").value(19))
                .andExpect(jsonPath("$.works[0].statements").value("FEWER"))
                .andExpect(jsonPath("$.works[0].response").doesNotExist())
                .andExpect(jsonPath("$.works[0].verdict").doesNotExist());
    }

    @Test
    void workWithoutSqlIsComparedByItsResponseTime() throws Exception {
        long page = endpoint("GET /health");
        runs(page, "TESTS", "1.4.0", "2 hours", 25, 0, "0", ms(5));
        runs(page, "TESTS", "1.5.0", "1 hour", 25, 0, "0", ms(5));

        read(COMPARE + "&source=TESTS")
                .andExpect(jsonPath("$.works[0].statements").value("SAME"))
                .andExpect(jsonPath("$.works[0].database").doesNotExist())
                .andExpect(jsonPath("$.works[0].verdict").value("NEUTRAL"));
    }

    @Test
    void workThatOnlyOneVersionRanIsListedLast() throws Exception {
        long orders = endpoint("GET /orders");
        runs(orders, "TESTS", "1.4.0", "2 hours", 25, 3, ms(10), ms(20));
        runs(orders, "TESTS", "1.5.0", "1 hour", 25, 3, ms(10), ms(20));
        runs(endpoint("GET /a-new"), "TESTS", "1.5.0", "1 hour", 25, 3, ms(10), ms(20));
        runs(endpoint("JOB InvoiceJob.sendPending"), "TESTS", "1.4.0", "1 hour", 25, 3, ms(10), ms(20));

        read(COMPARE + "&source=TESTS")
                .andExpect(jsonPath("$.works[*].name").value(contains("GET /orders", "GET /a-new",
                        "JOB InvoiceJob.sendPending")))
                .andExpect(jsonPath("$.works[1].before").doesNotExist())
                .andExpect(jsonPath("$.works[1].statements").doesNotExist())
                .andExpect(jsonPath("$.works[2].after").doesNotExist());
    }

    @Test
    void anUnknownVersionHasNoRunsAndMissingParametersAreRefused() throws Exception {
        read(COMPARE + "&source=TESTS").andExpect(status().isOk())
                .andExpect(jsonPath("$.before.runs").value(0))
                .andExpect(jsonPath("$.before.firstRunAt").doesNotExist())
                .andExpect(jsonPath("$.works").value(hasSize(0)));
        read("/versions").andExpect(jsonPath("$.items").value(hasSize(0)));
        read(COMPARE + "&source=ALL").andExpect(status().isUnprocessableContent());
        read("/version-comparison?before=1.4.0&source=TESTS").andExpect(status().is4xxClientError());
        project = 987_654_321L;
        read("/versions").andExpect(status().isNotFound());
        read(COMPARE + "&source=TESTS").andExpect(status().isNotFound());
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(URI.create("/api/v1/projects/" + project + path))
                .with(SignedIn.as(developer, PlatformRole.DEVELOPER)));
    }

    private long endpoint(String name) {
        return fixtures.admin().queryForObject("INSERT INTO endpoint (project_id, name) VALUES (?, ?) RETURNING id",
                Long.class, project, name);
    }

    /** Milliseconds as an SQL expression in nanoseconds that varies by at most 2 % between the runs. */
    private static String ms(int mean) {
        return "(" + mean + " * (1000000 + (g % 5 - 2) * 10000))";
    }

    /** Runs as the ingest service stores them; times are fixed SQL expressions of this class. */
    private void runs(long endpoint, String source, String version, String age, int count, int statements,
            String databaseNs, String durationNs) {
        fixtures.admin().update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                           database_ns, statement_count, app_version)
                SELECT ?, 'r-' || gen_random_uuid(), ?, ?, now() - interval '%s', %s, %s, ?, ?
                  FROM generate_series(1, ?) AS g""".formatted(age, durationNs, databaseNs), project, endpoint, source,
                statements, version, count);
    }
}
