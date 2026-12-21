package io.github.akulebyakin.qopt.ingest.batch;

import java.time.Clock;
import java.time.Instant;

import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores a validated batch in one transaction and announces it. The Kafka event is published only after the commit
 * ({@link BatchEventPublisher}), so a consumer never sees an event for rows it cannot read, and a rolled-back batch
 * publishes nothing.
 */
@Service
public class IngestService {

    private final IngestRepository repository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    IngestService(IngestRepository repository, ApplicationEventPublisher events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
    }

    /** Stores a mapping report (ADR 0059) and returns its id; no event, the worker reads it at analysis time. */
    @Transactional
    public long storeMapping(long projectId, MappingReport report) {
        return repository.storeMapping(projectId, report, clock.instant());
    }

    /** Stores the batch under the project and returns the batch id. */
    @Transactional
    public long store(long projectId, EventBatch batch) {
        Instant receivedAt = clock.instant();
        long batchId = repository.store(projectId, batch, receivedAt);
        events.publishEvent(new BatchStored(projectId, batchId, receivedAt));
        return batchId;
    }
}
