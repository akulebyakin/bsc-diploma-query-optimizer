package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.problem.service.ProblemFilter;
import io.github.akulebyakin.qopt.api.problem.service.ProblemItem;
import io.github.akulebyakin.qopt.api.problem.service.ProblemPage;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import tools.jackson.databind.JsonNode;

/** {@code list_problems}: open problems of the conversation's project in the last 30 days, largest share first. */
public class ListProblemsTool implements AssistantTool {

    static final int DEFAULT_LIMIT = 10;
    /** Every problem type as a JSON string list, so a new check needs no change here (ADR 0050). */
    static final String TYPES = Arrays.stream(ProblemType.values()).map(t -> "\"" + t.name() + "\"")
            .collect(Collectors.joining(","));
    static final int MAX_LIMIT = 20;
    private static final Duration PERIOD = Duration.ofDays(30);

    private final ProblemService problems;

    public ListProblemsTool(ProblemService problems) {
        this.problems = problems;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("list_problems",
                "List the open problems (N+1 queries, full table scans, the other checks) the platform detected in "
                        + "this project in the "
                        + "last 30 days, largest share of endpoint time first. Use it when the user asks which "
                        + "problems exist or which one matters most.",
                """
                {"type":"object","properties":{
                  "type":{"type":"string","enum":[TYPES],"description":"only this problem type"},
                  "limit":{"type":"integer","minimum":1,"maximum":20,"description":"at most this many, default 10"}
                },"additionalProperties":false}""".replace("[TYPES]", "[" + TYPES + "]"));
    }

    @Override
    public ToolResult run(JsonNode arguments, ToolContext context) {
        ProblemType type = Arguments.text(arguments, "type").flatMap(ListProblemsTool::type).orElse(null);
        int limit = Arguments.limit(arguments, DEFAULT_LIMIT, MAX_LIMIT);
        ProblemPage page = problems.listProblems(context.projectId(),
                new ProblemFilter(null, type, ProblemStatus.OPEN, PERIOD, null, false, false, 0, limit));
        List<Map<String, Object>> items = new ArrayList<>();
        List<String> refs = new ArrayList<>();
        for (ProblemItem p : page.items()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("problemId", p.id());
            item.put("type", p.type().name());
            item.put("title", p.title());
            item.put("summary", p.summary());
            item.put("endpoint", p.endpoint());
            item.put("placeInCode", p.placeInCode());
            item.put("calls", p.calls());
            item.put("shareOfEndpointTime", share(p.shareOfTime()));
            item.put("sameCauseAsProblemId", p.leadProblemId() == p.id() ? null : p.leadProblemId());
            item.put("totalDurationMs", Math.round(p.totalDurationMs() * 10) / 10d);
            items.add(item);
            refs.add("problem:" + p.id());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalOpenProblems", page.totalElements());
        data.put("fullScanCheckSkipped", page.fullScanSkipped());
        data.put("problems", items);
        return new ToolResult(data, refs);
    }

    /** Share with three decimals; null = not measured, which is not zero (ADR 0074). */
    static Double share(Double value) {
        return value == null ? null : Double.valueOf(Math.round(value * 1000) / 1000d);
    }

    private static java.util.Optional<ProblemType> type(String value) {
        try {
            return java.util.Optional.of(ProblemType.valueOf(value));
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }
}
