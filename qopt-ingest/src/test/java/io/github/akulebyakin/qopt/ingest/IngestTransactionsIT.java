package io.github.akulebyakin.qopt.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import io.github.akulebyakin.qopt.ingest.batch.TestBatches;
import io.github.akulebyakin.qopt.ingest.testsupport.AbstractIngestIT;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Transaction boundaries of an ingest batch (docs/database/design.md section 4, issue #51), moved from the retired
 * qopt-platform ({@code TransactionsIT}, {@code WorkloadMigrationIT}) in step B11: a batch that the database refuses
 * after the shared rows (SQL texts, fingerprints, endpoints, code locations) were written leaves nothing behind, and
 * parallel batches with shared SQL create no duplicate shared rows. Needs Docker.
 */
class IngestTransactionsIT extends AbstractIngestIT {

    static final List<String> WORKLOAD_TABLES = List.of("ingest_batch", "statement_event", "statement_text",
            "query_fingerprint", "endpoint", "code_location");

    static final CodeLocation VET_LIST = new CodeLocation(
            "org.springframework.samples.petclinic.vet.VetController", "showVetList", 71);

    @Autowired
    JsonMapper json;

    private Map<String, Integer> counts() {
        Map<String, Integer> counts = new TreeMap<>();
        WORKLOAD_TABLES.forEach(t -> counts.put(t, count(t)));
        return counts;
    }

    private static StatementEvent statement(String requestId, String endpoint, String sql, CodeLocation location) {
        return new StatementEvent(requestId, endpoint, 1793567999130L, 50_000L, sql, List.of(), location, 1, true);
    }

    /** Four batches whose statements share SQL texts, endpoints and code locations. */
    private static List<EventBatch> sharedBatches() {
        List<EventBatch> batches = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String request = "req-" + i;
            batches.add(TestBatches.batch(List.of(TestBatches.ownersStatement(request),
                    TestBatches.visitsStatement(request),
                    statement(request, "GET /vets", "select v1_0.id from vets v1_0", VET_LIST),
                    statement(request, i % 2 == 0 ? "GET /vets" : "GET /owners",
                            "select s1_0.vet_id from vet_specialties s1_0 where s1_0.vet_id=?", VET_LIST))));
        }
        return batches;
    }

    @Test
    void batchRefusedByTheDatabaseAfterSharedRowsWereWrittenStoresNothing() {
        String key = newKey();
        createProject("petclinic", key);
        assertThat(ingest(key, json.writeValueAsString(TestBatches.twoStatements())).statusCode()).isEqualTo(202);
        Map<String, Integer> before = counts();

        // new SQL, endpoint and code location first; the database refuses the last statement of the batch
        adminJdbc.execute("ALTER TABLE statement_event ADD CONSTRAINT it_reject_last CHECK (request_id <> 'req-3')"
                + " NOT VALID");
        try {
            EventBatch refused = TestBatches.batch(List.of(
                    statement("req-2", "GET /vets", "select 'only in the refused batch' from vets", VET_LIST),
                    statement("req-3", "GET /vets", "select 'also only in the refused batch' from vets", VET_LIST)));
            HttpResponse<String> response = ingest(key, json.writeValueAsString(refused));
            assertThat(response.statusCode()).isGreaterThanOrEqualTo(500);
        } finally {
            adminJdbc.execute("ALTER TABLE statement_event DROP CONSTRAINT it_reject_last");
        }
        assertThat(counts()).isEqualTo(before);
        assertThat(adminJdbc.queryForObject(
                "SELECT count(*) FROM statement_text WHERE normalized_sql LIKE '%refused batch%'", Integer.class))
                .isZero();
    }

    @Test
    void parallelIngestsOfBatchesWithSharedSqlCreateNoDuplicates() throws Exception {
        String key = newKey();
        createProject("petclinic", key);
        List<EventBatch> batches = IntStream.range(0, 8).mapToObj(i -> sharedBatches().get(i % 4)).toList();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Integer>> calls = batches.stream()
                    .<Callable<Integer>>map(b -> () -> ingest(key, json.writeValueAsString(b)).statusCode()).toList();
            for (Future<Integer> status : pool.invokeAll(calls)) {
                assertThat(status.get()).isEqualTo(202);
            }
        } finally {
            pool.shutdown();
        }
        assertThat(count("ingest_batch")).isEqualTo(8);
        assertThat(count("statement_event")).isEqualTo(32);
        long distinctSql = sharedBatches().stream().flatMap(b -> b.statements().stream()).map(StatementEvent::sql)
                .distinct().count();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM statement_text", Long.class)).isEqualTo(distinctSql);
        assertThat(adminJdbc.queryForObject("SELECT count(*) - count(DISTINCT normalized_sql) FROM statement_text",
                Integer.class)).isZero();
        assertThat(adminJdbc.queryForObject("SELECT count(*) - count(DISTINCT fingerprint) FROM query_fingerprint",
                Integer.class)).isZero();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM endpoint", Integer.class)).isEqualTo(2);
        assertThat(adminJdbc.queryForObject("""
                SELECT count(*) FROM (SELECT DISTINCT class_name, method_name, line_number FROM code_location) d""",
                Integer.class)).isEqualTo(count("code_location")).isEqualTo(2);
    }
}
