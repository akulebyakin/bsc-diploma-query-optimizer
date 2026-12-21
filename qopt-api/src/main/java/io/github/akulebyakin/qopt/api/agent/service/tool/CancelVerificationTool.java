package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.List;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ToolResult;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationView;
import tools.jackson.databind.JsonNode;

/** {@code cancel_verification}: cancels a queued verification that the key's owner started (C-03), never others'. */
public class CancelVerificationTool implements AgentTool {

    private final VerificationService verifications;
    private final ProjectOf projectOf;

    public CancelVerificationTool(VerificationService verifications, ProjectOf projectOf) {
        this.verifications = verifications;
        this.projectOf = projectOf;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("cancel_verification",
                "Cancel a verification of this project that you started and that is still QUEUED; a running one "
                        + "cannot be cancelled.",
                """
                {"type":"object","properties":{
                  "verificationId":{"type":"integer","minimum":1}
                },"required":["verificationId"],"additionalProperties":false}""");
    }

    @Override
    public Action action() {
        return Action.CANCEL_OWN_VERIFICATION;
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
        VerificationView cancelled = verifications.cancel(id, false);
        return new ToolResult(VerificationFacts.of(cancelled), List.of("verification:" + cancelled.id()));
    }
}
