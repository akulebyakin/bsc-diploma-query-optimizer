package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Compares versions of the sample application in Docker: every kind of work the collector names, and every danger. */
class ComparisonIT {

    @TempDir
    static Path folder;

    @BeforeAll
    static void prepare() throws Exception {
        Sample.buildImages("JOIN", "N_PLUS_ONE", "LOST_ORDERS", "OTHER_MAIL");
        Sample.dump(folder);
    }

    static ComparisonReport compare(String before, String after, String trigger, String measure, int runs,
                                    String environment, String more) throws Exception {
        String document = """
                {"schemaVersion":1,"before":{"image":"%s"},"after":{"image":"%s"},"snapshotFile":"%s",
                 "trigger":%s,"measure":"%s","warmupRuns":3,"measuredRuns":%d,"checkedRuns":2,
                 "ignoreFields":["created_at","shipped_at"],
                 "application":{"readyPath":"/ready","environment":{"SAMPLE_MAILURL":"${services.url}"%s}}%s}"""
                .formatted(Sample.image(before), Sample.image(after), Sample.SNAPSHOT, trigger, measure, runs,
                        environment, more);
        ComparisonReport report = ComparisonRunner.run(ComparisonReader.read(document), folder);
        System.out.println(report.toText());
        return report;
    }

    @Test
    void anAddedQueryPerOrderIsSlowerWithTheQueriesShown() throws Exception {
        ComparisonReport report = compare("JOIN", "N_PLUS_ONE", "{\"type\":\"http\",\"path\":\"/orders\"}",
                "GET /orders", 12, "", "");

        assertThat(report.outcome()).isEqualTo(Outcome.SLOWER);
        assertThat(report.result().same()).isTrue();
        assertThat(report.changedStatements()).extracting(s -> s.get("before"), s -> s.get("after"))
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(1L, 0L),
                        org.assertj.core.groups.Tuple.tuple(0L, 1L), org.assertj.core.groups.Tuple.tuple(0L, 210L));
        assertThat(((Map<?, ?>) report.toMap().get("after")).get("statementsPerRun")).isEqualTo(211.0);
        assertThat(report.toJson()).contains("VERIFIED_IN_A_TEST").doesNotContain("customer-1");
    }

    @Test
    void fasterWithOtherDataIsADifferentResult() throws Exception {
        ComparisonReport report = compare("N_PLUS_ONE", "LOST_ORDERS", "{\"type\":\"http\",\"path\":\"/orders\"}",
                "GET /orders", 10, "", "");

        assertThat(report.outcome()).isEqualTo(Outcome.DIFFERENT_RESULT);
        assertThat(report.time().ratio()).isLessThan(0.9);
        assertThat(report.result().differentFields()).contains("response []");
    }

    @Test
    void whatAVersionWritesAndSendsIsPartOfTheResult() throws Exception {
        String ship = "{\"type\":\"http\",\"method\":\"POST\",\"path\":\"/orders/7/ship\"}";
        String mail = ",\"services\":[{\"method\":\"POST\",\"path\":\"/mail\",\"delayMs\":20}]";
        ComparisonReport other = compare("JOIN", "OTHER_MAIL", ship, "POST /orders/{id}/ship", 10, "", mail);

        assertThat(other.outcome()).isEqualTo(Outcome.DIFFERENT_RESULT);
        assertThat(other.result().differentFields()).containsExactly("call POST /mail text");
        assertThat(other.result().unstableFields()).isEmpty();
        assertThat(other.time().ratio()).isBetween(0.5, 2.0);
    }

    @Test
    void comparesAScheduledJob() throws Exception {
        // replacing the database and connecting again has to fit between two runs, also on a loaded machine (over 1 s)
        ComparisonReport report = compare("JOIN", "N_PLUS_ONE", "{\"type\":\"schedule\"}", "JOB Jobs.nightlyReport", 10,
                ",\"SAMPLE_JOBDELAY\":\"4000\"", "");

        assertThat(report.outcome()).isEqualTo(Outcome.SLOWER);
        assertThat(report.result()).isEqualTo(new ResultDifference(java.util.Set.of(), java.util.Set.of()));
    }

    @Test
    void comparesAMessageListener() throws Exception {
        ComparisonReport report = compare("JOIN", "N_PLUS_ONE",
                "{\"type\":\"message\",\"topic\":\"report-requested\",\"value\":{\"day\":1}}",
                "KAFKA Listener.reportRequested", 10, "", ",\"kafka\":{\"outgoingTopics\":[\"report-stored\"]}");

        assertThat(report.outcome()).isEqualTo(Outcome.SLOWER);
        assertThat(report.result()).isEqualTo(new ResultDifference(java.util.Set.of(), java.util.Set.of()));
    }

    @Test
    void saysThatAnApplicationStoppedByItself() {
        assertThatThrownBy(() -> compare("JOIN", "JOIN",
                "{\"type\":\"http\",\"method\":\"POST\",\"path\":\"/stop\"}", "POST /stop", 10, "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("stopped by itself; end of its log:");
    }

    @Test
    void comparesATemporalActivityStartedByATestCommand() throws Exception {
        ComparisonReport report = compare("JOIN", "LOST_ORDERS",
                "{\"type\":\"command\",\"command\":[\"sh\",\"-c\",\"curl -sf -X POST $QOPT_BASE_URL/reports\"]}",
                "ACTIVITY ReportWorkflow/StoreReport", 10, ",\"SAMPLE_TEMPORAL\":\"true\"", "");

        // the orders it loses have no items, so the stored total is the same
        assertThat(report.result().same()).isTrue();
        assertThat(((List<?>) ((Map<?, ?>) report.toMap().get("result")).get("differentFields"))).isEmpty();
    }
}
