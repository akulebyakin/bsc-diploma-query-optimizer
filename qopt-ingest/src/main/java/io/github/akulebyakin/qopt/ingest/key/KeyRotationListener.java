package io.github.akulebyakin.qopt.ingest.key;

import io.github.akulebyakin.qopt.commons.events.ProjectKeyRotated;
import io.github.akulebyakin.qopt.commons.events.Topics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Evicts the key cache when the API service replaced a project's key (ADR 0018, ADR 0022), so the old key stops
 * working at once instead of after the cache TTL. Idempotent: a redelivered event clears the cache again.
 */
@Component
class KeyRotationListener {

    private static final Logger log = LoggerFactory.getLogger(KeyRotationListener.class);

    private final ProjectKeyRepository keys;

    KeyRotationListener(ProjectKeyRepository keys) {
        this.keys = keys;
    }

    @KafkaListener(topics = Topics.PROJECT_KEY_ROTATED, groupId = "${spring.application.name}")
    void keyRotated(ProjectKeyRotated event) {
        keys.evictAll();
        log.info("Key cache cleared: project={} event={}", event.projectId(), event.eventId());
    }
}
