package io.github.akulebyakin.qopt.api.verification.service;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.verification.persistence.SuggestionFacts;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationRunRepository;
import io.github.akulebyakin.qopt.api.verification.persistence.WorkloadCounts;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * Counts the recorded requests of a suggestion (a scan of {@code statement_event}). The Verify form reads the cached
 * value (cache {@value CacheConfig#RECORDED_REQUESTS}, evicted when a verification completes, TTL as fallback); a
 * start always counts afresh, so a cached count never lets a verification without workload through.
 */
@Component
public class RecordedRequestsCounter {

    private final VerificationRunRepository runs;

    public RecordedRequestsCounter(VerificationRunRepository runs) {
        this.runs = runs;
    }

    /** Counts from the cache, keyed by the suggestion ID. */
    @Cacheable(cacheNames = CacheConfig.RECORDED_REQUESTS, key = "#p0.id()")
    public RecordedRequests cached(SuggestionFacts suggestion) {
        return count(suggestion);
    }

    /** Counts from the database. */
    public RecordedRequests count(SuggestionFacts suggestion) {
        WorkloadCounts counts = runs.countWorkload(suggestion.projectId(), suggestion.endpointId(),
                suggestion.fingerprintId());
        return new RecordedRequests(counts.last24h(), counts.last7d(), counts.last30d());
    }
}
