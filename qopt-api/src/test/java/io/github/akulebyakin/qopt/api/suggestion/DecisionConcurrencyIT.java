package io.github.akulebyakin.qopt.api.suggestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Two tech leads decide on the same suggestion at the same moment (step B9 acceptance): exactly one decision is stored
 * (200) and the other gets 409 {@code DECISION_CONFLICT}, with one new history row.
 *
 * <p>To make the two requests overlap for certain, the test holds the row lock itself, sends both requests, waits
 * until both service transactions wait for that lock in PostgreSQL, and only then releases it. Without the
 * {@code PESSIMISTIC_WRITE} lock of the service, both would read the old status and both would answer 200.
 */
class DecisionConcurrencyIT extends AbstractApiIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();

    @Test
    void twoDecisionsAtOnceGiveOneSuccessAndOneConflict() throws Exception {
        Project project = FIXTURES.project("DONE");
        long problem = FIXTURES.problem(project, "FULL_SCAN", "select 1", 1, 0.1);
        long suggestion = FIXTURES.indexSuggestion(project, problem, "Index");
        FIXTURES.finishedVerification(project, suggestion, "IMPROVES", 0.5);
        long first = FIXTURES.user("Anna First", "TECH_LEAD");
        long second = FIXTURES.user("Boris Second", "TECH_LEAD");
        int historyBefore = historyRows(suggestion);

        List<MockHttpServletResponse> responses = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        SingleConnectionDataSource lockHolder = new SingleConnectionDataSource(ApiDatabase.jdbcUrl(),
                ApiDatabase.ADMIN_USER, ApiDatabase.ADMIN_PASSWORD, true);
        try (Connection connection = lockHolder.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement lock = connection.prepareStatement(
                    "SELECT id FROM recommendation WHERE id = ? FOR UPDATE")) {
                lock.setLong(1, suggestion);
                lock.executeQuery().close();
            }
            Future<MockHttpServletResponse> accept = pool.submit(() -> decide(suggestion, first,
                    "{\"decision\":\"ACCEPT\",\"expectedStatus\":\"VERIFIED\"}"));
            Future<MockHttpServletResponse> reject = pool.submit(() -> decide(suggestion, second,
                    "{\"decision\":\"REJECT\",\"reason\":\"Write cost is too high\",\"expectedStatus\":\"VERIFIED\"}"));
            awaitWaitingForTheLock(2);
            connection.commit();
            responses.add(accept.get(30, TimeUnit.SECONDS));
            responses.add(reject.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
            lockHolder.destroy();
        }

        List<Integer> statuses = responses.stream().map(MockHttpServletResponse::getStatus).sorted().toList();
        assertThat(statuses).containsExactly(200, 409);
        MockHttpServletResponse conflict = responses.stream().filter(r -> r.getStatus() == 409).findFirst()
                .orElseThrow();
        assertThat(conflict.getContentAsString()).contains("\"code\":\"DECISION_CONFLICT\"", "\"decidedBy\":",
                "\"decidedAt\":");
        assertThat(FIXTURES.status(suggestion)).isIn("ACCEPTED", "REJECTED");
        assertThat(historyRows(suggestion)).isEqualTo(historyBefore + 1);
    }

    private MockHttpServletResponse decide(long suggestionId, long userId, String body) throws Exception {
        return mvc.perform(post("/api/v1/suggestions/{suggestionId}/decision", suggestionId)
                        .with(SignedIn.as(userId, PlatformRole.TECH_LEAD)).with(SignedIn.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse();
    }

    /**
     * Waits until {@code count} lock requests are not granted. A transaction waiting for a row lock waits for the
     * holder's transaction ID or, behind another waiter, for the tuple; {@code pg_locks} shows both to every role.
     */
    private static void awaitWaitingForTheLock(int count) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            Integer waiting = FIXTURES.jdbc().queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted "
                    + "AND locktype IN ('transactionid', 'tuple')", Integer.class);
            if (waiting != null && waiting >= count) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("the two decisions did not both wait for the row lock");
    }

    private static int historyRows(long suggestionId) {
        return FIXTURES.jdbc().queryForObject("SELECT count(*) FROM recommendation_status_history "
                + "WHERE recommendation_id = ?", Integer.class, suggestionId);
    }
}
