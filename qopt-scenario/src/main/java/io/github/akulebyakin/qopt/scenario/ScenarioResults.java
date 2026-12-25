package io.github.akulebyakin.qopt.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.akulebyakin.qopt.replay.Evidence;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The result document of a headless run: which scenario (its SHA-256), the verdict with its inputs, every measured run
 * time and the evidence of the replay. It contains no synthesized values (ADR 0005: they come from the copy and may be
 * personal data), only their digests.
 */
public final class ScenarioResults {

    /** Version of this result document. */
    public static final int RESULT_VERSION = 1;

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
            .findAndRegisterModules();

    private ScenarioResults() {
    }

    public static Map<String, Object> toMap(Scenario scenario, VerificationResult result) {
        VerdictResult v = result.verdict();
        Evidence e = result.evidence();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("resultVersion", RESULT_VERSION);
        out.put("scenario", Map.of("sha256", scenario.sha256(), "name", String.valueOf(scenario.name()),
                "kind", scenario.kind()));
        Map<String, Object> verdict = new LinkedHashMap<>();
        verdict.put("verdict", v.verdict().name());
        verdict.put("ratio", v.ratio());
        verdict.put("ciLower", v.ciLower());
        verdict.put("ciUpper", v.ciUpper());
        verdict.put("speedup", v.speedup());
        verdict.put("baselineCv", v.baselineCv());
        verdict.put("harmful", v.harmful());
        verdict.put("config", v.config());
        out.put("verdict", verdict);
        out.put("runsMs", Map.of("before", millis(result.wallNanos(Variant.BEFORE)),
                "after", millis(result.wallNanos(Variant.AFTER))));
        out.put("statementsPerRun", Map.of("before", result.statementCounts(Variant.BEFORE),
                "after", result.statementCounts(Variant.AFTER)));
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("change", e.change());
        evidence.put("snapshotSha256", e.snapshot().snapshotSha256());
        evidence.put("image", e.snapshot().imageReference());
        evidence.put("serverVersion", e.snapshot().serverVersion());
        evidence.put("dumpedFrom", e.snapshot().dumpedFrom());
        evidence.put("emptyQueryNanos", e.emptyQueryNanos());
        evidence.put("measurement", e.measurement());
        evidence.put("synthesis", e.synthesis());
        evidence.put("repetitionsPerRun", e.repetitions());
        evidence.put("statements", e.statements());
        evidence.put("beforeWorkload", e.beforeWorkload());
        evidence.put("afterWorkload", e.afterWorkload());
        evidence.put("notes", e.notes());
        evidence.put("startedAt", e.startedAt().toString());
        evidence.put("finishedAt", e.finishedAt().toString());
        out.put("evidence", evidence);
        return out;
    }

    public static String toJson(Scenario scenario, VerificationResult result) {
        try {
            return JSON.writeValueAsString(toMap(scenario, result));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static double[] millis(long[] nanos) {
        return Arrays.stream(nanos).mapToDouble(n -> n / 1_000_000d).toArray();
    }
}
