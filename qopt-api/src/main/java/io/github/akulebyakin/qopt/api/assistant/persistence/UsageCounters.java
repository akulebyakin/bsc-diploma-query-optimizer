package io.github.akulebyakin.qopt.api.assistant.persistence;

import java.time.Duration;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Per-user counters of the assistant in Redis, shared by every instance of the API (ADR 0046):
 * <ul>
 *   <li>messages in a fixed one-minute window, {@code qopt:api:assistant:rate:<user>:<minute>};</li>
 *   <li>tokens of the UTC day, {@code qopt:api:assistant:tokens:<user>:<yyyy-mm-dd>}.</li>
 * </ul>
 * Keys expire on their own; no counter holds message text.
 */
@Repository
public class UsageCounters {

    static final String RATE = "qopt:api:assistant:rate:";
    static final String TOKENS = "qopt:api:assistant:tokens:";

    private final StringRedisTemplate redis;

    public UsageCounters(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Counts one message in the window and returns the count including it. */
    public long countMessage(long userId, long minute) {
        String key = RATE + userId + ":" + minute;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1) {
            redis.expire(key, Duration.ofMinutes(2));
        }
        return count == null ? 0 : count;
    }

    public long tokensUsed(long userId, String day) {
        String value = redis.opsForValue().get(TOKENS + userId + ":" + day);
        return value == null ? 0 : Long.parseLong(value);
    }

    public void addTokens(long userId, String day, long tokens) {
        String key = TOKENS + userId + ":" + day;
        redis.opsForValue().increment(key, tokens);
        redis.expire(key, Duration.ofHours(48));
    }
}
