package io.github.akulebyakin.qopt.compare;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/**
 * Result of a comparison. It holds no response and no row: of the result only the names of the fields that differ, of
 * SQL the text without values (ADR 0093).
 */
public final class ComparisonReport {

    /** Version of this document. */
    public static final int REPORT_VERSION = 1;
    /** Both versions ran the same scenario under equal conditions. */
    public static final String EVIDENCE = "VERIFIED_IN_A_TEST";

    private static final int MAX_VERSION = 100;

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Comparison comparison;
    private final Outcome outcome;
    private final TimeComparison time;
    private final ResultDifference result;
    private final Side before;
    private final Side control;
    private final Side after;
    private final boolean databaseReset;
    private final String snapshotSha256;
    private final String serverVersion;
    private final Instant startedAt;
    private final Instant finishedAt;

    /** One process and its measured runs; the version is the one its collector sent, null when it sent none. */
    record Side(String version, String image, String imageId, List<RunFigures> runs) {

        double median(ToDoubleFunction<RunFigures> value) {
            double[] sorted = runs.stream().mapToDouble(value).sorted().toArray();
            int middle = sorted.length / 2;
            return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("version", version);
            m.put("image", image);
            m.put("imageId", imageId);
            m.put("runs", runs.size());
            VersionTestReport.Figures figures = figures();
            m.put("statementsPerRun", figures.statementsPerRun());
            m.put("databaseMs", figures.databaseMs());
            m.put("responseMs", figures.responseMs());
            m.put("rowsReadPerRun", figures.rowsReadPerRun());
            m.put("runsMs", runs.stream().map(r -> round(r.millis())).toList());
            return m;
        }

        VersionTestReport.Figures figures() {
            return new VersionTestReport.Figures(runs.size(),
                    round(runs.stream().mapToDouble(RunFigures::statementsPerStart).average().orElse(0)),
                    round(median(RunFigures::databaseMillis)), round(median(RunFigures::millis)),
                    runs.stream().allMatch(r -> r.rowsRead() != null)
                            ? round(runs.stream().mapToDouble(RunFigures::rowsPerStart).average().orElse(0)) : null);
        }
    }

    ComparisonReport(Comparison comparison, Outcome outcome, TimeComparison time, ResultDifference result, Side before,
                     Side control, Side after, boolean databaseReset, String snapshotSha256, String serverVersion, Instant startedAt,
                     Instant finishedAt) {
        this.comparison = comparison;
        this.outcome = outcome;
        this.time = time;
        this.result = result;
        this.before = before;
        this.control = control;
        this.after = after;
        this.databaseReset = databaseReset;
        this.snapshotSha256 = snapshotSha256;
        this.serverVersion = serverVersion;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
    }

    public Outcome outcome() {
        return outcome;
    }

    public ResultDifference result() {
        return result;
    }

    public TimeComparison time() {
        return time;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reportVersion", REPORT_VERSION);
        out.put("evidence", EVIDENCE);
        out.put("name", comparison.name());
        out.put("comparisonSha256", comparison.sha256());
        out.put("measure", comparison.measure());
        out.put("outcome", outcome.name());
        out.put("time", range(time.ratio(), time.ciLower(), time.ciUpper(), time.verdict().name()));
        out.put("selfCheck", range(time.selfCheck().ratio(), time.selfCheck().ciLower(), time.selfCheck().ciUpper(),
                time.selfCheck().verdict().name()));
        Map<String, Object> compared = new LinkedHashMap<>();
        compared.put("same", result.same());
        compared.put("differentFields", differentFields());
        compared.put("notCompared", result.unstableFields().stream().sorted().toList());
        compared.put("checkedRuns", comparison.checkedRuns());
        out.put("result", compared);
        out.put("before", before.toMap());
        out.put("control", control.toMap());
        out.put("after", after.toMap());
        out.put("changedStatements", changedStatements());
        Map<String, Object> conditions = new LinkedHashMap<>();
        conditions.put("snapshotSha256", snapshotSha256);
        conditions.put("databaseServer", serverVersion);
        conditions.put("cpus", comparison.application().cpus());
        conditions.put("memoryMb", comparison.application().memoryBytes() / (1024 * 1024));
        conditions.put("warmupRuns", comparison.warmupRuns());
        conditions.put("measuredRuns", comparison.measuredRuns());
        conditions.put("startsPerRun", before.runs().get(0).starts());
        conditions.put("databaseReset", databaseReset);
        conditions.put("orderSeed", comparison.orderSeed());
        out.put("conditions", conditions);
        out.put("startedAt", startedAt.toString());
        out.put("finishedAt", finishedAt.toString());
        return out;
    }

