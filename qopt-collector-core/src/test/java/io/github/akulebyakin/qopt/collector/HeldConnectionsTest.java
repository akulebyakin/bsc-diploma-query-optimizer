package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Time a request keeps a connection without SQL (ADR 0087), and the rows a job reads again. */
class HeldConnectionsTest {

    private static final long MILLIS = 1_000_000L;

    private final List<String> sent = new CopyOnWriteArrayList<>();
    private final Collector collector = Collector.start(TestConfigs.withBackgroundRate(1), sent::add);
    private final DataSource dataSource = collector.wrap(StubJdbc.dataSource());

    @BeforeEach
    void begin() {
        RequestContext.begin("GET", true);
        RequestContext.setRoutePattern("/orders");
    }

    @AfterEach
    void close() {
        RequestContext.end();
        collector.close();
    }

    private static void query(Connection c) throws Exception {
        try (Statement s = c.createStatement()) {
            s.executeQuery("select 1").close();
        }
    }

    @Test
    void reportsTheLongestTimeWithoutSqlWhileAConnectionIsHeld() throws Exception {
        long before = System.currentTimeMillis();
        try (Connection c = dataSource.getConnection()) {
            query(c);
            Thread.sleep(150);
            query(c);
            Thread.sleep(20);
        }
        ConnectionUse use = RequestContext.finish().connection();
        assertThat(use.heldNanos()).isGreaterThanOrEqualTo(170 * MILLIS);
        assertThat(use.idleNanos()).isBetween(150 * MILLIS, use.heldNanos() - 20 * MILLIS);
        assertThat(use.databaseNanos()).isLessThan(use.heldNanos() - use.idleNanos());
        assertThat(use.idleSinceEpochMillis()).isBetween(before, System.currentTimeMillis() - 170);
    }

    @Test
    void aWaitOutsideTheConnectionDoesNotCount() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            query(c);
        }
        Thread.sleep(120);
        try (Connection c = dataSource.getConnection()) {
            query(c);
        }
        // on a slow machine the first use alone can take long enough to be reported
        ConnectionUse use = RequestContext.finish().connection();
        assertThat(use == null ? 0 : use.idleNanos()).isLessThan(120 * MILLIS);
    }

    @Test
    void sqlOfAnInnerTransactionIsWork() throws Exception {
        HeldConnections held = new HeldConnections();
        held.opened("outer", false);
        held.opened("inner", false);
        Thread.sleep(120);
        held.worked(118 * MILLIS);
        held.closed("inner");
        assertThat(held.mostIdle()).as("the outer one is still held").isNull();
        held.closed("outer");
        assertThat(held.mostIdle().databaseNanos()).isEqualTo(118 * MILLIS);
        assertThat(held.mostIdle().idleNanos()).isLessThan(60 * MILLIS);
    }

    @Test
    void aConnectionThatIsNotGivenBackSaysNothing() throws Exception {
        Connection c = dataSource.getConnection();
        query(c);
        Thread.sleep(110);
        assertThat(RequestContext.finish().connection()).isNull();
        c.close();
    }

    @Test
    void commitDoesNotEndTheUse() throws Exception {
        long errors = collector.stats().internalErrors();
        try (Connection c = dataSource.getConnection()) {
            query(c);
            Thread.sleep(110);
            c.commit();
        }
        assertThat(RequestContext.finish().connection().idleNanos()).isGreaterThanOrEqualTo(110 * MILLIS);
        assertThat(collector.stats().internalErrors()).isEqualTo(errors);
    }

    private static boolean waitedInTransaction(boolean pooledManualCommit, Consumer<HeldConnections> work)
            throws Exception {
        HeldConnections held = new HeldConnections();
        held.opened("c", pooledManualCommit);
        work.accept(held);
        Thread.sleep(110);
        held.closed("c");
        return held.mostIdle().idleInTransaction();
    }

    /** Whether the longest wait was inside a transaction tells a long transaction from Open Session in View. */
    @Test
    void tellsAWaitInsideATransactionFromOneAfterIt() throws Exception {
        assertThat(waitedInTransaction(false, h -> h.worked(1))).as("auto-commit").isFalse();
        assertThat(waitedInTransaction(false, h -> h.autoCommit("c", false))).as("begun").isTrue();
        assertThat(waitedInTransaction(false, h -> {
            h.autoCommit("c", false);
            h.worked(1);
            h.ended("c", 1);
            h.autoCommit("c", true);
        })).as("committed").isFalse();
        assertThat(waitedInTransaction(true, h -> h.worked(1))).as("a pool without auto-commit").isTrue();
        assertThat(waitedInTransaction(true, h -> {
            h.worked(1);
            h.ended("c", 1);
        })).as("a pool without auto-commit, committed").isFalse();
    }

    private void readThreeRows() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("select * from three_rows")) {
            while (rs.next()) {
                rs.getInt(1);
            }
        }
    }

    @Test
    void aJobReportsTheRowsThatItsPreviousRunRead() throws Exception {
        RequestContext.end();
        BackgroundRuns runs = new BackgroundRuns(() -> collector);
        for (int i = 0; i < 2; i++) {
            try (BackgroundRuns.Run run = runs.start(WorkKind.JOB, "Mailer.send")) {
                readThreeRows();
            }
        }
        for (int i = 0; i < 2; i++) {
            RequestContext.begin("GET", true);
            readThreeRows();
            RequestContext.end();
        }
        collector.close();
        List<JsonNode> statements = new ArrayList<>();
        for (String json : sent) {
            new ObjectMapper().readTree(json).get("statements").forEach(statements::add);
        }
        assertThat(statements).hasSize(4).allSatisfy(s -> assertThat(s.get("rowsRead").asLong()).isEqualTo(3));
        assertThat(statements).extracting(s -> s.path("rowsRepeated").asLong(-1)).as("requests are not compared")
                .containsExactly(-1L, 3L, -1L, -1L);
    }

    /** ADR 0105: all statements up to the commit have one number; none with auto-commit, which proves nothing (DEF-83). */
    @Test
    void numbersTheTransactionsOfARequest() {
        HeldConnections held = new HeldConnections();
        assertThat(held.transactionOf("c")).as("taken before the request").isNull();
        held.opened("c", false);
        assertThat(held.transactionOf("c")).as("auto-commit").isNull();
        held.autoCommit("c", false);
        assertThat(held.transactionOf("c")).isEqualTo(1);
        held.opened("inner", true);
        assertThat(held.transactionOf("inner")).as("a transaction inside another").isEqualTo(2);
        assertThat(held.transactionOf("c")).isEqualTo(1);
        held.ended("c", 1);
        assertThat(held.transactionOf("c")).isEqualTo(3);
        held.autoCommit("c", true);
        assertThat(held.transactionOf("c")).as("auto-commit again").isNull();
        held.closed("c");
        held.opened("c", true);
        assertThat(held.transactionOf("c")).isEqualTo(4);
    }

    @Test
    void sendsTheNumberWithTheStatement() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            query(c);
            query(c);
            c.commit();
            query(c);
            c.setAutoCommit(true);
            query(c);
        }
        RequestContext.end();
        collector.close();
        List<Integer> numbers = new ArrayList<>();
        for (String json : sent) {
            new ObjectMapper().readTree(json).get("statements").forEach(s -> numbers.add(s.path("transaction").asInt()));
        }
        assertThat(numbers).as("none with auto-commit").containsExactly(1, 1, 2, 0);
    }
}
