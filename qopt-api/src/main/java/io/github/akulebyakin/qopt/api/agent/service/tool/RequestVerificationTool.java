package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.verification.service.SnapshotOption;
import io.github.akulebyakin.qopt.api.verification.service.StartRequest;
import io.github.akulebyakin.qopt.api.verification.service.VerificationOptions;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationView;
import io.github.akulebyakin.qopt.api.verification.service.WorkloadOption;
import tools.jackson.databind.JsonNode;

/**
 * {@code request_verification}: queues a replay of a suggestion, as the Verify form does (SCR-07), with the form's
 * defaults: the shortest recorded period that has requests and the newest database copy. The worker replays the
 * recorded workload on a copy of the database before and after the change; production is never touched.
 */
public class RequestVerificationTool implements AgentTool {

    private final VerificationService verifications;
    private final ProjectOf projectOf;

    public RequestVerificationTool(VerificationService verifications, ProjectOf projectOf) {
        this.verifications = verifications;
        this.projectOf = projectOf;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("request_verification",
                "Queue a verification of a suggested fix of this project: the platform replays the recorded "
                        + "workload on a copy of the database before and after the change and decides IMPROVES, "
                        + "NEUTRAL, DEGRADES or INCONCLUSIVE. Production is never changed. Uses the newest database "
                        + "copy and the shortest recorded period with requests unless given. Returns the verification; "
                        + "poll it with get_verification.",
                """
                {"type":"object","properties":{
                  "suggestionId":{"type":"integer","minimum":1},
                  "repetitions":{"type":"integer","minimum":10,"maximum":50,"description":"runs per variant, default 10"},
                  "workloadId":{"type":"string","description":"a workload id from an earlier refusal; default as above"},
                  "snapshotId":{"type":"integer","minimum":1,"description":"database copy; default the newest"}
                },"required":["suggestionId"],"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.START_VERIFICATION;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        Long id = InProject.id(arguments, "suggestionId").orElse(null);
        if (id == null) {
            return ToolResult.error(InProject.missing("suggestionId"));
        }
        if (!InProject.owns(caller, projectOf.suggestion(id))) {
            return ToolResult.error(InProject.unknown("suggestion", id));
        }
        VerificationOptions options = verifications.options(id);
        int repetitions = arguments.path("repetitions").isIntegralNumber() ? arguments.path("repetitions").asInt()
                : options.defaultRepetitions();
        String workloadId = arguments.path("workloadId").isString() ? arguments.path("workloadId").asString()
                : defaultWorkload(options).orElse(null);
        Long snapshotId = InProject.id(arguments, "snapshotId")
                .or(() -> options.snapshots().stream().findFirst().map(SnapshotOption::id)).orElse(null);
        if (snapshotId == null) {
            return new ToolResult(Map.of("code", "NO_SNAPSHOT", "error",
                    "the project has no database copy; a DBA adds one in the web interface"), List.of());
        }
        if (workloadId == null) {
            return new ToolResult(Map.of("code", "NO_WORKLOAD", "error",
                    "no request of this suggestion's endpoint was recorded in the last 30 days"), List.of());
        }
        VerificationView started = verifications.start(id, new StartRequest(snapshotId, workloadId, repetitions, null));
        Map<String, Object> data = VerificationFacts.of(started);
        data.put("workloadId", workloadId);
        data.put("snapshotId", snapshotId);
        data.put("next", "poll get_verification with verificationId " + started.id());
        return new ToolResult(data, List.of("verification:" + started.id()));
    }

    private static Optional<String> defaultWorkload(VerificationOptions options) {
        return options.workloads().stream().filter(w -> w.requests() > 0).map(WorkloadOption::id).findFirst();
    }
}
