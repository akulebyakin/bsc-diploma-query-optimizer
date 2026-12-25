package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.verification.service.PlanPair;
import io.github.akulebyakin.qopt.api.verification.service.VariantStats;
import io.github.akulebyakin.qopt.api.verification.service.VerificationResultView;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code get_verification_result}: the verdict of a replay verification (ADR 0006) with its numbers and the recorded
 * plans as outlines, at most {@value #PLANS} pairs of at most {@value #OUTLINE_LINES} lines each, conditions masked.
 */
public class GetVerificationResultTool implements AssistantTool {

    static final int PLANS = 4;
    static final int OUTLINE_LINES = 25;

    private final VerificationService verifications;
    private final ProblemService problems;
    private final JsonMapper json;

    public GetVerificationResultTool(VerificationService verifications, ProblemService problems, JsonMapper json) {
        this.verifications = verifications;
        this.problems = problems;
        this.json = json;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_verification_result",
                "Get the result of one verification (replay of the recorded load on a database copy before and "
                        + "after a suggested change): verdict, ratio after/before with its confidence interval, the "
                        + "neutral zone, variation, median and p95 time of one request, and the execution plans as outlines.",
                """
                {"type":"object","properties":{
                  "verificationId":{"type":"integer","minimum":1}
                },"required":["verificationId"],"additionalProperties":false}""");
    }

    @Override
    public ToolResult run(JsonNode arguments, ToolContext context) {
        Optional<Long> id = Arguments.id(arguments, "verificationId");
        if (id.isEmpty()) {
            return ToolResult.error("verificationId is required; get_problem lists lastVerificationId of each "
                    + "suggestion");
        }
        Optional<VerificationResultView> found = VerificationReader.result(verifications, problems, id.get(), context);
        if (found.isEmpty()) {
            return ToolResult.error(VerificationReader.unknown(id.get()));
        }
        VerificationResultView r = found.get();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("verificationId", r.verification().id());
        data.put("suggestionId", r.suggestion().id());
        data.put("suggestionTitle", r.suggestion().title());
        data.put("suggestionKind", r.suggestion().kind().name());
        data.put("change", r.suggestion().change());
        data.put("problemId", r.verification().problemId());
        data.put("verdict", r.verdict() == null ? null : r.verdict().name());
        data.put("ratioAfterToBefore", round(r.ratio()));
        data.put("speedup", r.ratio() > 0 ? round(1 / r.ratio()) : null);
        data.put("confidenceInterval95", List.of(round(r.ciLower()), round(r.ciUpper())));
        data.put("neutralZone", List.of(r.neutralLower(), r.neutralUpper()));
        data.put("baselineCoefficientOfVariation", round(r.baselineCv()));
        if (!r.conditions().notes().isEmpty()) {
            data.put("notes", r.conditions().notes());
        }
        data.put("measuredRuns", r.measurements().size());
        data.put("before", stats(r.before()));
        data.put("after", stats(r.after()));
        List<Map<String, Object>> plans = new ArrayList<>();
        for (PlanPair pair : r.plans().subList(0, Math.min(PLANS, r.plans().size()))) {
            PlanDiff.Result diff = PlanDiff.compare(pair.before(), pair.after(), json, OUTLINE_LINES);
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("label", pair.label());
            p.put("planBefore", diff.outlineBefore());
            p.put("planAfter", diff.outlineAfter());
            plans.add(p);
        }
        data.put("plans", plans);
        if (r.plans().size() > PLANS) {
            data.put("plansOmitted", r.plans().size() - PLANS);
        }
        return new ToolResult(data, List.of("verification:" + r.verification().id(),
                "suggestion:" + r.suggestion().id()));
    }

    private static Map<String, Object> stats(VariantStats s) {
        if (s == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("medianMsPerRequest", round(s.medianMs()));
        m.put("p95MsPerRequest", round(s.p95Ms()));
        m.put("queriesPerRequest", round(s.queriesPerRequest()));
        return m;
    }

    static double round(double value) {
        return Math.round(value * 1000) / 1000d;
    }
}
