package io.github.akulebyakin.qopt.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.events.ProjectKeyRotated;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.ingest.batch.TestBatches;
import io.github.akulebyakin.qopt.ingest.testsupport.AbstractIngestIT;
import io.github.akulebyakin.qopt.ingest.testsupport.EventProbe;
import io.github.akulebyakin.qopt.ingest.testsupport.TableScanner;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.RunOutcome;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Step B4 acceptance (docs/backend/implementation-plan.md): the ingest service end to end on PostgreSQL, Kafka and
 * Redis, called over HTTP like a collector. Needs Docker.
 */
@ExtendWith(OutputCaptureExtension.class)
class IngestIT extends AbstractIngestIT {

    /** How long a test waits to be sure that no (further) event was published. */
    private static final Duration QUIET = Duration.ofSeconds(3);
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    JsonMapper json;

    private String body(Object batch) {
        return json.writeValueAsString(batch);
    }

    @Test
    void validBatchIsStoredAndExactlyOneEventIsPublished(CapturedOutput output) {
        String key = newKey();
        long projectId = createProject("petclinic", key);

        List<ConsumerRecord<String, String>> events;
        long batchId;
        try (EventProbe probe = EventProbe.open(kafkaBootstrapServers(), Topics.INGEST_BATCH_RECEIVED)) {
            HttpResponse<String> response = ingest(key, body(TestBatches.twoStatements()));
            assertThat(response.statusCode()).isEqualTo(202);
            JsonNode answer = json.readTree(response.body());
            assertThat(answer.get("statements").asInt()).isEqualTo(2);
            batchId = answer.get("batchId").asLong();

            probe.awaitAtLeast(1, TIMEOUT);
            events = probe.pollFor(QUIET);
        }

        // rows
        Map<String, Object> batch = adminJdbc.queryForMap("SELECT * FROM ingest_batch");
        assertThat(batch).containsEntry("id", batchId)
                .containsEntry("project_id", projectId)
                .containsEntry("app_name", "petclinic")
                .containsEntry("collector_version", "0.1.0")
                .containsEntry("dropped_events", 3L)
                .containsEntry("statement_count", 2)
                .containsEntry("protocol_version", 1);
        assertThat(count("statement_event")).isEqualTo(2);
        Map<String, Object> owners = adminJdbc.queryForMap("""
                SELECT e.request_id, e.duration_ns, e.batch_size, e.success, n.name AS endpoint,
                       l.class_name, l.method_name, l.line_number, e.params->0->>'jdbcType' AS jdbc_type,
                       e.params->0->>'trailingWildcard' AS trailing, f.fingerprint_sql,
                       (extract(epoch FROM e.started_at) * 1000)::bigint AS started_ms
                FROM statement_event e
                JOIN statement_text t ON t.id = e.statement_text_id
                JOIN query_fingerprint f ON f.id = t.fingerprint_id
                LEFT JOIN endpoint n ON n.id = e.endpoint_id
                LEFT JOIN code_location l ON l.id = e.code_location_id
                WHERE t.normalized_sql = ?""", TestBatches.OWNERS_SQL);
        assertThat(owners).containsEntry("request_id", "6f1c2a")
                .containsEntry("duration_ns", 412_000L)
                .containsEntry("endpoint", "GET /owners")
                .containsEntry("class_name", "org.springframework.samples.petclinic.owner.OwnerController")
                .containsEntry("method_name", "processFindForm")
                .containsEntry("line_number", 112)
                .containsEntry("jdbc_type", "VARCHAR")
                .containsEntry("trailing", "true")
                .containsEntry("batch_size", 1)
                .containsEntry("success", true)
                .containsEntry("started_ms", 1793567999120L)
                .containsEntry("fingerprint_sql", TestBatches.OWNERS_SQL);

        // exactly one event, keyed by the project, naming the stored batch
        assertThat(events).hasSize(1);
        ConsumerRecord<String, String> record = events.getFirst();
        assertThat(record.key()).isEqualTo(Long.toString(projectId));
        JsonNode event = json.readTree(record.value());
        assertThat(event.get("projectId").asLong()).isEqualTo(projectId);
        assertThat(event.get("batchId").asLong()).isEqualTo(batchId);
        assertThat(event.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(event.get("eventId").asString()).isNotBlank();
        assertThat(record.headers().lastHeader("__TypeId__")).as("no type headers (ADR 0018)").isNull();
        assertThat(record.headers().lastHeader("traceparent")).as("trace context (ADR 0023)").isNotNull();

        // the key cache holds the digest, never the key
        try (var connection = redis.getConnection()) {
            Set<byte[]> keys = connection.keyCommands().keys("qopt:ingest:projectByKeyDigest::*".getBytes());
            assertThat(keys).hasSize(1);
            assertThat(new String(keys.iterator().next())).doesNotContain(key);
        }

        // structured log lines with counts only
        assertThat(output.getAll()).contains("\"message\":\"Ingest batch stored: project=" + projectId)
                .containsPattern("\"message\":\"Ingest batch stored: [^\"]*\",\"traceId\":\"[0-9a-f]{32}\"")
                .doesNotContain("owners o1_0")
                .doesNotContain(key);
    }

    /** The hourly totals must equal what the owner's function computes from the rows. */
    private void hourlyTotalsEqualTheRows(long projectId) {
        String totals = "SELECT * FROM endpoint_hourly WHERE project_id = ? ORDER BY hour, endpoint_id, source,"
                + " duration_bucket";
        List<Map<String, Object>> incremental = adminJdbc.queryForList(totals, projectId);
        assertThat(incremental).isNotEmpty();
        adminJdbc.query("SELECT rebuild_endpoint_hourly(?)", rs -> { }, projectId);
        assertThat(adminJdbc.queryForList(totals, projectId)).isEqualTo(incremental);
        queryTotalsEqualTheRows(projectId);
    }

    /** The same for the totals per query (ADR 0112). */
    private void queryTotalsEqualTheRows(long projectId) {
        String queries = "SELECT to_jsonb(q) - 'id' FROM query_hourly q WHERE project_id = ? ORDER BY 1";
        List<String> added = adminJdbc.queryForList(queries, String.class, projectId);
        adminJdbc.query("SELECT rebuild_query_hourly(?)", rs -> { }, projectId);
        assertThat(adminJdbc.queryForList(queries, String.class, projectId)).isEqualTo(added);
    }

    @Test
    void statementsAreAddedToTheHourlyTotalsOfTheirQuery() {
        String key = newKey();
        long projectId = createProject("petclinic-queries", key);
        StatementEvent s = TestBatches.ownersStatement("r1");
        StatementEvent failed = new StatementEvent("r2", s.endpoint(), s.startedAtEpochMillis(), s.durationNanos(),
                s.sql(), s.params(), s.location(), s.batchSize(), false, 3L, null, null);
        // neither a request nor a place in the code
        StatementEvent startUp = new StatementEvent(null, null, s.startedAtEpochMillis(), 7_000_000, s.sql(),
                s.params(), null, s.batchSize(), true, null, null, null);

        for (int i = 0; i < 2; i++) {
            assertThat(ingest(key, body(new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0,
                    List.of(s, failed, startUp), TrafficSource.TESTS, List.of()))).statusCode()).isEqualTo(202);
        }

        assertThat(adminJdbc.queryForList("""
                SELECT concat_ws(' ', coalesce(e.name, '-'), l.line_number, h.source, h.executions, h.failed,
                                 h.duration_ns, h.min_duration_ns, h.max_duration_ns, h.rows_read, h.rows_counted)
                  FROM query_hourly h
                  LEFT JOIN endpoint e ON e.id = h.endpoint_id
                  LEFT JOIN code_location l ON l.id = h.code_location_id
                 WHERE h.project_id = ? ORDER BY 1""", String.class, projectId)).containsExactlyInAnyOrder(
                "- TESTS 2 0 14000000 7000000 7000000 0 0",
                "GET /owners 112 TESTS 4 2 1648000 412000 412000 6 2");
        queryTotalsEqualTheRows(projectId);
    }

