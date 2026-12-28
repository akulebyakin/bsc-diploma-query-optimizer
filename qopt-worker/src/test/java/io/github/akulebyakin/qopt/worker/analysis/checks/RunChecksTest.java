package io.github.akulebyakin.qopt.worker.analysis.checks;

import io.github.akulebyakin.qopt.worker.analysis.StatementRow;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;

import org.junit.jupiter.api.Test;

/** The checks over connections and repeated rows (ADR 0087). */
class RunChecksTest {

    private static final long MILLIS = 1_000_000L;
    private static final String LOAD = "select o1_0.id from orders o1_0 where o1_0.id=?";
    private static final String SAVE = "update orders set rate=? where id=?";
    private static final String PENDING = "select m1_0.id,m1_0.body from messages m1_0 where m1_0.status=?";
    private static final String JOB = "JOB Mailer.send";

    // C19

    /** {@code n} requests: load at 1000, a wait from 1005 on, save at 2505. */
    private static CheckFinding held(int n, long sqlMillis) {
        Trace trace = new Trace();
        Map<String, ConnectionUse> uses = new HashMap<>();
        for (int i = 0; i < n; i++) {
            trace.add("r" + i, "POST /orders", LOAD, 1000, null, null).add("r" + i, "POST /orders", SAVE, 2505, null,
                    null);
            uses.put("r" + i, new ConnectionUse(1510 * MILLIS, sqlMillis * MILLIS, 1500 * MILLIS, 1005));
        }
        trace.add("quick", "POST /orders", LOAD, 1000, null, null);
        return trace.run(new HeldConnectionCheck(uses, Set.of(), false)).stream().findFirst().orElse(null);
    }

    @Test
    void aConnectionHeldWithoutSqlPointsAtTheStatementBeforeTheWait() {
        CheckFinding finding = held(3, 10);

        assertThat(finding.type()).isEqualTo("HELD_CONNECTION");
        assertThat(finding.fingerprint()).isEqualTo(StatementFingerprint.of(LOAD));
        assertThat(finding.location()).isEqualTo(Trace.LOCATION);
        assertThat(Trace.fact(finding, "held_median_ms")).isEqualTo("1,510");
        assertThat(Trace.fact(finding, "idle_median_ms")).isEqualTo("1,500");
        assertThat(Trace.fact(finding, "sql_share")).isEqualTo("1 %");
        assertThat(Trace.fact(finding, "affected_requests")).isEqualTo("3");
        assertThat(Trace.fact(finding, "requests")).isEqualTo("4");
    }

    @Test
    void slowSqlOrTwoRequestsAreNoHeldConnection() {
        assertThat(held(3, 302)).as("20 % in SQL").isNull();
        assertThat(held(2, 10)).as("too few requests").isNull();
    }

    @Test
    void aWaitBeforeTheFirstStatementBelongsToThatStatement() {
        Trace trace = new Trace();
        Map<String, ConnectionUse> uses = new HashMap<>();
        for (String r : new String[] {"a", "b", "c"}) {
            trace.add(r, JOB, LOAD, 3000, null, null);
            uses.put(r, new ConnectionUse(2000 * MILLIS, MILLIS, 1990 * MILLIS, 1000));
        }
        assertThat(trace.run(new HeldConnectionCheck(uses, Set.of(), false))).singleElement()
                .satisfies(f -> assertThat(f.fingerprint()).isEqualTo(StatementFingerprint.of(LOAD)));
    }

    /** Three requests of the service {@code shop} that waited, the first {@code outside} of them after the commit. */
    private static CheckFinding waited(String endpoint, int outside, Set<String> openInView, boolean several) {
        Trace trace = new Trace();
        Map<String, ConnectionUse> uses = new HashMap<>();
        for (int i = 0; i < 3; i++) {
            trace.addOf("shop", "r" + i, endpoint, LOAD, 1000);
            uses.put("r" + i, new ConnectionUse(1510 * MILLIS, 10 * MILLIS, 1500 * MILLIS, 1005, i >= outside));
        }
        return trace.run(new HeldConnectionCheck(uses, openInView, several)).get(0);
    }

    @Test
    void aWaitAfterTheTransactionIsPutDownToOpenSessionInView() {
        CheckFinding finding = waited("GET /owners", 2, Set.of("shop"), true);

        assertThat(Trace.fact(finding, "cause_type")).isEqualTo("OPEN_SESSION_IN_VIEW");
        assertThat(Trace.fact(finding, "service")).isEqualTo("shop");
        assertThat(Trace.fact(finding, "cause")).startsWith("Open Session in View");
        assertThat(Trace.fact(finding, "advice")).contains("spring.jpa.open-in-view=false")
                .contains("LazyInitializationException");
        assertThat(waited("GET /owners", 2, Set.of("shop"), false).facts()).noneMatch(f -> f.name().equals("service"));
    }

    @Test
    void anyOtherWaitKeepsTheGeneralAdvice() {
        for (CheckFinding finding : List.of(
                waited("GET /owners", 1, Set.of("shop"), true),
                waited("GET /owners", 3, Set.of("billing"), true),
                waited(JOB, 3, Set.of("shop"), true))) {
            assertThat(finding.facts()).noneMatch(f -> f.name().equals("cause_type"));
            assertThat(Trace.fact(finding, "cause")).startsWith("Not recorded");
        }
    }

