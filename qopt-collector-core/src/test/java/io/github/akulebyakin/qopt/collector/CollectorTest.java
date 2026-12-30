package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.sample.SampleDao;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CollectorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<String> sent = new CopyOnWriteArrayList<>();
    private final List<StatementEvent> events = new CopyOnWriteArrayList<>();

    @AfterEach
    void clearRequest() {
        RequestContext.end();
    }

    @Test
    void markerValuesNeverAppearInSentJson() throws Exception {
        Collector collector = Collector.start(TestConfigs.config(100, 50, Duration.ofSeconds(30)), sent::add);
        SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));

        dao.findPerson();
        dao.findPersonInline();
        dao.insertBatch();
        assertThatThrownBy(dao::failing).isInstanceOf(SQLException.class).hasMessage("stub failure");
        collector.close(); // final flush

        String all = String.join("\n", sent);
        assertThat(sent).isNotEmpty();
        assertThat(all).doesNotContain(SampleDao.EMAIL, SampleDao.CARD, SampleDao.LONG_TEXT, "secret", "confidential",
                "example.org");
        // start of the card number; not inside another number, so timestamps such as ...84111 do not match
        assertThat(all).doesNotContainPattern("(?<![0-9])4111");
        JsonNode statements = MAPPER.readTree(sent.get(0)).get("statements");
        assertThat(statements).hasSize(4);
        assertThat(statements.get(0).get("sql").asText())
                .isEqualTo("select * from person where email = ? and card = ? and note = ? and id = ?");
        assertThat(statements.get(0).get("params")).hasSize(4);
        assertThat(statements.get(0).get("params").get(2).get("length").asText()).isEqualTo("LONGER");
        assertThat(statements.get(1).get("sql").asText())
                .isEqualTo("select * from person where email = ? and card = ? and note = ?  ");
    }

    @Test
    void buildsEventsWithLocationBatchSizeAndSuccess() throws Exception {
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)),
                json -> { }, events::add)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            dao.findPerson();
            dao.insertBatch();
            assertThatThrownBy(dao::failing).isInstanceOf(SQLException.class);
        }
        assertThat(events).hasSize(3);
        assertThat(events).allSatisfy(e -> {
            assertThat(e.location().className()).isEqualTo(SampleDao.class.getName());
            assertThat(e.location().lineNumber()).isPositive();
            assertThat(e.requestId()).isNotNull();
            assertThat(e.endpoint()).isEqualTo("OTHER SampleDao." + e.location().methodName());
            assertThat(e.durationNanos()).isNotNegative();
        });
        assertThat(events).extracting(e -> e.location().methodName())
                .containsExactly("findPerson", "insertBatch", "failing");
        assertThat(events.get(0).batchSize()).isEqualTo(1);
        assertThat(events.get(1).batchSize()).isEqualTo(2);
        assertThat(events.get(1).params()).hasSize(1);
        assertThat(events).extracting(StatementEvent::success).containsExactly(true, true, false);
    }

    @Test
    void petClinicOwnerListKeepsOnePlaceholderPerParameter() throws Exception {
        // Hibernate's SQL for GET /owners?lastName=Abc (bench/petclinic/raw/2026-10-29-linux/spike-sh-hibernate-sql.txt)
        String hibernate = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone"
                + " from owners o1_0 where o1_0.last_name like ? escape '\\' fetch first ? rows only";
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)),
                json -> { }, events::add)) {
            DataSource dataSource = collector.wrap(StubJdbc.dataSource());
            try (java.sql.Connection c = dataSource.getConnection();
                 java.sql.PreparedStatement ps = c.prepareStatement(hibernate)) {
                ps.setString(1, "Abc%");
                ps.setInt(2, 5);
                ps.executeQuery().close();
            }
        }
        StatementEvent event = events.get(0);
        // the escape literal is masked to its own ?; the page size keeps its placeholder
        assertThat(event.sql()).endsWith("where o1_0.last_name like ? escape ? fetch first ? rows only");
        assertThat(event.params()).extracting(p -> p.index() + ":" + p.jdbcType())
                .containsExactly("1:VARCHAR", "2:INTEGER");
        assertThat(event.params().get(0).trailingWildcard()).isTrue();
    }

    @Test
    void groupsStatementsByRequestAndSkipsUnsampledRequests() throws Exception {
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)),
                json -> { }, events::add)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));

            RequestContext.begin("GET", true);
            dao.findPerson(); // before the route is known, e.g. in a filter
            RequestContext.setRoutePattern("/owners/{ownerId}");
            dao.findPerson();
            dao.findPerson();
            RequestContext.end();

            RequestContext.begin("POST", true);
            dao.insertBatch();
            RequestContext.end();

            RequestContext.begin("GET", false);
            dao.findPerson();
            RequestContext.end();

            dao.findPerson();
        }
        assertThat(events).hasSize(5);
        String first = events.get(0).requestId();
        assertThat(first).isNotNull().hasSize(32);
        assertThat(events.subList(0, 3)).allSatisfy(e -> assertThat(e.requestId()).isEqualTo(first));
        assertThat(events.get(0).endpoint()).isEqualTo("GET [unmatched]");
        assertThat(events.get(1).endpoint()).isEqualTo("GET /owners/{ownerId}");
        assertThat(events.get(2).endpoint()).isEqualTo("GET /owners/{ownerId}");
        assertThat(events.get(3).requestId()).isNotNull().isNotEqualTo(first);
        assertThat(events.get(3).endpoint()).isEqualTo("POST [unmatched]");
        assertThat(events.get(4).endpoint()).isEqualTo("OTHER SampleDao.findPerson");
    }

    @Test
    void anUnsampledRequestGetsTheConnectionOfTheApplication() throws Exception {
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)),
                json -> { }, events::add)) {
            DataSource wrapped = collector.wrap(StubJdbc.dataSource());

            RequestContext.begin("GET", false);
            assertThat(wrapped.getConnection()).isNotInstanceOf(ProxyJdbcObject.class);
            assertThat(wrapped.getConnection("user", "password")).isNotInstanceOf(ProxyJdbcObject.class);
            RequestContext.end();

            RequestContext.begin("GET", true);
            assertThat(wrapped.getConnection()).isInstanceOf(ProxyJdbcObject.class);
            assertThat(wrapped.getConnection("user", "password")).isInstanceOf(ProxyJdbcObject.class);
            RequestContext.end();

            assertThat(wrapped.getConnection()).as("outside a request").isInstanceOf(ProxyJdbcObject.class);
        }
    }

    @Test
    void samplesTheConfiguredShareOfRequests() {
        CollectorConfig config = TestConfigs.config(100, 50, Duration.ofSeconds(30));

        assertThat(sampled(config)).isEqualTo(10_000);
        assertThat(sampled(config.withRequestSampleRate(0))).isZero();
        // 2,000 expected with a standard deviation of 40
        assertThat(sampled(config.withRequestSampleRate(0.2))).isBetween(1_600, 2_400);
    }

    private static int sampled(CollectorConfig config) {
        try (Collector collector = Collector.start(config, json -> { })) {
            int count = 0;
            for (int i = 0; i < 10_000; i++) {
                count += collector.samplesRequest() ? 1 : 0;
            }
            return count;
        }
    }

    @Test
    void measuresARequestWithItsDatabaseTime() throws Exception {
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)),
                json -> { }, events::add)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            RequestContext.begin("GET", true);
            RequestContext.setRoutePattern("/owners/{ownerId}");
            dao.findPerson();
            dao.findPerson();
            RequestEvent request = RequestContext.finish();

            assertThat(request.endpoint()).isEqualTo("GET /owners/{ownerId}");
            assertThat(request.requestId()).isEqualTo(events.get(0).requestId());
            assertThat(request.statements()).isEqualTo(2);
            assertThat(request.databaseNanos())
                    .isEqualTo(events.stream().mapToLong(StatementEvent::durationNanos).sum())
                    .isLessThanOrEqualTo(request.durationNanos());
            assertThat(RequestContext.isActive()).isFalse();
        }
    }

    @Test
    void reportsRequestsWithoutSqlOnlyWhenARouteMatched() throws Exception {
        assertThat(RequestContext.finish()).as("no request").isNull();

        RequestContext.begin("GET", true);
        assertThat(RequestContext.finish()).as("unmatched URL").isNull();

        RequestContext.begin("GET", true);
        RequestContext.markStaticResource();
        RequestContext.setRoutePattern("/**");
        assertThat(RequestContext.finish()).as("static file").isNull();

        RequestContext.begin("GET", false);
        RequestContext.setRoutePattern("/vets");
        assertThat(RequestContext.finish()).as("not sampled").isNull();

        RequestContext.begin("GET", true);
        RequestContext.setRoutePattern("/vets");
        RequestEvent request = RequestContext.finish();
        assertThat(request.endpoint()).isEqualTo("GET /vets");
        assertThat(request.statements()).isZero();
        assertThat(request.databaseNanos()).isZero();
    }

    @Test
    void sendsABatchThatHoldsRequestsOnly() throws Exception {
        try (Collector collector = Collector.start(TestConfigs.config(100, 50, Duration.ofMillis(50)), sent::add)) {
            collector.record(null);
            collector.record(new RequestEvent("r1", "GET /vets", 1, 2_000, 0, 0));
            Await.until("the request is sent", () -> collector.stats().sentEvents() == 1);
        }
        JsonNode batch = MAPPER.readTree(sent.get(0));
        assertThat(batch.get("statements")).isEmpty();
        assertThat(batch.get("source").asText()).isEqualTo("TESTS");
        assertThat(batch.get("requests")).hasSize(1);
        assertThat(batch.get("requests").get(0).get("endpoint").asText()).isEqualTo("GET /vets");
    }

    @Test
    void unknownHttpMethodsAreReportedAsOther() throws Exception {
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 50, Duration.ofSeconds(30)),
                json -> { }, events::add)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            RequestContext.begin("X".repeat(10_000), true);
            dao.findPerson();
            RequestContext.end();
            RequestContext.begin(null, true);
            dao.findPerson();
            RequestContext.end();
        }
        assertThat(events).extracting(StatementEvent::endpoint).containsExactly("OTHER [unmatched]", "OTHER [unmatched]");
    }

    @Test
    void sendsByBatchSizeAndByFlushInterval() throws Exception {
        try (Collector collector = Collector.start(TestConfigs.config(100, 2, Duration.ofMillis(200)), sent::add)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            for (int i = 0; i < 5; i++) {
                dao.findPerson();
            }
            Await.until("5 events are sent", () -> collector.stats().sentEvents() == 5);
            assertThat(collector.stats().sentEvents()).isEqualTo(5);
            assertThat(collector.stats().sentBatches()).isEqualTo(3);
        }
        for (String json : sent) {
            assertThat(MAPPER.readTree(json).get("statements").size()).isLessThanOrEqualTo(2);
        }
    }

    @Test
    void sendsAnEmptyBatchWhenNothingWasSentForTheHeartbeatInterval() throws Exception {
        try (Collector collector = Collector.start(
                TestConfigs.withHeartbeat("http://127.0.0.1:9", Duration.ofMillis(100)), sent::add)) {
            Await.until("two heartbeats are sent", () -> sent.size() >= 2);
            assertThat(collector.stats().sentBatches()).isZero();
        }
        for (String json : sent) {
            JsonNode batch = MAPPER.readTree(json);
            assertThat(batch.get("statements")).isEmpty();
            assertThat(batch.get("appName").asText()).isEqualTo("sample-app");
        }
    }

    @Test
    void queueOverflowDropsAndReportsDroppedEvents() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        List<JsonNode> batches = new CopyOnWriteArrayList<>();
        BatchTransport blocking = json -> {
            release.await(10, TimeUnit.SECONDS);
            batches.add(MAPPER.readTree(json));
        };
        int executed = 50;
        try (Collector collector = Collector.start(TestConfigs.config(5, 1, Duration.ofMillis(20)), blocking)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            long start = System.nanoTime();
            for (int i = 0; i < executed; i++) {
                dao.findPerson();
            }
            // the application never waits for the blocked sender
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
            assertThat(collector.stats().overflowDropped()).isGreaterThan(0);
            release.countDown();
            Await.until("the queue is drained", () -> collector.stats().queued() == 0);
            dao.findPerson(); // one more batch carries the drop count
            long overflow = collector.stats().overflowDropped();
            Await.until("every executed statement is delivered or counted as dropped",
                    () -> delivered(batches) + overflow == executed + 1);
            Await.until("all drops are reported", () -> reported(batches) == overflow);
            assertThat(delivered(batches) + overflow).isEqualTo(executed + 1);
            assertThat(reported(batches)).isEqualTo(overflow);
        }
    }

    private static long delivered(List<JsonNode> batches) {
        return batches.stream().mapToLong(b -> b.get("statements").size()).sum();
    }

    private static long reported(List<JsonNode> batches) {
        return batches.stream().mapToLong(b -> b.get("droppedEvents").asLong()).sum();
    }

    @Test
    void wrapsOnlyOnce() {
        try (Collector collector = Collector.start(TestConfigs.config(10, 10, Duration.ofSeconds(1)), json -> { })) {
            DataSource raw = StubJdbc.dataSource();
            DataSource wrapped = collector.wrap(raw);
            assertThat(wrapped).isNotSameAs(raw);
            assertThat(Collector.isWrapped(wrapped)).isTrue();
            assertThat(Collector.isWrapped(raw)).isFalse();
            assertThat(collector.wrap(wrapped)).isSameAs(wrapped);
        }
    }

    @Test
    void reportsTheCollectorVersion() {
        assertThat(Collector.VERSION).isNotBlank().doesNotStartWith("${");
    }

    @Test
    void sendsTheMappingReportOnItsOwnTransport() throws Exception {
        List<String> mappings = new CopyOnWriteArrayList<>();
        MappingReport report = new MappingReport(Protocol.VERSION, "app", "v", 1L, null, false, Map.of(),
                List.of(new MappingReport.EntityMapping("Owner", "org.example.Owner", "owners",
                        MappingReport.IdGeneration.IDENTITY, null, 0, 0)), List.of());
        try (Collector collector = Collector.start(TestConfigs.config(10, 10, Duration.ofSeconds(30)), sent::add,
                mappings::add)) {
            collector.reportMapping(report);
            collector.reportMapping(null);
            Await.until("the report is sent", () -> mappings.size() == 1);
        }
        assertThat(mappings.get(0)).contains("\"table\":\"owners\"");
        assertThat(sent).noneMatch(json -> json.contains("owners"));
    }

    @Test
    void aFailedMappingReportIsCountedNotThrown() throws Exception {
        MappingReport report = new MappingReport(Protocol.VERSION, "app", "v", 1L, null, false, Map.of(),
                List.of(), List.of());
        try (Collector collector = Collector.start(TestConfigs.config(10, 10, Duration.ofSeconds(30)), sent::add,
                json -> {
                    throw new java.io.IOException("ingest returned HTTP 503");
                })) {
            long before = collector.stats().internalErrors();
            collector.reportMapping(report);
            Await.until("the failure is counted", () -> collector.stats().internalErrors() > before);
        }
    }

    @Test
    void readsTheQueuesOnTheSenderThreadAndNotWithEveryBatch() {
        List<String> batches = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<String> threads = new java.util.concurrent.CopyOnWriteArrayList<>();
        Collector collector = Collector.start(
                TestConfigs.config(100, 1, Duration.ofMillis(10)).withOutcomes(true, true), batches::add);
        collector.watchQueues(() -> {
            threads.add(Thread.currentThread().getName());
            return List.of(new io.github.akulebyakin.qopt.protocol.QueueLag("billing", "orders", 128));
        });
        for (int i = 0; i < 3; i++) {
            collector.record(new RequestEvent("r" + i, "GET /vets", 1, 2_000, 0, 0));
        }
        collector.close();

        assertThat(threads).containsExactly("qopt-sender");
        assertThat(batches).hasSize(3);
        assertThat(batches.stream().filter(b -> b.contains(
                "\"queues\":[{\"group\":\"billing\",\"topic\":\"orders\",\"messages\":128}]"))).hasSize(1);
    }

    @Test
    void anErrorWhileReadingTheQueuesDoesNotCostTheBatch() {
        List<String> batches = new java.util.concurrent.CopyOnWriteArrayList<>();
        Collector collector = Collector.start(
                TestConfigs.config(100, 1, Duration.ofMillis(10)).withOutcomes(true, true), batches::add);
        collector.watchQueues(() -> {
            throw new IllegalStateException("closed");
        });
        collector.record(new RequestEvent("r1", "GET /vets", 1, 2_000, 0, 0));
        collector.close();

        assertThat(batches).singleElement().asString().contains("GET /vets").doesNotContain("queues");
    }
}