    @Test
    void requestsAreStoredOnceAndAddedToTheHourlyTotals() {
        String key = newKey();
        long projectId = createProject("petclinic-requests", key);
        RequestEvent slow = new RequestEvent("r1", "GET /owners", 1793567999120L, 40_000_000, 30_000_000, 21);
        RequestEvent noSql = new RequestEvent("r2", "GET /", 1793567999120L, 2_000_000, 0, 0);
        RequestEvent later = new RequestEvent("r3", "GET /owners", 1793567999120L, 41_000_000, 10_000_000, 1);

        // without a single statement: stored, not a heartbeat
        assertThat(ingest(key, body(batch(TrafficSource.TESTS, slow, noSql))).statusCode()).isEqualTo(202);
        assertThat(ingest(key, body(batch(TrafficSource.TESTS, later, slow))).statusCode()).isEqualTo(202);
        assertThat(ingest(key, body(batch(TrafficSource.APPLICATION, new RequestEvent("r4", "GET /owners",
                1793567999120L, 5_000_000, 1_000_000, 1)))).statusCode()).isEqualTo(202);

        assertThat(adminJdbc.queryForList("SELECT e.name FROM request_event r JOIN endpoint e ON e.id = r.endpoint_id"
                + " ORDER BY r.request_id", String.class))
                .containsExactly("GET /owners", "GET /", "GET /owners", "GET /owners");
        assertThat(adminJdbc.queryForMap("""
                SELECT sum(requests)::int AS requests, sum(duration_ns)::bigint AS duration,
                       sum(database_ns)::bigint AS database, sum(statement_count)::int AS statements
                  FROM endpoint_hourly h JOIN endpoint e ON e.id = h.endpoint_id
                 WHERE e.name = 'GET /owners' AND source = 'TESTS'"""))
                .containsEntry("requests", 2).containsEntry("duration", 81_000_000L)
                .containsEntry("database", 40_000_000L).containsEntry("statements", 22);
        hourlyTotalsEqualTheRows(projectId);
        assertThat(adminJdbc.queryForObject("SELECT last_data_at IS NOT NULL FROM collector_contact"
                + " WHERE project_id = ?", Boolean.class, projectId)).isTrue();
    }

