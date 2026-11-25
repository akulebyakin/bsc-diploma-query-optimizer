package io.github.akulebyakin.qopt.api.analysis.service;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.messaging.EventCodec;
import io.github.akulebyakin.qopt.commons.events.AnalysisCompleted;
import io.github.akulebyakin.qopt.commons.events.Topics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumer of {@code AnalysisCompleted} (ADR 0018): evicts the cached latest analysis of the project, so the next
 * {@code GET /projects/{id}/analyses/latest} returns the new run. Idempotent.
 */
@Component
public class AnalysisEventsListener {

    private static final Logger log = LoggerFactory.getLogger(AnalysisEventsListener.class);

    private final EventCodec codec;
    private final CacheManager caches;

    public AnalysisEventsListener(EventCodec codec, CacheManager caches) {
        this.codec = codec;
        this.caches = caches;
    }

    @KafkaListener(id = "qopt-api-analysis-completed", idIsGroup = false, topics = Topics.ANALYSIS_COMPLETED)
    public void analysisCompleted(String value) {
        AnalysisCompleted event = codec.decode(value, AnalysisCompleted.class);
        Cache cache = caches.getCache(CacheConfig.LATEST_ANALYSIS);
        if (cache != null) {
            cache.evict(event.projectId());
        }
        log.info("Analysis completed: project={} run={} event={}; latest analysis evicted", event.projectId(),
                event.analysisRunId(), event.eventId());
    }
}
