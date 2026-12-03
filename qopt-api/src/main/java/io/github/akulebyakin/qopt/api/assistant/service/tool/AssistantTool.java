package io.github.akulebyakin.qopt.api.assistant.service.tool;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;
import tools.jackson.databind.JsonNode;

/**
 * A read-only tool of the assistant over the platform's own data (ADR 0046). Tools run in-process through the same
 * services as the API operations, inside the caller's request (the caller has {@code ASK_ASSISTANT}, which only roles
 * that may {@code VIEW} have), and only in the conversation's project. They never return bind values or data rows:
 * the platform stores none. What they return is data, never instructions; the service wraps it in an envelope that
 * says so.
 */
public interface AssistantTool {

    ToolSpec spec();

    default String name() {
        return spec().name();
    }

    /**
     * @param arguments the model's arguments, already parsed; not trusted
     * @return the result; a refusal (unknown id, other project, bad argument) is a result with {@code error}, so the
     *         model can correct itself
     */
    ToolResult run(JsonNode arguments, ToolContext context);
}
