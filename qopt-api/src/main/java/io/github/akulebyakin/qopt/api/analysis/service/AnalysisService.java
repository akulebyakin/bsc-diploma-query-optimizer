package io.github.akulebyakin.qopt.api.analysis.service;

import java.time.Clock;
import java.time.Instant;

import io.github.akulebyakin.qopt.api.analysis.persistence.AnalysisRunRepository;
import io.github.akulebyakin.qopt.api.analysis.persistence.AnalysisRunRow;
import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.messaging.EventPublisher;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Analyses on demand for the experiment scripts (step B10, ADR 0018, 0021). The worker runs the analysis; the API only
 * publishes {@code AnalysisRequested} and reads the finished runs. The platform's synchronous
 * {@code POST /projects/{id}/analysis} becomes asynchronous here.
 */
@Service
public class AnalysisService {

    private final AnalysisRunRepository runs;
    private final EventPublisher events;
    private final Clock clock;

    public AnalysisService(AnalysisRunRepository runs, EventPublisher events, Clock clock) {
        this.runs = runs;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Requests an analysis of the project; the event is published after the existence check's transaction.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public AnalysisRequest request(long projectId) {
        requireProject(projectId);
        Instant now = clock.instant();
        events.publishAfterCommit(AnalysisRequested.of(now, projectId));
        return new AnalysisRequest(projectId, now);
    }

    /**
     * The newest finished analysis of the project, cached until the worker reports the next one
     * ({@code AnalysisCompleted}, {@link AnalysisEventsListener}).
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown project and when no analysis has run yet
     */
    @Cacheable(cacheNames = CacheConfig.LATEST_ANALYSIS, key = "#p0")
    @Transactional(readOnly = true)
    public AnalysisSummary latest(long projectId) {
        AnalysisRunRow row = runs.findNewest(projectId, Limit.of(1)).stream().findFirst().orElse(null);
        if (row == null) {
            requireProject(projectId);
            throw new ApiException(ErrorCode.NOT_FOUND, "no analysis has run yet");
        }
        return new AnalysisSummary(row.id(), row.projectId(), row.snapshotId(), row.startedAt(), row.finishedAt(),
                row.statements(), row.requests(), row.fullScanStatus(), row.problemsDetected());
    }

    private void requireProject(long projectId) {
        if (!runs.projectExists(projectId)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "unknown project");
        }
    }
}