    /** ADR 0113: outcomes are kept per run and in the totals; of a topic only the last reading is kept. */
    @Test
    void outcomesOfRunsAndTheKafkaLagAreStored() {
        String key = newKey();
        long projectId = createProject("petclinic-outcomes", key);
        ingest(key, body(batch(TrafficSource.APPLICATION,
                run("h1", "GET /owners", new RunOutcome(false, 200, null, null)),
                run("h2", "GET /owners", new RunOutcome(true, 503, null, null)),
                run("a1", "ACTIVITY Billing/Send", new RunOutcome(true, null, 1, 20_000_000L)),
                run("a2", "ACTIVITY Billing/Send", new RunOutcome(false, null, 2, 40_000_000L)),
                run("h3", "GET /owners", null))));
        // sent again: nothing is counted twice
        ingest(key, body(batch(TrafficSource.APPLICATION, run("h2", "GET /owners", new RunOutcome(true, 503, null, null)))));

        assertThat(adminJdbc.queryForList("SELECT concat_ws(' ', request_id, failed, http_status, attempt, waited_ns)"
                + " FROM request_event ORDER BY request_id", String.class))
                .containsExactly("a1 t 1 20000000", "a2 f 2 40000000", "h1 f 200", "h2 t 503", "h3");
        assertThat(adminJdbc.queryForList("""
                SELECT concat_ws(' ', e.name, sum(requests), sum(outcomes), sum(failed), sum(retried), sum(waits),
                                 sum(waited_ns))
                  FROM endpoint_hourly h JOIN endpoint e ON e.id = h.endpoint_id
                 GROUP BY e.name ORDER BY e.name""", String.class))
                .containsExactly("ACTIVITY Billing/Send 2 2 1 1 2 60000000", "GET /owners 3 2 1 0 0 0");
        hourlyTotalsEqualTheRows(projectId);

        ingest(key, body(TestBatches.queues(List.of(new QueueLag("billing", "orders", 12), new QueueLag("billing", "mail", 1)))));
        ingest(key, body(TestBatches.queues(List.of(new QueueLag("billing", "orders", 30)))));
        assertThat(adminJdbc.queryForList("SELECT concat_ws(' ', consumer_group, topic, messages) FROM kafka_lag"
                + " WHERE project_id = ? ORDER BY topic", String.class, projectId))
                .containsExactly("billing mail 1", "billing orders 30");
    }

