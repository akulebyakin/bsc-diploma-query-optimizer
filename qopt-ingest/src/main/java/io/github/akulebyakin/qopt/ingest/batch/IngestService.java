package io.github.akulebyakin.qopt.ingest.batch;

import java.time.Clock;
import java.time.Instant;

import io.github.akulebyakin.qopt.ingest.contact.CollectorContactRepository;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores a validated batch in one transaction and announces it. The Kafka event is published only after the commit
 * ({@link BatchEventPublisher}), so a consumer never sees an event for rows it cannot read, and a rolled-back batch
 * publishes nothing. Every accepted batch is also recorded as a contact of the collector (ADR 0060); an empty batch
 * that reports no dropped events is a heartbeat and is recorded only there.
 */
@Service
public class IngestService {

    private final IngestRepository repository;
    private final CollectorContactRepository contacts;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    IngestService(IngestRepository repository, CollectorContactRepository contacts, ApplicationEventPublisher events,
            Clock clock) {
        this.repository = repository;
        this.contacts = contacts;
        this.events = events;
        this.clock = clock;
    }

    /** Stores a mapping report (ADR 0064) and returns its id; no event, the worker reads it at analysis time. */
    @Transactional
    public long storeMapping(long projectId, MappingReport report) {
        return repository.storeMapping(projectId, report, clock.instant());
    }

    /** Stores the result of a version test (ADR 0093) and returns its id; no event, only the web API reads it. */
    @Transactional
    public long storeVersionTest(long projectId, VersionTestReport report) {
        return repository.storeVersionTest(projectId, report, clock.instant());
    }

    /**
     * Records a heartbeat: an accepted batch without statements. No batch row, no event, but the lag of its Kafka topics,
     * which grows exactly when a listener no longer works.
     */
    @Transactional
    public void heartbeat(long projectId, EventBatch batch) {
        Instant receivedAt = clock.instant();
        repository.storeQueues(projectId, batch.queues(), receivedAt);
        contacts.seen(projectId, receivedAt, false);
    }

    /** Stores the batch under the project and returns the batch id. */
    @Transactional
    public long store(long projectId, EventBatch batch) {
        Instant receivedAt = clock.instant();
        long batchId = repository.store(projectId, batch, receivedAt);
        repository.storeQueues(projectId, batch.queues(), receivedAt);
        contacts.seen(projectId, receivedAt, batch.hasData());
        events.publishEvent(new BatchStored(projectId, batchId, receivedAt));
        return batchId;
    }
}
