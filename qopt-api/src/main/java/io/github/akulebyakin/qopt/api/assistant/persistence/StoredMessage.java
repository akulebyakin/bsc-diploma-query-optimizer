package io.github.akulebyakin.qopt.api.assistant.persistence;

import java.time.Instant;

/**
 * One message of a conversation as kept in Redis.
 *
 * @param role        {@code USER} or {@code ASSISTANT}
 * @param language    {@code EN} or {@code RU}: of the question for a user message, of the answer requested otherwise
 * @param sources     null for a user message
 * @param feedback    {@code UP}, {@code DOWN} or null; assistant messages only
 * @param template    template id a user message was built from, null for typed text
 */
public record StoredMessage(String id, String role, String text, Instant createdAt, String language,
        StoredSources sources, String feedback, boolean containsSql, boolean changesData, String template) {

    public StoredMessage withFeedback(String rating) {
        return new StoredMessage(id, role, text, createdAt, language, sources, rating, containsSql, changesData,
                template);
    }
}
