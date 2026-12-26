package io.github.akulebyakin.qopt.api.assistant.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/** What the assistant's operations return, independent of the web DTOs and of the Redis records. */
public final class AssistantViews {

    /** The label every generated text carries (UX specification D16). */
    public static final String LABEL = "Generated, not tested";

    private AssistantViews() {
    }

    public record Info(String model, String fallbackModel, int maxMessageLength, int historyMessages,
            long historyTtlHours, String label, String promptVersion) {
    }

    public record Sources(List<String> tools, List<String> refs, String model, boolean fallbackUsed,
            long inputTokens, long outputTokens, long latencyMs, String traceId) {

        public Sources {
            tools = List.copyOf(tools);
            refs = List.copyOf(refs);
        }
    }

    public record Message(String id, String role, String text, Instant createdAt, String language, String label,
            Sources sources, String feedback, boolean containsSql, boolean changesData, String template) {
    }

    public record Conversation(String id, long projectId, Long problemId, ProblemType problemType,
            Instant createdAt, Instant expiresAt, List<Message> messages) {

        public Conversation {
            messages = List.copyOf(messages);
        }
    }

    public record Exchange(Message question, Message answer) {
    }
}
