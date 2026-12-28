package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.version.service.ApplicationVersion;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Figures;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Ratio;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Work;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison;
import io.github.akulebyakin.qopt.api.version.service.VersionComparisonService;
import tools.jackson.databind.JsonNode;

/** {@code compare_versions} (ADR 0090, ADR 0098): the page Versions for an agent. */
public class CompareVersionsTool implements AgentTool {

    private static final List<String> SOURCES = List.of("APPLICATION", "TESTS");

    private final VersionComparisonService versions;

    public CompareVersionsTool(VersionComparisonService versions) {
        this.versions = versions;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("compare_versions",
                "Compare the recorded runs of two versions of the application, per endpoint and background work: "
                        + "queries per run, time in the database, response time and how long a connection was kept. "
                        + "Without before and after it lists the versions. A verdict needs "
                        + VersionComparisonService.MINIMUM_RUNS + " runs in each version; it is measured in use, so "
                        + "different data or load can cause a difference too.",
                """
                {"type":"object","properties":{
                "before":{"type":"string","description":"Earlier version, exactly as listed"},
                "after":{"type":"string","description":"Later version, exactly as listed"},
                "source":{"type":"string","enum":["APPLICATION","TESTS"],"description":"Normal runs (default) or runs \
                of the automated tests"}},"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        String before = arguments.path("before").asString("").strip();
        String after = arguments.path("after").asString("").strip();
        String source = arguments.path("source").asString("APPLICATION");
        if (!SOURCES.contains(source)) {
            return ToolResult.error("source must be one of " + SOURCES);
        }
        if (before.isEmpty() != after.isEmpty()) {
            return ToolResult.error("give both before and after, or neither to list the versions");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        if (before.isEmpty()) {
            data.put("versions", versions.versions(caller.projectId()).stream().map(CompareVersionsTool::version)
                    .toList());
        } else {
            VersionComparison c = versions.compare(caller.projectId(), source, before, after);
            data.put("evidence", c.evidence().name());
            data.put("runsBefore", c.before().runs());
            data.put("runsAfter", c.after().runs());
            data.put("works", c.works().stream().map(CompareVersionsTool::work).toList());
        }
        return new ToolResult(data, List.of("project:" + caller.projectId()));
    }

    private static Map<String, Object> version(ApplicationVersion v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", v.version());
        m.put("source", v.source());
        m.put("runs", v.runs());
        m.put("lastRunAt", v.lastRunAt().toString());
        return m;
    }

    private static Map<String, Object> work(Work w) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", w.name());
        m.put("before", figures(w.before()));
        m.put("after", figures(w.after()));
        m.put("verdict", w.verdict() == null ? "TOO_FEW_RUNS" : w.verdict().name());
        m.put("responseTimeRatio", ratio(w.response()));
        m.put("databaseTimeRatio", ratio(w.database()));
        return m;
    }

    private static Map<String, Object> figures(Figures f) {
        if (f == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runs", f.runs());
        m.put("queriesPerRun", rounded(f.statementsPerRun()));
        m.put("databaseMs", millis(f.databaseNs()));
        m.put("responseMs", millis(f.responseNs()));
        m.put("connectionHeldMedianMs", millis(f.heldNs()));
        m.put("connectionHeldMaxMs", millis(f.heldMaxNs()));
        return m;
    }

    private static Map<String, Object> ratio(Ratio r) {
        return r == null ? null : Map.of("afterToBefore", rounded(r.ratio()), "from", rounded(r.ciLower()), "to",
                rounded(r.ciUpper()));
    }

    private static Double millis(Double nanos) {
        return nanos == null ? null : rounded(nanos / 1e6);
    }

    private static double rounded(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
