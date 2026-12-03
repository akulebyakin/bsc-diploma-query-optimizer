package io.github.akulebyakin.qopt.api.assistant.persistence;

import java.time.Duration;
import java.util.Optional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Conversations of the assistant in Redis (ADR 0022, 0046): one JSON value per conversation under
 * {@code qopt:api:assistant:conversation:<id>}, lifetime renewed on every write. Message text lives only here, for at
 * most the lifetime, and never in logs or the platform database.
 */
@Repository
public class ConversationStore {

    static final String PREFIX = "qopt:api:assistant:conversation:";

    private final StringRedisTemplate redis;
    private final JsonMapper json;

    public ConversationStore(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public void save(StoredConversation conversation, Duration ttl) {
        redis.opsForValue().set(PREFIX + conversation.id(), json.writeValueAsString(conversation), ttl);
    }

    public Optional<StoredConversation> find(String id) {
        String value = redis.opsForValue().get(PREFIX + id);
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(json.readValue(value, StoredConversation.class));
        } catch (JacksonException e) {
            // a value of an older shape: treat the conversation as expired
            return Optional.empty();
        }
    }

    /** Seconds the conversation still lives, or empty when it is gone. */
    public Optional<Long> secondsLeft(String id) {
        Long ttl = redis.getExpire(PREFIX + id);
        return ttl == null || ttl < 0 ? Optional.empty() : Optional.of(ttl);
    }
}