    // C20

    private static Trace runs(int n, long rows, Long repeated) {
        Trace trace = new Trace().add("first", JOB, PENDING, 0, rows, null);
        for (int i = 0; i < n; i++) {
            trace.add("run" + i, JOB, PENDING, 0, rows, repeated);
        }
        return trace;
    }

    @Test
    void aJobThatReadsTheSameRowsInEveryRunIsFound() {
        Trace trace = runs(3, 400, 390L).add("run0", JOB, "update shedlock set lock_until=? where name=?", 1);

        assertThat(trace.run(new RowsReadAgainCheck(100))).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("ROWS_READ_AGAIN");
            assertThat(f.calls()).isEqualTo(3);
            assertThat(Trace.fact(f, "rows_median")).isEqualTo("400");
            assertThat(Trace.fact(f, "repeated_share")).isEqualTo("98 %");
            assertThat(Trace.fact(f, "affected_requests")).isEqualTo("3");
            assertThat(Trace.fact(f, "table")).isEqualTo("messages");
        });
    }

    @Test
    void otherRowsFewRowsFewRunsOrAWriteAreNoFinding() {
        assertThat(runs(5, 400, 300L).run(new RowsReadAgainCheck(100))).as("other rows").isEmpty();
        assertThat(runs(5, 99, 99L).run(new RowsReadAgainCheck(100))).as("few rows").isEmpty();
        assertThat(runs(2, 400, 400L).run(new RowsReadAgainCheck(100))).as("few runs").isEmpty();
        assertThat(runs(5, 400, null).run(new RowsReadAgainCheck(100))).as("not compared").isEmpty();
        Trace writing = runs(3, 400, 400L);
        for (int i = 0; i < 3; i++) {
            writing.add("run" + i, JOB, "insert into report (total) values (?)", 1);
        }
        assertThat(writing.run(new RowsReadAgainCheck(100))).as("writes a result").isEmpty();
    }

    @Test
    void aFewQuietRunsOfABusyJobAreNoFinding() {
        Trace trace = runs(3, 400, 400L);
        for (int i = 0; i < 4; i++) {
            trace.add("busy" + i, JOB, PENDING, 0, 400L, 0L);
        }
        assertThat(trace.run(new RowsReadAgainCheck(100))).isEmpty();
    }

    @Test
    void thresholdsAreChecked() {
        assertThatThrownBy(() -> new CheckProperties(true, 20, 1000, Duration.ofMillis(99), 100))
                .hasMessageContaining("held-connection");
        assertThatThrownBy(() -> new CheckProperties(true, 20, 1000, Duration.ofSeconds(1), 0))
                .hasMessageContaining("repeated-rows");
    }

    /** One problem per endpoint, wherever the waits begin (ADR 0105). */
    @Test
    void waitsAfterDifferentStatementsAreOneProblemOfTheEndpoint() {
        Trace trace = new Trace();
        Map<String, ConnectionUse> uses = new HashMap<>();
        StatementRow.Location mail = new StatementRow.Location("com.example.Mailer", "send", 12);
        for (int i = 0; i < 5; i++) {
            if (i < 3) {
                trace.add("r" + i, "POST /orders", LOAD, 1000, null, null);
            } else {
                trace.add("r" + i, "POST /orders", SAVE, mail);
            }
            uses.put("r" + i, new ConnectionUse(1510 * MILLIS, 10 * MILLIS, 1500 * MILLIS, 1005));
        }
        assertThat(trace.run(new HeldConnectionCheck(uses, Set.of(), false))).singleElement().satisfies(f -> {
            assertThat(f.subject()).isEqualTo("connection");
            assertThat(f.fingerprint()).isEqualTo(StatementFingerprint.of(LOAD));
            assertThat(Trace.fact(f, "affected_requests")).isEqualTo("5");
            assertThat(Trace.fact(f, "places")).isEqualTo("Service.run:7 (3), Mailer.send:12 (2)");
        });
    }

    private static CheckFinding locked(int lockTransaction, boolean inTransaction) {
        Trace trace = new Trace();
        Map<String, ConnectionUse> uses = new HashMap<>();
        for (int i = 0; i < 3; i++) {
            trace.inTransaction(lockTransaction, "r" + i, JOB,
                    "select o1_0.id from orders o1_0 where o1_0.id=? for no key update", 1000);
            trace.inTransaction(2, "r" + i, JOB, LOAD, 1002);
            uses.put("r" + i, new ConnectionUse(1510 * MILLIS, 10 * MILLIS, 1500 * MILLIS, 1005, inTransaction));
        }
        return trace.run(new HeldConnectionCheck(uses, Set.of(), false)).get(0);
    }

    @Test
    void aRowLockDuringTheWaitWarnsBeforeMovingTheCall() {
        CheckFinding held = locked(2, true);
        assertThat(Trace.fact(held, "row_locks")).isEqualTo("yes, by FOR UPDATE, in 3 of 3 runs");
        assertThat(Trace.fact(held, "advice")).contains("holds a row lock during the wait")
                .contains("lock the row again");
        for (CheckFinding other : List.of(locked(1, true), locked(2, false), held(3, 10))) {
            assertThat(other.facts()).noneMatch(f -> f.name().equals("row_locks"));
            assertThat(Trace.fact(other, "advice")).doesNotContain("row lock");
        }
    }
}
