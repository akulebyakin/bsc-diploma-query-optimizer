package io.github.akulebyakin.qopt.api.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class MessagingTest {

    final JsonMapper json = JsonMapper.builder().findAndAddModules().build();
    final EventCodec codec = new EventCodec(json);

    @Test
    void anEventIsReadBackWithItsType() {
        VerificationRequested event = VerificationRequested.of(Instant.parse("2026-11-25T10:00:00Z"), 4, 77);
        assertThat(codec.decode(json.writeValueAsString(event), VerificationRequested.class)).isEqualTo(event);
    }

    @Test
    void unreadableValuesAreRefused() {
        assertThatThrownBy(() -> codec.decode(null, VerificationRequested.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode(" ", VerificationRequested.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode("not json", VerificationRequested.class))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not a VerificationRequested");
        assertThatThrownBy(() -> codec.decode("null", VerificationRequested.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode("{\"eventId\":\"6f1c2a00-0000-0000-0000-000000000000\","
                + "\"schemaVersion\":1,\"occurredAt\":\"2026-11-25T10:00:00Z\",\"projectId\":0,"
                + "\"verificationId\":1}", VerificationRequested.class))
                .isInstanceOf(IllegalArgumentException.class);
        VerificationRequested future = new VerificationRequested(java.util.UUID.randomUUID(), 2, Instant.now(), 1, 1);
        assertThatThrownBy(() -> codec.decode(json.writeValueAsString(future), VerificationRequested.class))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("schema version 2");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aFailedPublishIsCountedAndDoesNotFailTheCaller() {
        KafkaTemplate<String, QoptEvent> kafka = mock(KafkaTemplate.class);
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        EventPublisher publisher = new EventPublisher(mock(ApplicationEventPublisher.class), kafka, meters);
        AnalysisRequested event = AnalysisRequested.of(Instant.now(), 3);

        when(kafka.send(anyString(), anyString(), any())).thenThrow(new IllegalStateException("no broker"));
        publisher.send(new EventPublisher.Committed(event));

        doReturn(CompletableFuture.failedFuture(new IllegalStateException("timeout")))
                .when(kafka).send(anyString(), anyString(), any());
        publisher.send(new EventPublisher.Committed(event));

        CompletableFuture<SendResult<String, QoptEvent>> sent = new CompletableFuture<>();
        doReturn(sent).when(kafka).send(anyString(), anyString(), any());
        publisher.send(new EventPublisher.Committed(event));
        sent.complete(null);

        assertThat(meters.get("qopt.events.publish.failures").tag("topic", Topics.ANALYSIS_REQUESTED).counter()
                .count()).isEqualTo(2.0);
        verify(kafka, org.mockito.Mockito.times(3)).send(eq(Topics.ANALYSIS_REQUESTED), eq("3"), eq(event));
    }

    @Test
    void publishingGoesThroughTheTransactionPhase() {
        ApplicationEventPublisher applicationEvents = mock(ApplicationEventPublisher.class);
        @SuppressWarnings("unchecked")
        EventPublisher publisher = new EventPublisher(applicationEvents, mock(KafkaTemplate.class),
                new SimpleMeterRegistry());
        AnalysisRequested event = AnalysisRequested.of(Instant.now(), 3);

        publisher.publishAfterCommit(event);

        verify(applicationEvents).publishEvent(new EventPublisher.Committed(event));
    }
}
