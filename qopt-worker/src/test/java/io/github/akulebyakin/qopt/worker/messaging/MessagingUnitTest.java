package io.github.akulebyakin.qopt.worker.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import io.github.akulebyakin.qopt.commons.events.AnalysisCompleted;
import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisObserver;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisTrigger;
import io.github.akulebyakin.qopt.worker.verification.VerificationObserver;
import io.github.akulebyakin.qopt.worker.verification.VerificationWorker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

/** Listeners, publisher and completion events without a broker: Kafka and the jobs are mocked. */
class MessagingUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    private final EventCodec codec = new EventCodec(JsonMapper.builder().build());
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final EventPublisher publisher = new EventPublisher(kafka, codec, meters);

    private static ConsumerRecord<String, String> record(String topic, String value) {
        return new ConsumerRecord<>(topic, 0, 0L, "1", value);
    }

    private double failures() {
        return failures(Topics.ANALYSIS_COMPLETED);
    }

    private double failures(String topic) {
        return meters.get("qopt.events.publish.failures").tag("topic", topic).counter().count();
    }

    @Test
    void publisherSendsKeyedByProjectAndCountsFailures() {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.<SendResult<String, String>>completedFuture(null))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")))
                .thenThrow(new IllegalStateException("no metadata"));
        AnalysisCompleted event = AnalysisCompleted.of(NOW, 3, 9);

        publisher.publish(event);
        verify(kafka).send(Topics.ANALYSIS_COMPLETED, "3", codec.encode(event));
        assertThat(failures()).isZero();
        publisher.publish(event);
        publisher.publish(event);
        assertThat(failures()).isEqualTo(2);
        assertThat(failures(Topics.VERIFICATION_COMPLETED)).as("other topic, registered at start-up").isZero();
        assertThat(meters.get("qopt.events.publish.failures").counters()).hasSize(KafkaConfig.PRODUCED.size());
    }

    @Test
    void completionsArePublishedWithTheFinalStatus() {
        EventPublisher spy = mock(EventPublisher.class);
        CompletionEvents completions = new CompletionEvents(spy, Clock.fixed(NOW, ZoneOffset.UTC));

        completions.finished(new VerificationObserver.Finished(41, 3, VerificationStatus.REFUSED, null,
                Duration.ofSeconds(1)));
        completions.finished(new AnalysisObserver.Finished(3, 9, AnalysisObserver.Trigger.AUTOMATIC,
                Duration.ofSeconds(2)));

        verify(spy).publish(org.mockito.ArgumentMatchers.argThat(e -> e instanceof VerificationCompleted v
                && v.verificationId() == 41 && v.status() == VerificationStatus.REFUSED && v.occurredAt().equals(NOW)));
        verify(spy).publish(org.mockito.ArgumentMatchers.argThat(e -> e instanceof AnalysisCompleted a
                && a.analysisRunId() == 9 && a.projectId() == 3));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listenersHandOverToTheJobs() {
        VerificationWorker worker = mock(VerificationWorker.class);
        AnalysisTrigger trigger = mock(AnalysisTrigger.class);
        ObjectProvider<VerificationWorker> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(worker);
        when(worker.run(41)).thenReturn(Optional.empty());
        WorkerListeners listeners = new WorkerListeners(codec, provider, trigger);

        listeners.verificationRequested(record(Topics.VERIFICATION_REQUESTED,
                codec.encode(VerificationRequested.of(NOW, 3, 41))));
        listeners.analysisRequested(record(Topics.ANALYSIS_REQUESTED, codec.encode(AnalysisRequested.of(NOW, 3))));
        listeners.batchReceived(record(Topics.INGEST_BATCH_RECEIVED,
                codec.encode(IngestBatchReceived.of(NOW, 3, 7))));

        verify(worker).run(41);
        verify(trigger).runRequested(3);
        verify(trigger).runAutomatic(3);
        assertThatThrownBy(() -> listeners.batchReceived(record(Topics.INGEST_BATCH_RECEIVED, "[]")))
                .isInstanceOf(UnreadableEventException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void verificationRequestIsLeftQueuedWhenThisWorkerRunsNoVerifications() {
        ObjectProvider<VerificationWorker> provider = mock(ObjectProvider.class);
        AnalysisTrigger trigger = mock(AnalysisTrigger.class);
        new WorkerListeners(codec, provider, trigger).verificationRequested(record(Topics.VERIFICATION_REQUESTED,
                codec.encode(VerificationRequested.of(NOW, 3, 41))));
        verify(provider).getIfAvailable();
        verify(trigger, never()).runRequested(eq(3L));
    }

    @Test
    void kafkaSettingsAreChecked() {
        assertThatThrownBy(() -> new WorkerKafkaProperties(true, 0, (short) 1, 2, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkerKafkaProperties(true, 1, (short) 1, -1, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        WorkerKafkaProperties ok = new WorkerKafkaProperties(true, 2, (short) 1, 2, Duration.ofMillis(10));
        KafkaConfig config = new KafkaConfig();
        assertThat(config.workerTopics(ok)).isNotNull();
        assertThat(KafkaConfig.topics(ok)).hasSize(KafkaConfig.CONSUMED.size() * 2
                + KafkaConfig.PRODUCED.size()).allSatisfy(t -> assertThat(t.numPartitions()).isEqualTo(2))
                .anySatisfy(t -> assertThat(t.name()).isEqualTo("qopt.verification.requested.DLT"));
        assertThat(config.workerErrorHandler(kafka, ok)).isNotNull();
    }
}
