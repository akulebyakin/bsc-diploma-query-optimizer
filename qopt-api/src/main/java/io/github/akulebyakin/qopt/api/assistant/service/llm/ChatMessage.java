package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.util.List;

/**
 * One message of the chat-completions protocol. A model's turn that calls tools has {@code toolCalls} and usually no
 * text; the answer to a call has role {@link Role#TOOL} and the call's id.
 */
public record ChatMessage(Role role, String content, List<ToolCall> toolCalls, String toolCallId) {

    /** Roles of the OpenAI-compatible protocol. */
    public enum Role { SYSTEM, USER, ASSISTANT, TOOL }

    public ChatMessage {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public static ChatMessage system(String text) {
        return new ChatMessage(Role.SYSTEM, text, List.of(), null);
    }

    public static ChatMessage user(String text) {
        return new ChatMessage(Role.USER, text, List.of(), null);
    }

    public static ChatMessage assistant(String text) {
        return new ChatMessage(Role.ASSISTANT, text, List.of(), null);
    }

    public static ChatMessage toolCalls(String text, List<ToolCall> calls) {
        return new ChatMessage(Role.ASSISTANT, text, calls, null);
    }

    public static ChatMessage toolResult(String callId, String result) {
        return new ChatMessage(Role.TOOL, result, List.of(), callId);
    }
}
