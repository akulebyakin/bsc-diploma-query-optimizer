package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.DoubleStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class ComparisonReportTest {

    static ComparisonReport.Side side(String version, String image, double millis, Long rows, String... sql) {
        List<RunFigures> runs = DoubleStream.iterate(millis, m -> m * 1.001).limit(12)
                .mapToObj(m -> new RunFigures(2, 2, (long) (m * 2e6), (long) (m * 1e6), 2 * sql.length,
                        rows, Stream.of(sql, sql).flatMap(Stream::of).toList()))
                .toList();
        return new ComparisonReport.Side(version, image, "sha256:" + image, runs);
    }

    static ComparisonReport report(double control, double after, Set<String> different, Set<String> unstable)
            throws Exception {
        return report("1.4.0", "1.5.0", control, after, different, unstable);
    }

    static ComparisonReport report(String oldVersion, String newVersion, double control, double after,
            Set<String> different, Set<String> unstable) throws Exception {
        Comparison comparison = ComparisonReader.read(ComparisonReaderTest.document("{\"type\":\"schedule\"}",
                ",\"name\":\"Ship an order\""));
        ComparisonReport.Side old = side(oldVersion, "registry.example.org/shop:1", 100, 6L, "select a");
        ComparisonReport.Side again = side(oldVersion, "registry.example.org/shop:1", control, 6L, "select a");
        String[] queries = Collections.nCopies(3, "select b").toArray(String[]::new);
        ComparisonReport.Side changed = side(newVersion, "registry.example.org/shop:2", after, null, queries);
        ResultDifference result = new ResultDifference(different, unstable);
        TimeComparison time = TimeComparison.of(times(old), times(again), times(changed));
        return new ComparisonReport(comparison, time.outcome(result), time, result, old, again, changed, true, "abc", "18.0",
                Instant.EPOCH, Instant.EPOCH);
    }

    private static double[] times(ComparisonReport.Side side) {
        return side.runs().stream().mapToDouble(RunFigures::millis).toArray();
    }

    @Test
    void tellsAPersonWhatChanged() throws Exception {
        assertThat(report(100, 300, Set.of(), Set.of("response n")).toText().lines()).containsExactly(
                "Ship an order",
                "  Version       registry.example.org/shop:1 -> registry.example.org/shop:2",
                "  Queries       1 -> 3",
                "  Time per run  100.6 ms -> 301.7 ms",
                "  Result        same",
                "  Not compared  response n",
                "  Verdict       Slower (3.00x to 3.00x)");
        assertThat(report(100, 50, Set.of(), Set.of()).toText()).contains("Faster (")
                .doesNotContain("Not compared");
        assertThat(report(100, 100, Set.of(), Set.of()).toText()).endsWith("No difference");
        assertThat(report(104, 107, Set.of(), Set.of()).toText()).contains("Inconclusive (1.0");
        assertThat(report(150, 100, Set.of(), Set.of()).toText()).contains("None: the old version differs from itself");
    }

    @Test
    void namesColumnsAndLeavesOutTheRowWhereAColumnSaysMore() throws Exception {
        assertThat(report(100, 50, Set.of("database a.x", "database a: combination of values",
                "database b: combination of values"), Set.of()).toText())
                .contains("different: database a.x, database b: combination of values").endsWith("Different result");
    }

    @Test
    void theDocumentHoldsFiguresAndConditions() throws Exception {
        JsonNode json = new ObjectMapper().readTree(report(100, 300, Set.of(), Set.of()).toJson());

        assertThat(json.at("/evidence").asText()).isEqualTo("VERIFIED_IN_A_TEST");
        assertThat(json.at("/outcome").asText()).isEqualTo("SLOWER");
        assertThat(json.at("/time/ratio").asDouble()).isBetween(2.99, 3.01);
        assertThat(json.at("/selfCheck/verdict").asText()).isEqualTo("NEUTRAL");
        assertThat(json.at("/result/same").asBoolean()).isTrue();
        assertThat(json.at("/before/rowsReadPerRun").asDouble()).isEqualTo(3);
        assertThat(json.at("/after/rowsReadPerRun").isNull()).isTrue();
        assertThat(json.at("/after/version").asText()).isEqualTo("1.5.0");
        assertThat(json.at("/after/runsMs")).hasSize(12);
        assertThat(json.at("/changedStatements").toString()).isEqualTo(
                "[{\"sql\":\"select a\",\"before\":1,\"after\":0},{\"sql\":\"select b\",\"before\":0,\"after\":3}]");
        assertThat(json.at("/conditions/startsPerRun").asInt()).isEqualTo(2);
        assertThat(json.at("/conditions/memoryMb").asInt()).isEqualTo(1024);
    }

    @Test
    void thePlatformGetsFiguresNamesAndStatements() throws Exception {
        VersionTestReport sent = report(100, 300, Set.of("response a"), Set.of("response n")).toProtocol();

        assertThat(sent.beforeVersion()).isEqualTo("1.4.0");
        assertThat(sent.afterVersion()).isEqualTo("1.5.0");
        assertThat(sent.name()).isEqualTo("Ship an order");
        assertThat(sent.outcome()).isEqualTo(VersionTestReport.Outcome.DIFFERENT_RESULT);
        assertThat(sent.time().ratio()).isBetween(2.99, 3.01);
        assertThat(sent.differentFields()).containsExactly("response a");
        assertThat(sent.notCompared()).containsExactly("response n");
        assertThat(sent.after().statementsPerRun()).isEqualTo(3);
        assertThat(sent.after().rowsReadPerRun()).isNull();
        assertThat(sent.changedStatements()).containsExactly(
                new VersionTestReport.ChangedStatement("select a", 1, 0),
                new VersionTestReport.ChangedStatement("select b", 0, 3));
    }

    /** A build that always calls itself 1.0-SNAPSHOT does not tell its versions apart. */
    @Test
    void imagesNameVersionsThatTheApplicationDoesNot() throws Exception {
        for (String version : new String[] {null, "1.0-SNAPSHOT"}) {
            VersionTestReport sent = report(version, version, 100, 100, Set.of(), Set.of()).toProtocol();
            assertThat(sent.beforeVersion()).isEqualTo("shop:1");
            assertThat(sent.afterVersion()).isEqualTo("shop:2");
        }
    }
}
