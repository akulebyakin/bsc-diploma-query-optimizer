package io.github.akulebyakin.qopt.ingest.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.ingest.contact.CollectorContactRepository;
import io.github.akulebyakin.qopt.protocol.QueueLag;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

class IngestServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    private final IngestRepository repository = mock(IngestRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final CollectorContactRepository contacts = mock(CollectorContactRepository.class);
    private final IngestService service = new IngestService(repository, contacts, events,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void storesAndRaisesTheEventForThePublisher() {
        when(repository.store(7, TestBatches.twoStatements(), NOW)).thenReturn(42L);
        assertThat(service.store(7, TestBatches.twoStatements())).isEqualTo(42);
        verify(events).publishEvent(new BatchStored(7, 42, NOW));
        verify(contacts).seen(7, NOW, true);
    }

    @Test
    void heartbeatIsAContactWithTheKafkaLag() {
        List<QueueLag> queues = List.of(new QueueLag("billing", "orders", 12));
        service.heartbeat(7, TestBatches.queues(queues));
        verify(contacts).seen(7, NOW, false);
        verify(repository).storeQueues(7, queues, NOW);
        verifyNoMoreInteractions(repository, events);
    }

    @Test
    void failedStoreRaisesNoEvent() {
        when(repository.store(anyLong(), any(), any())).thenThrow(new DataIntegrityViolationException("x"));
        assertThatThrownBy(() -> service.store(7, TestBatches.twoStatements()))
                .isInstanceOf(DataIntegrityViolationException.class);
        verifyNoInteractions(events);
    }
}
