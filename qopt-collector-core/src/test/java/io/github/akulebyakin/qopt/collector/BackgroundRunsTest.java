package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.collector.CodeLocator.Frame;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.sample.SampleDao;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Runs of background work (ADR 0086): names, ids, nesting, sampling and the report of a finished run. */
class BackgroundRunsTest {

    private final List<String> sent = new CopyOnWriteArrayList<>();
    private final List<StatementEvent> events = new CopyOnWriteArrayList<>();

    @AfterEach
    void clearRequest() {
        RequestContext.end();
    }

    private Collector collector(double rate) {
        return Collector.withSink(TestConfigs.withBackgroundRate(rate), sent::add, events::add);
    }

    @Test
    void statementsOfARunShareItsIdAndNameAndTheRunIsReportedOnce() throws Exception {
        try (Collector collector = collector(1)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            BackgroundRuns runs = new BackgroundRuns(() -> collector);
            for (int i = 0; i < 2; i++) {
                try (BackgroundRuns.Run run = runs.start(WorkKind.ACTIVITY, "OrderWorkflow/ShipOrder")) {
                    dao.findPerson();
                    dao.insertBatch();
                }
            }
        }
        assertThat(events).hasSize(4).extracting(StatementEvent::endpoint)
                .containsOnly("ACTIVITY OrderWorkflow/ShipOrder");
        assertThat(events.get(0).requestId()).isEqualTo(events.get(1).requestId())
                .isNotEqualTo(events.get(2).requestId());
        assertThat(String.join("", sent).split("\"databaseNanos\"", -1)).hasSize(3);
    }

    @Test
    void aRunInsideAnotherRunBelongsToTheOuterOne() throws Exception {
        try (Collector collector = collector(1)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            BackgroundRuns runs = new BackgroundRuns(() -> collector);
            try (BackgroundRuns.Run outer = runs.start(WorkKind.JOB, "Outer.run")) {
                try (BackgroundRuns.Run inner = runs.start(WorkKind.ASYNC, "Inner.run")) {
                    dao.findPerson();
                }
                dao.findPerson();
            }
            assertThat(RequestContext.isActive()).isFalse();
        }
        assertThat(events).extracting(StatementEvent::endpoint).containsExactly("JOB Outer.run", "JOB Outer.run");
        assertThat(events).extracting(StatementEvent::requestId).containsOnly(events.get(0).requestId());
    }

    @Test
    void withoutARunOneUseOfAConnectionIsTheRun() throws Exception {
        try (Collector collector = collector(1)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            dao.findPerson();
            dao.findPerson();
        }
        assertThat(events).extracting(StatementEvent::endpoint).containsOnly("OTHER SampleDao.findPerson");
        assertThat(events.get(0).requestId()).isNotEqualTo(events.get(1).requestId());
    }

    @Test
    void sqlOfLibrariesOutsideARunHasNoSource() throws Exception {
        try (Collector collector = collector(1);
             Connection connection = collector.wrap(StubJdbc.dataSource()).getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("select 1");
        }
        assertThat(events).hasSize(1).allSatisfy(e -> {
            assertThat(e.requestId()).isNull();
            assertThat(e.endpoint()).isNull();
        });
    }

    @Test
    void rateZeroCollectsNoBackgroundWork() throws Exception {
        try (Collector collector = collector(0)) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            try (BackgroundRuns.Run run = new BackgroundRuns(() -> collector).start(WorkKind.JOB, "A.b")) {
                dao.findPerson();
            }
            dao.findPerson();
        }
        assertThat(events).isEmpty();
        assertThat(sent).noneMatch(json -> json.contains("JOB A.b"));
    }

    @Test
    void theRateIsTheShareOfTheRuns() {
        assertThat(IntStream.range(0, 10_000).filter(i -> BackgroundRuns.sampled(i, 0.1)).count())
                .isBetween(800L, 1_200L);
        assertThat(IntStream.of(0, 1, -1, Integer.MIN_VALUE, Integer.MAX_VALUE)
                .allMatch(i -> BackgroundRuns.sampled(i, 1))).isTrue();
        assertThatThrownBy(() -> TestConfigs.withBackgroundRate(1.5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TestConfigs.withBackgroundRate(Double.NaN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neverFailsTheWork() {
        BackgroundRuns off = new BackgroundRuns(() -> null);
        BackgroundRuns broken = new BackgroundRuns(() -> {
            throw new IllegalStateException("no collector");
        });
        for (BackgroundRuns runs : List.of(off, broken)) {
            try (BackgroundRuns.Run run = runs.start(WorkKind.JOB, "A.b")) {
                assertThat(RequestContext.isActive()).isFalse();
            }
        }
        try (Collector collector = collector(1);
             BackgroundRuns.Run run = new BackgroundRuns(() -> collector).start(WorkKind.JOB, null)) {
            assertThat(RequestContext.isActive()).isFalse();
        }
    }

    @Test
    void longNamesAreCut() {
        assertThat(RequestContext.unitName(WorkKind.JOB, "x".repeat(2_000))).hasSizeLessThanOrEqualTo(500);
    }

    @Test
    void theOutermostApplicationFrameNamesTheWork() {
        CodeLocator locator = new CodeLocator(List.of("com.shop"));
        assertThat(locator.outermost(Stream.of(
                new Frame("com.shop.OrderRepository", "find", 5),
                new Frame("com.shop.ImportRunner$Step", "lambda$run$0", 9),
                new Frame("org.springframework.boot.SpringApplication", "run", 7),
                new Frame("com.shop.ShopApplication", "main", 3)))).isEqualTo("Step.run");
        assertThat(locator.outermost(Stream.of(new Frame("com.shop.ShopApplication", "main", 3))))
                .isEqualTo("ShopApplication.main");
        assertThat(locator.outermost(Stream.of(new Frame("com.shop.ImportRunner$1", "call", 3))))
                .isEqualTo("ImportRunner.call");
        assertThat(locator.outermost(Stream.of(new Frame("java.lang.Thread", "run", 1)))).isEqualTo("unknown");
    }
}
