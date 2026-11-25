package io.github.akulebyakin.qopt.api.verification.service;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.messaging.EventCodec;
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
 * Verify form, which users open again after a verification ("Verify again"). Idempotent: a redelivered event clears
 * the cache again. Statuses and results are never cached; they are read from the database on every request.
 */
@Component
public class VerificationEventsListener {

    private static final Logger log = LoggerFactory.getLogger(VerificationEventsListener.class);

    private final EventCodec codec;
    private final CacheManager caches;

    public VerificationEventsListener(EventCodec codec, CacheManager caches) {
        this.codec = codec;
        this.caches = caches;
    }

    @KafkaListener(id = "qopt-api-verification-completed", idIsGroup = false,
            topics = Topics.VERIFICATION_COMPLETED)
    public void verificationCompleted(String value) {
        VerificationCompleted event = codec.decode(value, VerificationCompleted.class);
        Cache cache = caches.getCache(CacheConfig.RECORDED_REQUESTS);
        if (cache != null) {
            cache.clear();
        }
        log.info("Verification completed: project={} verification={} status={} event={}; options cache cleared",
                event.projectId(), event.verificationId(), event.status(), event.eventId());
    }
}
