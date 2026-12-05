package io.github.akulebyakin.qopt.api.assistant.service.llm;

/**
 * A tool call the model asked for.
 *
 * @param id        the call's id, echoed in the tool result
 * @param name      tool name
 * @param arguments JSON object text as the model wrote it (not trusted: the tool parses and checks it)
 */
public record ToolCall(String id, String name, String arguments) {
}
