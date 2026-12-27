package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails;
import io.github.akulebyakin.qopt.api.problem.service.ProblemFilter;
import io.github.akulebyakin.qopt.api.problem.service.ProblemItem;
import io.github.akulebyakin.qopt.api.problem.service.ProblemPage;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.project.service.Connection;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.project.service.ProjectView;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import tools.jackson.databind.JsonNode;

/**
 * {@code get_report} (ADR 0080): in one call, the statistics of the project and every open problem with its place in
 * code and its fix, grouped by place in code, so that an agent can change the code without one call per problem.
 * Problems of any date (not only the last 30 days), largest total time first: shares of endpoint time do not add up
 * across endpoints.
 */
public class GetReportTool implements AgentTool {

    static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 100;
    /** Start of the statement; get_problem has the whole statement. */
    static final int STATEMENT_CHARS = 400;
    static final String ADVICE = "advice";

    private final ProjectService projects;
    private final ProblemService problems;
    private final SuggestionService suggestions;

    public GetReportTool(ProjectService projects, ProblemService problems, SuggestionService suggestions) {
        this.projects = projects;
        this.problems = problems;
        this.suggestions = suggestions;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_report",
                "Start here. The whole report in one call: statistics of the project and every open problem with "
                        + "its place in code, endpoint, time, the statement and its fix (a suggested change with its "
                        + "verdict, or advice, or why there is none), grouped by place in code, largest total time "
                        + "first. Use get_problem for the whole statement and evidence of one problem.",
                """
                {"type":"object","properties":{
                  "limit":{"type":"integer","minimum":1,"maximum":100,"description":"at most this many problems, default 50"}
                },"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        int limit = limit(arguments);
        long projectId = caller.projectId();
        ProjectView project = projects.getProject(projectId);
        Connection connection = projects.connection(projectId);
        ProblemPage page = problems.listProblems(projectId,
                new ProblemFilter(null, null, ProblemStatus.OPEN, null, null, false, false, 0, limit));
        List<ProblemItem> items = page.items().stream()
                .sorted(Comparator.comparingDouble(ProblemItem::totalDurationMs).reversed()).toList();

        List<Map<String, Object>> list = new ArrayList<>();
        Map<String, Long> byType = new TreeMap<>();
        Map<String, Long> byFix = new TreeMap<>();
        Map<String, Place> places = new LinkedHashMap<>();
        List<String> refs = new ArrayList<>();
        double totalMs = 0;
        for (ProblemItem item : items) {
            ProblemDetails details = problems.getProblem(item.id());
            Map<String, Object> fix = fix(details);
            list.add(problem(item, details, fix));
            byType.merge(item.type().name(), 1L, Long::sum);
            byFix.merge((String) fix.get("kind"), 1L, Long::sum);
            String place = item.placeInCode() == null ? "unknown" : item.placeInCode();
            places.computeIfAbsent(place, Place::new).add(item);
            totalMs += item.totalDurationMs();
            refs.add("problem:" + item.id());
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("project", project(project, connection));
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("openProblems", page.totalElements());
        totals.put("inThisReport", items.size());
        totals.put("totalDurationMs", round(totalMs));
        totals.put("byType", byType);
        totals.put("byFix", byFix);
        totals.put("placesInCode", places.size());
        totals.put("fullScanCheckSkipped", page.fullScanSkipped());
        data.put("totals", totals);
        data.put("places", places.values().stream().sorted(Comparator.comparingDouble(Place::ms).reversed())
                .map(Place::toMap).toList());
        data.put("problems", list);
        data.put("howToFix", "Change the code at placeInCode. For fix.kind SUGGESTION apply fix.change; it is proven "
                + "faster only with verdict IMPROVES (request_verification, if offered). ADVICE and NONE are not "
                + "tested: measure after the change. One place in code with several problems is often one cause.");
        return new ToolResult(data, refs);
    }

    private static int limit(JsonNode arguments) {
        JsonNode value = arguments == null ? null : arguments.get("limit");
        if (value == null || !value.canConvertToInt()) {
            return DEFAULT_LIMIT;
        }
        return Math.clamp(value.asInt(), 1, MAX_LIMIT);
    }

    private static Map<String, Object> project(ProjectView project, Connection connection) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("projectId", project.id());
        m.put("projectName", project.name());
        m.put("state", connection.state().name());
        m.put("statementsReceived", connection.queries());
        m.put("endpoints", connection.endpoints());
        m.put("lastDataAt", connection.lastDataAt() == null ? null : connection.lastDataAt().toString());
        m.put("hasDatabaseCopy", project.hasSnapshot());
        return m;
    }

    private static Map<String, Object> problem(ProblemItem item, ProblemDetails details, Map<String, Object> fix) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("problemId", item.id());
        m.put("type", item.type().name());
        m.put("title", item.title());
        m.put("endpoint", item.endpoint());
        m.put("placeInCode", item.placeInCode());
        m.put("callPath", details.callPath());
        m.put("calls", item.calls());
        m.put("totalDurationMs", round(item.totalDurationMs()));
        m.put("sameCauseAsProblemId", item.leadProblemId() == item.id() ? null : item.leadProblemId());
        // shares do not add up across endpoints, so the report sorts and sums total time instead
        m.put("shareOfEndpointTime", item.shareOfTime() == null ? null
                : Double.valueOf(Math.round(item.shareOfTime() * 1000) / 1000d));
        String sql = details.ownQuery();
        m.put("statement", sql == null || sql.length() <= STATEMENT_CHARS ? sql
                : sql.substring(0, STATEMENT_CHARS) + " ...");
        m.put("fix", fix);
        return m;
    }

    /** The fix of a problem: SUGGESTION (a change to apply), ADVICE (text of the check) or NONE (with the reason). */
    private Map<String, Object> fix(ProblemDetails details) {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> changes = new ArrayList<>();
        for (SuggestionDetails s : suggestions.suggestionsOfProblem(details.summary().id())) {
            changes.add(suggestion(s));
        }
        String advice = details.fact(ADVICE);
        String reason = Optional.ofNullable(details.fullScan()).map(ProblemDetails.FullScanFacts::noSuggestionReason)
                .orElseGet(() -> details.fact(ProblemDetails.NO_SUGGESTION_REASON));
        m.put("kind", !changes.isEmpty() ? "SUGGESTION" : advice != null ? "ADVICE" : "NONE");
        if (!changes.isEmpty()) {
            m.put("suggestions", changes);
        }
        if (advice != null) {
            m.put("advice", advice);
        }
        if (changes.isEmpty() && reason != null) {
            m.put("noSuggestionReason", reason);
        }
        return m;
    }

    private static Map<String, Object> suggestion(SuggestionDetails details) {
        SuggestionItem s = details.summary();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("suggestionId", s.id());
        m.put("kind", s.kind().name());
        m.put("status", s.status().name());
        m.put("change", details.change());
        m.put("latestVerdict", s.verdict() == null ? "NOT_TESTED" : s.verdict().name());
        m.put("speedup", s.speedup());
        return m;
    }

    private static double round(double ms) {
        return Math.round(ms * 10) / 10d;
    }

    /** Problems of one place in code. */
    private static final class Place {

        private final String name;
        private final List<Long> ids = new ArrayList<>();
        private final LinkedHashSet<String> endpoints = new LinkedHashSet<>();
        private double ms;

        Place(String name) {
            this.name = name;
        }

        void add(ProblemItem item) {
            ids.add(item.id());
            if (item.endpoint() != null) {
                endpoints.add(item.endpoint());
            }
            ms += item.totalDurationMs();
        }

        double ms() {
            return ms;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("placeInCode", name);
            m.put("problems", ids.size());
            m.put("totalDurationMs", round(ms));
            m.put("endpoints", List.copyOf(endpoints));
            m.put("problemIds", List.copyOf(ids));
            return m;
        }
    }
}