    public String toJson() {
        try {
            return JSON.writeValueAsString(toMap());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the platform stores; names the versions like the application does, or else by their images. */
    public VersionTestReport toProtocol() {
        boolean named = before.version() != null && after.version() != null
                && (!before.version().equals(after.version()) || before.image().equals(after.image()));
        return new VersionTestReport(Protocol.VERSION, named ? before.version() : shortName(before.image()),
                named ? after.version() : shortName(after.image()), comparison.name(), comparison.measure(),
                VersionTestReport.Outcome.valueOf(outcome.name()),
                new VersionTestReport.TimeRange(time.ratio(), time.ciLower(), time.ciUpper()), differentFields(),
                result.unstableFields().stream().sorted().toList(), before.figures(), after.figures(),
                changedStatements().stream().map(s -> new VersionTestReport.ChangedStatement((String) s.get("sql"),
                        (long) s.get("before"), (long) s.get("after"))).toList(), finishedAt.toEpochMilli());
    }

    /** The image without its registry, at most as long as a version may be. */
    private static String shortName(String image) {
        String name = image.substring(image.lastIndexOf('/') + 1);
        return name.substring(0, Math.min(name.length(), MAX_VERSION));
    }

    /** The answer for a person, a few lines. */
    public String toText() {
        StringBuilder text = new StringBuilder();
        text.append(comparison.name() == null ? comparison.measure() : comparison.name()).append(System.lineSeparator());
        line(text, "Version", before.image(), after.image());
        line(text, "Queries", count(before), count(after));
        line(text, "Time per run", millis(before), millis(after));
        text.append("  Result        ").append(result.same() ? "same" : "different: "
                + String.join(", ", differentFields())).append(System.lineSeparator());
        if (!result.unstableFields().isEmpty()) {
            text.append("  Not compared  ").append(result.unstableFields().stream().sorted()
                    .collect(Collectors.joining(", "))).append(System.lineSeparator());
        }
        return text.append("  Verdict       ").append(verdict()).toString();
    }

    private String verdict() {
        return switch (outcome) {
            case DIFFERENT_RESULT -> "Different result";
            case TOO_NOISY -> String.format(Locale.ROOT, "None: the old version differs from itself (%.2f to %.2f). "
                    + "Repeat on a quiet machine or with more runs.", time.selfCheck().ciLower(), time.selfCheck().ciUpper());
            case SLOWER -> String.format(Locale.ROOT, "Slower (%.2fx to %.2fx)", time.ciLower(), time.ciUpper());
            case FASTER -> String.format(Locale.ROOT, "Faster (%.2fx to %.2fx)", 1 / time.ciUpper(), 1 / time.ciLower());
            case NO_DIFFERENCE -> "No difference";
            case INCONCLUSIVE -> String.format(Locale.ROOT, "Inconclusive (%.2f to %.2f of the old time)",
                    time.ciLower(), time.ciUpper());
        };
    }

    private static void line(StringBuilder text, String name, String before, String after) {
        text.append(String.format(Locale.ROOT, "  %-13s %s -> %s%n", name, before, after));
    }

    private static String count(Side side) {
        double statements = side.runs().stream().mapToDouble(RunFigures::statementsPerStart).average().orElse(0);
        return statements == Math.rint(statements) ? Long.toString((long) statements)
                : String.format(Locale.ROOT, "%.1f", statements);
    }

    private static String millis(Side side) {
        return String.format(Locale.ROOT, "%.1f ms", side.median(RunFigures::millis));
    }

    /** Sorted; that whole rows differ says nothing new where one of the columns is named. */
    private List<String> differentFields() {
        return result.differentFields().stream().filter(name -> {
            int end = name.indexOf(": combination of values");
            return end < 0 || result.differentFields().stream().noneMatch(o -> o.startsWith(name.substring(0, end) + "."));
        }).sorted().toList();
    }

    /** Statements that one version sends more often than the other: the queries this change touches. */
    List<Map<String, Object>> changedStatements() {
        Map<String, Long> old = counts(before);
        Map<String, Long> changed = counts(after);
        List<Map<String, Object>> statements = new ArrayList<>();
        Map<String, Long> all = new TreeMap<>(old);
        all.putAll(changed);
        for (String sql : all.keySet()) {
            long b = old.getOrDefault(sql, 0L);
            long a = changed.getOrDefault(sql, 0L);
            if (b != a) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("sql", sql);
                s.put("before", b);
                s.put("after", a);
                statements.add(s);
            }
        }
        return statements;
    }

    private static Map<String, Long> counts(Side side) {
        RunFigures first = side.runs().get(0);
        Map<String, Long> counts = first.sql().stream().collect(Collectors.groupingBy(s -> s, Collectors.counting()));
        counts.replaceAll((sql, count) -> Math.round((double) count / first.starts()));
        return counts;
    }

    private static Map<String, Object> range(double ratio, double lower, double upper, String verdict) {
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("ratio", ratio);
        range.put("ciLower", lower);
        range.put("ciUpper", upper);
        range.put("verdict", verdict);
        return range;
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000d;
    }

    @Override
    public String toString() {
        return outcome + " " + Arrays.asList(before.image(), after.image());
    }
}
