package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.verification.service.PlanPair;
import io.github.akulebyakin.qopt.api.verification.service.VerificationResultView;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code summarize_plan_change}: the {@link PlanDiff} of every recorded plan pair of a verification, computed in Java:
 * which table changed its access (e.g. {@code Seq Scan -> Index Scan using i}), cost and actual time before and after.
 */
public class SummarizePlanChangeTool implements AssistantTool {

    private final VerificationService verifications;
    private final ProblemService problems;
    private final JsonMapper json;

    public SummarizePlanChangeTool(VerificationService verifications, ProblemService problems, JsonMapper json) {
        this.verifications = verifications;
        this.problems = problems;
        this.json = json;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("summarize_plan_change",
                "Compare the execution plans before and after the change of one verification, computed by the "
                        + "platform: for each table the access method before and after (for example Seq Scan -> "
                        + "Index Scan), total cost and actual time. Prefer it to reading raw plans.",
                """
                {"type":"object","properties":{
                  "verificationId":{"type":"integer","minimum":1}
                },"required":["verificationId"],"additionalProperties":false}""");
    }

    @Override
    public ToolResult run(JsonNode arguments, ToolContext context) {
        Optional<Long> id = Arguments.id(arguments, "verificationId");
        if (id.isEmpty()) {
            return ToolResult.error("verificationId is required");
        }
        Optional<VerificationResultView> found = VerificationReader.result(verifications, problems, id.get(), context);
        if (found.isEmpty()) {
            return ToolResult.error(VerificationReader.unknown(id.get()));
        }
        VerificationResultView r = found.get();
        List<Map<String, Object>> pairs = new ArrayList<>();
        for (PlanPair pair : r.plans()) {
            PlanDiff.Result diff = PlanDiff.compare(pair.before(), pair.after(), json, 0);
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("label", pair.label());
            p.put("changedAccess", diff.changes());
            p.put("unchangedAccess", diff.accesses().stream().filter(a -> !a.changed())
                    .map(a -> a.relation() + ": " + a.before()).toList());
            p.put("totalCostBefore", diff.costBefore());
            p.put("totalCostAfter", diff.costAfter());
            p.put("actualTimeMsBefore", diff.actualMsBefore());
            p.put("actualTimeMsAfter", diff.actualMsAfter());
            pairs.add(p);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("verificationId", r.verification().id());
        data.put("verdict", r.verdict() == null ? null : r.verdict().name());
        data.put("planPairs", pairs);
        if (pairs.isEmpty()) {
            data.put("note", "this verification recorded no plans");
        }
        return new ToolResult(data, List.of("verification:" + r.verification().id()));
    }
}