    private static RequestEvent run(String id, String endpoint, RunOutcome outcome) {
        return new RequestEvent(id, endpoint, 1793567999120L, 40_000_000, 30_000_000, 1, null, outcome);
    }

    @Test
    void requestsOfAnOldCollectorAreSummedUpFromTheirStatementsAcrossBatches() {
        String key = newKey();
        long projectId = createProject("petclinic-old-collector", key);

        ingest(key, body(TestBatches.batch(List.of(TestBatches.ownersStatement("r1")))));
        ingest(key, body(TestBatches.batch(List.of(TestBatches.visitsStatement("r1"),
                TestBatches.visitsStatement("r2")))));

        assertThat(adminJdbc.queryForList("SELECT request_id, source, duration_ns, database_ns, statement_count"
                + " FROM request_event ORDER BY request_id")).satisfiesExactly(
                r1 -> assertThat(r1).containsEntry("source", "APPLICATION").containsEntry("duration_ns", null)
                        .containsEntry("database_ns", 507_000L).containsEntry("statement_count", 2),
                r2 -> assertThat(r2).containsEntry("database_ns", 95_000L).containsEntry("statement_count", 1));
        assertThat(adminJdbc.queryForMap("SELECT duration_bucket::int AS bucket, requests, database_ns"
                + " FROM endpoint_hourly")).containsEntry("bucket", -1).containsEntry("requests", 2L)
                .containsEntry("database_ns", 602_000L);
        hourlyTotalsEqualTheRows(projectId);
    }

    @Test
    void runsOfUnknownWorkAreSummedUpBesideTheReportedRequests() {
        String key = newKey();
        long projectId = createProject("petclinic-background", key);
        StatementEvent s = TestBatches.ownersStatement("c1");
        StatementEvent other = new StatementEvent("c1", "OTHER ReportThread.run", s.startedAtEpochMillis(),
                s.durationNanos(), s.sql(), s.params(), s.location(), s.batchSize(), s.success(), 750L, 700L, 2);

        ingest(key, body(new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0,
                List.of(other, TestBatches.ownersStatement("r9")), TrafficSource.APPLICATION, List.of(new RequestEvent(
                "j1", "JOB InvoiceJob.sendPending", 1793567999120L, 1_540_000_000L, 30_000_000, 21,
                new ConnectionUse(1_500_000_000L, 20_000_000, 1_400_000_000L, 1793567999150L, true))))));

