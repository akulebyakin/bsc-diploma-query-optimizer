package io.github.akulebyakin.qopt.api.assistant.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * A conversation in Redis: its owner, its project, the problem or the kind of problem it is pinned to (kept for
 * its whole life, also when older messages are dropped) and its last messages.
 */
public record StoredConversation(String id, long projectId, long userId, Long problemId, ProblemType problemType,
        Instant createdAt,
        List<StoredMessage> messages) {

    public StoredConversation {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }

    /** This conversation with the message added, keeping the last {@code keep} messages. */
    public StoredConversation append(StoredMessage message, int keep) {
        List<StoredMessage> all = new ArrayList<>(messages);
        all.add(message);
        List<StoredMessage> kept = all.size() <= keep ? all : all.subList(all.size() - keep, all.size());
        return new StoredConversation(id, projectId, userId, problemId, problemType, createdAt, kept);
    }

    /** This conversation with one message replaced (same id). */
    public StoredConversation replace(StoredMessage message) {
        return new StoredConversation(id, projectId, userId, problemId, problemType, createdAt, messages.stream()
                .map(m -> m.id().equals(message.id()) ? message : m).toList());
    }
}
