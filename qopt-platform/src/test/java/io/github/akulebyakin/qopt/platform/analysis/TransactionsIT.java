package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

/**
 * Transaction boundaries (docs/database/design.md section 4, GitHub issue #51): an ingest batch is stored completely
 * or not at all, including the shared SQL texts, fingerprints, endpoints and code locations it would have created;
 * an analysis run that fails after writing problems leaves nothing of that run. Needs Docker.
 */
class TransactionsIT extends AbstractPostgresIT {

    static final List<String> WORKLOAD_TABLES = List.of("ingest_batch", "statement_event", "statement_text",
            "query_fingerprint", "endpoint", "code_location");
    static final List<String> ANALYSIS_TABLES = List.of("analysis_run", "problem", "problem_detection",
            "n_plus_one_evidence", "full_scan_evidence", "recommendation", "orm_fix_recommendation",
            "index_recommendation", "recommendation_status_history");

    private Map<String, Integer> counts(List<String> tables) {
        Map<String, Integer> counts = new TreeMap<>();
        tables.forEach(t -> counts.put(t, count(t)));
        return counts;
    }

    @Test
    void ingestBatchWithOneInvalidStatementStoresNothing() throws Exception {
        String token = registerProject("petclinic");
        SpikeBatches s = SpikeBatches.start();
        ingest(token, SpikeBatches.ownerPage(s, "req-1"));
        Map<String, Integer> before = counts(WORKLOAD_TABLES);

        // a new batch with new SQL, endpoint and location; its last statement is invalid (blank endpoint)
        EventBatch valid = SpikeBatches.ownerList(s, "req-2", 3, 3, 3);
        List<StatementEvent> statements = new ArrayList<>(valid.statements());
        StatementEvent last = statements.remove(statements.size() - 1);
        statements.add(new StatementEvent(last.requestId(), " ", last.startedAtEpochMillis(), last.durationNanos(),
                last.sql(), last.params(), last.location(), last.batchSize(), last.success()));
        // the ingest service refuses it with 400 before storing (qopt-ingest); here the database check refuses it
        assertThatThrownBy(() -> ingest(token, new EventBatch(valid.protocolVersion(), valid.appName(),
                valid.collectorVersion(), valid.sentAtEpochMillis(), 0, statements)))
                .isInstanceOf(DataAccessException.class);
        assertThat(counts(WORKLOAD_TABLES)).isEqualTo(before);

        // the same batch rejected by the database itself after the shared rows were already written
        adminJdbc.execute("ALTER TABLE statement_event ADD CONSTRAINT it_reject_last CHECK (request_id <> 'req-3')"
                + " NOT VALID");
        try {
            StatementEvent rejected = valid.statements().get(valid.statements().size() - 1);
            List<StatementEvent> withRejected = new ArrayList<>(valid.statements().subList(0,
                    valid.statements().size() - 1));
            withRejected.add(new StatementEvent("req-3", rejected.endpoint(), rejected.startedAtEpochMillis(),
                    rejected.durationNanos(), "select 'only in the rejected batch' from pets where id = ?",
                    rejected.params(), rejected.location(), 1, true));
            assertThatThrownBy(() -> ingest(token, new EventBatch(valid.protocolVersion(), valid.appName(),
                    valid.collectorVersion(), valid.sentAtEpochMillis(), 0, withRejected)))
                    .isInstanceOf(DataAccessException.class);
        } finally {
            adminJdbc.execute("ALTER TABLE statement_event DROP CONSTRAINT it_reject_last");
        }
        assertThat(counts(WORKLOAD_TABLES)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM statement_text WHERE normalized_sql LIKE '%rejected%'",
                Integer.class)).isZero();
    }

    @Test
    void analysisRunThatFailsAfterWritingProblemsLeavesNothingOfThatRun() throws Exception {
        String token = registerProject("petclinic");
        SpikeBatches s = SpikeBatches.start();
        ingest(token, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2));
        ingest(token, SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3));
        long projectId = jdbc.queryForObject("SELECT id FROM project", Long.class);
        Map<String, Integer> before = counts(ANALYSIS_TABLES);

        // problems and their detections are written first; the recommendation insert then fails
        adminJdbc.execute("ALTER TABLE recommendation ADD CONSTRAINT it_reject_all CHECK (false) NOT VALID");
        boolean failed;
        try {
            // the database error reaches the servlet container (500) or MockMvc as an exception
            failed = mvc.perform(post("/api/v1/projects/" + projectId + "/analysis")
                    .with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())).andReturn().getResponse()
                    .getStatus() >= 500;
        } catch (jakarta.servlet.ServletException e) {
            assertThat(e).rootCause().hasMessageContaining("it_reject_all");
            failed = true;
        } finally {
            adminJdbc.execute("ALTER TABLE recommendation DROP CONSTRAINT it_reject_all");
        }
        assertThat(failed).isTrue();
        assertThat(counts(ANALYSIS_TABLES)).isEqualTo(before);

        // without the fault the same run stores its problem, detection, evidence and fix
        mvc.perform(post("/api/v1/projects/" + projectId + "/analysis").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD))
                .with(csrf())).andExpect(status().isOk());
        assertThat(count("problem")).isEqualTo(1);
        assertThat(count("problem_detection")).isEqualTo(1);
        assertThat(count("orm_fix_recommendation")).isEqualTo(1);
    }
}
