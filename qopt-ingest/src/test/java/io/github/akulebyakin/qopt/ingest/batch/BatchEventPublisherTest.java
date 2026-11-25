package io.github.akulebyakin.qopt.ingest.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

@ExtendWith(OutputCaptureExtension.class)
class BatchEventPublisherTest {

    private static final Instant RECEIVED = Instant.parse("2026-11-25T10:00:00Z");

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, QoptEvent> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final BatchEventPublisher publisher = new BatchEventPublisher(kafka, new IngestMetrics(registry));

    private double failures() {
        return registry.get(IngestMetrics.PUBLISH_FAILURES).tag("topic", Topics.INGEST_BATCH_RECEIVED).counter().count();
    }

    @Test
    void publishesTheBatchEventKeyedByProject() {
        when(kafka.send(anyString(), anyString(), any())).thenReturn(new CompletableFuture<SendResult<String, QoptEvent>>());
        publisher.publish(new BatchStored(3, 41, RECEIVED));

        ArgumentCaptor<QoptEvent> event = ArgumentCaptor.forClass(QoptEvent.class);
        verify(kafka).send(eq(Topics.INGEST_BATCH_RECEIVED), eq("3"), event.capture());
        IngestBatchReceived received = (IngestBatchReceived) event.getValue();
        assertThat(received.projectId()).isEqualTo(3);
        assertThat(received.batchId()).isEqualTo(41);
        assertThat(received.occurredAt()).isEqualTo(RECEIVED);
        assertThat(received.schemaVersion()).isEqualTo(QoptEvent.CURRENT_SCHEMA_VERSION);
        assertThat(failures()).isZero();
    }

    @Test
    void failedSendIsCountedAndLoggedWithoutRetry(CapturedOutput output) {
        when(kafka.send(anyString(), anyString(), any()))
                .thenReturn(CompletableFuture.failedFuture(new TimeoutException("broker down")));
        publisher.publish(new BatchStored(3, 41, RECEIVED));

        assertThat(failures()).isEqualTo(1);
        assertThat(output.getAll()).contains("Event not published: topic=qopt.ingest.batch-received project=3")
                .contains("(TimeoutException)");
    }

    @Test
    void sendThatThrowsIsCountedAndDoesNotFailTheRequest() {
        when(kafka.send(anyString(), anyString(), any())).thenThrow(new TimeoutException("no metadata"));
        publisher.publish(new BatchStored(3, 41, RECEIVED));
        assertThat(failures()).isEqualTo(1);
    }
}