        assertThat(adminJdbc.queryForList("SELECT rows_read FROM statement_event WHERE project_id = ? ORDER BY id",
                Long.class, projectId)).containsExactly(750L, null);
        assertThat(adminJdbc.queryForList("SELECT rows_repeated FROM statement_event WHERE project_id = ? ORDER BY id",
                Long.class, projectId)).containsExactly(700L, null);
        assertThat(adminJdbc.queryForList("SELECT transaction_no FROM statement_event WHERE project_id = ? ORDER BY id",
                Integer.class, projectId)).containsExactly(2, null);
        assertThat(adminJdbc.queryForList("""
                SELECT concat_ws(' ', request_id, connection_ns, connection_database_ns, idle_ns,
                                 (extract(epoch FROM idle_since) * 1000)::bigint, idle_in_transaction) FROM request_event ORDER BY 1""", String.class))
                .containsExactly("c1", "j1 1500000000 20000000 1400000000 1793567999150 t");
        // r9 belongs to a request that the collector reports when it ends
        assertThat(adminJdbc.queryForList("""
                SELECT r.request_id || ' ' || e.kind || ' ' || (r.duration_ns IS NULL) FROM request_event r
                JOIN endpoint e ON e.id = r.endpoint_id ORDER BY 1""", String.class))
                .containsExactly("c1 OTHER true", "j1 JOB false");
        hourlyTotalsEqualTheRows(projectId);
    }

    @Test
    void requestsKeepTheVersionOfTheApplication() {
        String key = newKey();
        createProject("petclinic-versions", key);
        RequestEvent before = new RequestEvent("r1", "GET /owners", 1793567999120L, 40_000_000, 20_000_000, 11);
        RequestEvent after = new RequestEvent("r2", "GET /owners", 1793567999120L, 30_000_000, 10_000_000, 2);
        RequestEvent unknown = new RequestEvent("r3", "GET /owners", 1793567999120L, 30_000_000, 10_000_000, 2);

        assertThat(ingest(key, body(version("1.4.0", before))).statusCode()).isEqualTo(202);
        assertThat(ingest(key, body(version("1.5.0", after))).statusCode()).isEqualTo(202);
        assertThat(ingest(key, body(version(null, unknown))).statusCode()).isEqualTo(202);

        assertThat(adminJdbc.queryForList("SELECT app_version FROM request_event ORDER BY request_id", String.class))
                .containsExactly("1.4.0", "1.5.0", null);
    }

    private static EventBatch version(String version, RequestEvent request) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, List.of(),
                TrafficSource.TESTS, List.of(request), version);
    }

    private static EventBatch batch(TrafficSource source, RequestEvent... requests) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, List.of(), source,
                List.of(requests));
    }

    @Test
    void mappingReportIsStoredAsReceived() {
        String key = newKey();
        long projectId = createProject("petclinic-mapping", key);

        HttpResponse<String> response = postMapping(key, body(TestBatches.mappingReport()));

        assertThat(response.statusCode()).isEqualTo(202);
        Map<String, Object> row = adminJdbc.queryForMap(
                "SELECT project_id, app_name, orm_version, entity_count, report->'settings'->>'hibernate.jdbc.batch_size'"
                        + " AS batch_size, report->'entities'->0->>'idGeneration' AS id_generation FROM mapping_report");
        assertThat(row).containsEntry("project_id", projectId)
                .containsEntry("app_name", "petclinic")
                .containsEntry("orm_version", "Hibernate 6.6.53.Final")
                .containsEntry("entity_count", 1)
                .containsEntry("batch_size", "20")
                .containsEntry("id_generation", "IDENTITY");
    }

    @Test
    void versionTestIsStoredWithTheFingerprintsOfRecordedStatements() {
        String key = newKey();
        long projectId = createProject("petclinic-versions", key);

        HttpResponse<String> response = post(Protocol.VERSION_TEST_PATH, key, body(TestBatches.versionTest()));

        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).startsWith("{\"versionTestId\":");
        Map<String, Object> row = adminJdbc.queryForMap("""
                SELECT project_id, before_version, after_version, measure, scenario, outcome,
                       changed_fingerprints[1] AS fingerprint, report->'after'->>'statementsPerRun' AS statements
                  FROM version_test""");
        assertThat(row).containsEntry("project_id", projectId)
                .containsEntry("before_version", "1.4.0")
                .containsEntry("after_version", "1.5.0")
                .containsEntry("measure", "GET /owners/{ownerId}")
                .containsEntry("scenario", "Open an owner")
                .containsEntry("outcome", "SLOWER")
                // a list of another length is the same query
                .containsEntry("fingerprint", StatementFingerprint.of("select * from visits where pet_id in (?)"))
                .containsEntry("statements", "14.0");
    }

    @Test
    void versionTestOutsideTheContractOrWithoutAKeyIsRefused() {
        String key = newKey();
        createProject("petclinic-versions-refused", key);
        String valid = body(TestBatches.versionTest());

        assertThat(post(Protocol.VERSION_TEST_PATH, newKey(), valid).statusCode()).isEqualTo(401);
        // a field outside the contract could carry a value
        assertThat(post(Protocol.VERSION_TEST_PATH, key, valid.replaceFirst("\\{", "{\"response\":\"x\",")).statusCode())
                .isEqualTo(400);
        assertThat(post(Protocol.VERSION_TEST_PATH, key, valid.replace("\"1.5.0\"", "\" \"")).body())
                .contains("afterVersion is blank");
        assertThat(post(Protocol.VERSION_TEST_PATH, key, "null").statusCode()).isEqualTo(400);
        assertThat(count("version_test")).isZero();
    }

    @Test
    void emptyBatchIsAHeartbeatAndABatchWithStatementsIsData() {
        String key = newKey();
        long projectId = createProject("petclinic", key);
        String heartbeat = body(new io.github.akulebyakin.qopt.protocol.EventBatch(
                io.github.akulebyakin.qopt.protocol.Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0,
                List.of()));

        assertThat(ingest(key, heartbeat).statusCode()).isEqualTo(202);
        assertThat(count("ingest_batch")).isZero();
        Map<String, Object> contact = adminJdbc.queryForMap(
                "SELECT last_seen_at, last_data_at FROM collector_contact WHERE project_id = ?", projectId);
        assertThat(contact.get("last_seen_at")).isNotNull();
        assertThat(contact.get("last_data_at")).isNull();

        assertThat(ingest(key, body(TestBatches.twoStatements())).statusCode()).isEqualTo(202);
        assertThat(adminJdbc.queryForObject("""
                SELECT last_data_at IS NOT NULL AND last_data_at = last_seen_at FROM collector_contact
                 WHERE project_id = ?""", Boolean.class, projectId)).isTrue();
    }

    @Test
    void requestsWithTheReplacedKeyAreCountedUntilTheNewKeyArrives() {
        String oldKey = newKey();
        long projectId = createProject("petclinic", oldKey);
        String newKey = newKey();
        replaceKey(projectId, newKey);
        adminJdbc.update("""
                INSERT INTO collector_contact (project_id, previous_token_sha256, previous_token_hint)
                VALUES (?, sha256(convert_to(?, 'UTF8')), ?)""", projectId, oldKey, oldKey.substring(39));
        String batch = body(TestBatches.twoStatements());

        assertThat(ingest(oldKey, batch).statusCode()).isEqualTo(401);
        assertThat(ingest(oldKey, batch).statusCode()).isEqualTo(401);
        assertThat(ingest(newKey(), batch).statusCode()).isEqualTo(401);
        assertThat(adminJdbc.queryForObject("SELECT rejected_count FROM collector_contact WHERE project_id = ?",
                Integer.class, projectId)).isEqualTo(2);

        assertThat(ingest(newKey, batch).statusCode()).isEqualTo(202);
        assertThat(adminJdbc.queryForObject("SELECT rejected_count FROM collector_contact WHERE project_id = ?",
                Integer.class, projectId)).isZero();
    }

    @Test
    void invalidKeyIs401NothingIsStoredAndNoEventIsPublished() {
        String key = newKey();
        createProject("petclinic", key);
        String batch = body(TestBatches.twoStatements());

        try (EventProbe probe = EventProbe.open(kafkaBootstrapServers(), Topics.INGEST_BATCH_RECEIVED)) {
            HttpResponse<String> unknown = ingest(newKey(), batch);
            assertThat(unknown.statusCode()).isEqualTo(401);
            assertThat(unknown.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
            assertThat(ingest("not-a-key", batch).statusCode()).isEqualTo(401);
            assertThat(ingest(null, batch).statusCode()).isEqualTo(401);
            assertThat(probe.pollFor(QUIET)).isEmpty();
            assertThat(count("ingest_batch")).isZero();
            assertThat(count("statement_event")).isZero();

            // positive control: the probe does see an event of a valid batch
            assertThat(ingest(key, batch).statusCode()).isEqualTo(202);
            assertThat(probe.awaitAtLeast(1, TIMEOUT)).hasSize(1);
        }
    }

    @Test
    void oversizedOrMalformedBatchIs400AndNothingIsStored() {
        String key = newKey();
        createProject("petclinic", key);

        try (EventProbe probe = EventProbe.open(kafkaBootstrapServers(), Topics.INGEST_BATCH_RECEIVED)) {
            HttpResponse<String> tooMany = ingest(key, body(TestBatches.withStatements(51)));
            assertThat(tooMany.statusCode()).isEqualTo(400);
            assertThat(tooMany.body()).contains("batch has 51 statements, limit is 50");
            String oversized = TestBatches.README_EXAMPLE.replace("\"appName\"",
                    "\"pad\": \"" + "x".repeat(65 * 1024) + "\", \"appName\"");
            HttpResponse<String> large = ingest(key, oversized);
            assertThat(large.statusCode()).isEqualTo(400);
            assertThat(large.body()).contains("request body larger than 65536 bytes");
            assertThat(ingest(key, "{\"protocolVersion\": 1, \"statements\": [{").statusCode()).isEqualTo(400);
            assertThat(ingest(key, TestBatches.README_EXAMPLE.replace("\"protocolVersion\": 1",
                    "\"protocolVersion\": 99")).statusCode()).isEqualTo(400);
            assertThat(probe.pollFor(QUIET)).isEmpty();
        }
        assertThat(count("ingest_batch")).isZero();
        assertThat(count("statement_event")).isZero();
    }

    @Test
    void rotatedKeyIsRefusedRightAfterTheEvent() throws Exception {
        String oldKey = newKey();
        long projectId = createProject("petclinic", oldKey);
        String batch = body(TestBatches.twoStatements());
        assertThat(ingest(oldKey, batch).statusCode()).isEqualTo(202); // digest now cached

        String newKey = newKey();
        replaceKey(projectId, newKey);
        // without the event the cached digest stays valid until the TTL ends (ADR 0022); this is the window the
        // event closes
        assertThat(ingest(oldKey, batch).statusCode()).isEqualTo(202);

        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaBootstrapServers()),
                new StringSerializer(), new StringSerializer())) {
            String event = json.writeValueAsString(ProjectKeyRotated.of(java.time.Instant.now(), projectId));
            producer.send(new ProducerRecord<>(Topics.PROJECT_KEY_ROTATED, Long.toString(projectId), event)).get();
        }

        // every poll that comes before the event is consumed is still accepted and stores a batch, so the number of
        // rows after the wait depends on timing; only the last two steps are counted
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100))
                .until(() -> ingest(oldKey, batch).statusCode() == 401);
        int before = count("ingest_batch");
        assertThat(ingest(oldKey, batch).statusCode()).isEqualTo(401);
        assertThat(ingest(newKey, batch).statusCode()).isEqualTo(202);
        assertThat(count("ingest_batch")).isEqualTo(before + 1);
    }

    @Test
    void databaseFailureIs500RollsBackPublishesNothingAndLogsNoSql(CapturedOutput output) {
        String key = newKey();
        createProject("petclinic", key);
        // a constraint that only the second statement's SQL text violates: the batch row is already inserted when
        // the database rejects the text
        adminJdbc.execute("ALTER TABLE statement_text ADD CONSTRAINT it_reject_visits"
                + " CHECK (normalized_sql NOT LIKE '%from visits%')");
        try (EventProbe probe = EventProbe.open(kafkaBootstrapServers(), Topics.INGEST_BATCH_RECEIVED)) {
            HttpResponse<String> response = ingest(key, body(TestBatches.twoStatements()));
            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.body()).contains("batch not stored");
            assertThat(probe.pollFor(QUIET)).isEmpty();
        } finally {
            adminJdbc.execute("ALTER TABLE statement_text DROP CONSTRAINT it_reject_visits");
        }
        assertThat(count("ingest_batch")).isZero();
        assertThat(count("statement_event")).isZero();
        assertThat(count("statement_text")).isZero();
        assertThat(count("query_fingerprint")).isZero();
        assertThat(output.getAll()).contains("Ingest batch not stored: project=")
                .doesNotContain("from visits")
                .doesNotContain("it_reject_visits")
                .doesNotContain(key);

        assertThat(ingest(key, body(TestBatches.twoStatements())).statusCode()).isEqualTo(202);
    }

    /**
     * NFR4 for this service: neither the tables nor the logs contain the project key or values that a broken or
     * malicious client put into a request. The positive control shows that the scan finds a marker that is present.
     * <p>
     * Limitation: a correct collector never sends values, so the scan guards against the service itself adding or
     * echoing them (the key, a rejected body, a parser message); the end-to-end NFR4 test with a target application
     * stays in the collector and platform tests.
     */
    @Test
    void nfr4NoKeyAndNoRawValueInTablesOrLogs(CapturedOutput output) {
        String key = newKey();
        createProject("petclinic", key);
        String marker = "qopt-raw-value-7c1e";

        assertThat(ingest(key, body(TestBatches.twoStatements())).statusCode()).isEqualTo(202);
        assertThat(ingest(key, TestBatches.README_EXAMPLE).statusCode()).isEqualTo(202);
        // a value outside the contract, a value in malformed JSON and a value in a too long field: all refused
        assertThat(ingest(key, TestBatches.README_EXAMPLE.replace("\"isNull\": false,",
                "\"isNull\": false, \"value\": \"" + marker + "\",")).statusCode()).isEqualTo(400);
        assertThat(ingest(key, "{\"protocolVersion\": \"" + marker).statusCode()).isEqualTo(400);
        assertThat(ingest(key, TestBatches.README_EXAMPLE.replace("\"GET /owners\"",
                "\"" + marker + "x".repeat(600) + "\"")).statusCode()).isEqualTo(400);
        assertThat(ingest(marker, TestBatches.README_EXAMPLE).statusCode()).isEqualTo(401);

        TableScanner scanner = new TableScanner(adminJdbc);
        assertThat(scanner.scannedColumns()).extracting(c -> c.table() + "." + c.column()).contains(
                "project.name", "ingest_batch.app_name", "statement_text.normalized_sql",
                "query_fingerprint.fingerprint_sql", "statement_event.params", "endpoint.name",
                "code_location.class_name");
        assertThat(scanner.scan(List.of(key, marker))).isEmpty();
        assertThat(output.getAll()).doesNotContain(key).doesNotContain(marker)
                .doesNotContain(TestBatches.OWNERS_SQL).doesNotContain("owners o1_0");

        // positive control: a marker that is present is found
        adminJdbc.update("UPDATE ingest_batch SET app_name = ? WHERE id = 1", marker);
        assertThat(scanner.scan(List.of(marker))).extracting(h -> h.column().table() + "." + h.column().column())
                .containsExactly("ingest_batch.app_name");
    }

    @Test
    void actuatorAndMetricsAreOnTheManagementPortOnly() {
        String key = newKey();
        createProject("petclinic", key);
        ingest(key, body(TestBatches.twoStatements()));
        ingest(key, "{");
        ingest(newKey(), "{}");

        HttpResponse<String> health = management("/actuator/health");
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"status\":\"UP\"");
        assertThat(management("/actuator/info").statusCode()).isEqualTo(200);
        String metrics = management("/actuator/prometheus").body();
        assertThat(metrics).containsPattern("qopt_ingest_batches_total\\{[^}]*result=\"accepted\"[^}]*\\} [1-9]")
                .containsPattern("qopt_ingest_batches_total\\{[^}]*result=\"rejected\"[^}]*\\} [1-9]")
                .containsPattern("qopt_ingest_batches_total\\{[^}]*result=\"unauthorized\"[^}]*\\} [1-9]")
                .contains("qopt_ingest_batches_total{result=\"failed\"")
                .containsPattern("qopt_ingest_statements_total [1-9]")
                .contains("qopt_events_publish_failures_total{")
                .contains("http_server_requests_seconds_bucket");
        // endpoints that are not exposed stay closed
        assertThat(management("/actuator/env").statusCode()).isIn(401, 404);

        // the application port serves the ingest endpoint and nothing else
        assertThat(get("/actuator/health").statusCode()).isEqualTo(401);
        assertThat(get("/").statusCode()).isEqualTo(401);
    }

    /**
     * Every service connects with its own role (ADR 0017), never as a superuser or the owner (moved from the retired
     * platform's DatabaseAccountIT in step B11).
     */
    @Test
    void serviceConnectsAsItsOwnRoleWithoutSuperuserRights() {
        assertThat(jdbc.queryForMap("""
                SELECT current_user::text AS role,
                       r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolbypassrls AS powerful,
                       has_schema_privilege('public', 'CREATE') AS creates_tables
                FROM pg_roles r WHERE r.rolname = current_user"""))
                .containsEntry("role", DB_INGEST_USER).containsEntry("powerful", false)
                .containsEntry("creates_tables", false);
    }
}
