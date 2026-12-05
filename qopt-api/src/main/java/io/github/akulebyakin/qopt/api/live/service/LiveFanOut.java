package io.github.akulebyakin.qopt.api.live.service;

import java.util.function.BiConsumer;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Fan-out of live snapshots to every {@code qopt-api} replica through Redis publish/subscribe: the replica whose
 * Kafka consumer handled a batch publishes the snapshot on {@code qopt:api:live:events:<projectId>}; every replica
 * subscribes to the pattern ({@code LiveConfig}) and passes the snapshot to its own open streams. Kafka stays the
 * ingest broker; Redis carries only the derived counts, never SQL text, parameters or keys. A message lost while a
 * replica is disconnected from Redis is replaced by the next periodic snapshot.
 */
@Component
public class LiveFanOut implements MessageListener {

    static final String CHANNEL_PREFIX = CacheConfig.KEY_PREFIX + "live:events:";
    /** Pattern every replica subscribes to. */
    public static final String CHANNEL_PATTERN = CHANNEL_PREFIX + "*";

    private static final Logger log = LoggerFactory.getLogger(LiveFanOut.class);

    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private volatile BiConsumer<Long, LiveSnapshot> receiver = (projectId, snapshot) -> { };

    public LiveFanOut(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    /** Where received snapshots go on this replica (the stream registry). */
    public void receiveWith(BiConsumer<Long, LiveSnapshot> receiver) {
        this.receiver = receiver;
    }

    void publish(LiveSnapshot snapshot) {
        redis.convertAndSend(CHANNEL_PREFIX + snapshot.projectId(), json.writeValueAsString(snapshot));
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            LiveSnapshot snapshot = json.readValue(message.getBody(), LiveSnapshot.class);
            receiver.accept(snapshot.projectId(), snapshot);
        } catch (RuntimeException e) {
            log.warn("Live snapshot from Redis not delivered ({})", e.getClass().getSimpleName());
        }
    }
}
