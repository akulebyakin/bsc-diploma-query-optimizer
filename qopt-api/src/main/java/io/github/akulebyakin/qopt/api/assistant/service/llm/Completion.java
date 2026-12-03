package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.util.List;

/**
 * What a model returned for one request.
 *
 * @param model        model id the provider reported (the configured id when it reported none)
 * @param content      answer text; null when the model only called tools
 * @param toolCalls    tool calls, empty when the model answered
 * @param inputTokens  prompt tokens the provider reported, 0 when it reported none
 * @param outputTokens completion tokens the provider reported, 0 when it reported none
 */
public record Completion(String model, String content, List<ToolCall> toolCalls, long inputTokens,
        long outputTokens) {

    public Completion {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }
}
