package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.List;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationView;
import tools.jackson.databind.JsonNode;

/** {@code get_verification}: status of a verification, to poll after {@code request_verification}. */
public class GetVerificationTool implements AgentTool {

    private final VerificationService verifications;
    private final ProjectOf projectOf;

    public GetVerificationTool(VerificationService verifications, ProjectOf projectOf) {
        this.verifications = verifications;
        this.projectOf = projectOf;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_verification",
                "Get the status of a verification of this project: QUEUED (with its queue position), RUNNING, DONE "
                        + "(with the verdict), FAILED, REFUSED or CANCELLED. A replay takes minutes: poll at most "
                        + "every 30 seconds, then read the numbers with get_verification_result.",
                """
                {"type":"object","properties":{
                  "verificationId":{"type":"integer","minimum":1}
                },"required":["verificationId"],"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.VIEW;
    }

    @Override
    public ToolResult run(JsonNode arguments, AgentPrincipal caller) {
        Long id = InProject.id(arguments, "verificationId").orElse(null);
        if (id == null) {
            return ToolResult.error(InProject.missing("verificationId"));
        }
        if (!InProject.owns(caller, projectOf.verification(id))) {
            return ToolResult.error(InProject.unknown("verification", id));
        }
        VerificationView v = verifications.get(id);
        return new ToolResult(VerificationFacts.of(v), List.of("verification:" + v.id()));
    }
}
