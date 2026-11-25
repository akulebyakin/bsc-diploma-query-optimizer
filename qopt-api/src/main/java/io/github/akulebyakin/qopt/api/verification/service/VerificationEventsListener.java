package io.github.akulebyakin.qopt.api.verification.service;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.messaging.EventCodec;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationRunRepository;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumer of {@code VerificationCompleted} (ADR 0018, architecture section 7): evicts the cached options of the
 * Verify form of the verified suggestion, which users open again after a verification ("Verify again"). Only that
 * suggestion's entry: Kafka delivers at least once (a record is delivered again after a rebalance), so a redelivered
 * or unrelated completion must not drop the entries of other suggestions. Idempotent. Statuses and results are never
 * cached; they are read from the database on every request.
 */
@Component
public class VerificationEventsListener {

    private static final Logger log = LoggerFactory.getLogger(VerificationEventsListener.class);

    private final EventCodec codec;
    private final CacheManager caches;
    private final VerificationRunRepository runs;

    public VerificationEventsListener(EventCodec codec, CacheManager caches, VerificationRunRepository runs) {
        this.codec = codec;
        this.caches = caches;
        this.runs = runs;
    }

    @KafkaListener(id = "qopt-api-verification-completed", idIsGroup = false,
            topics = Topics.VERIFICATION_COMPLETED)
    public void verificationCompleted(String value) {
        VerificationCompleted event = codec.decode(value, VerificationCompleted.class);
        Optional<Long> suggestionId = runs.findRecommendationId(event.verificationId());
        Cache cache = caches.getCache(CacheConfig.RECORDED_REQUESTS);
        if (cache != null && suggestionId.isPresent()) {
            cache.evict(suggestionId.get());
        }
        log.info("Verification completed: project={} verification={} status={} event={}; options of suggestion {} "
                        + "evicted", event.projectId(), event.verificationId(), event.status(), event.eventId(),
                suggestionId.map(String::valueOf).orElse("(unknown verification)"));
    }
}
