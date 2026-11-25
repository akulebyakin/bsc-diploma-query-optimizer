package io.github.akulebyakin.qopt.worker.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisTrigger;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.kafka.mock.MockConsumerFactory;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.support.TopicPartitionOffset;

/**
 * A real Spring Kafka listener container with the worker's error handler ({@link KafkaConfig}) on a
 * {@link MockConsumer}, no broker: an {@link Error} while handling one record must not stop the container (B12 defect).
 * The second test shows the behaviour the fix works around: an {@code Error} that reaches the container stops it.
 */
class ListenerContainerErrorTest {

    private static final String TOPIC = Topics.INGEST_BATCH_RECEIVED;
    private static final TopicPartition PARTITION = new TopicPartition(TOPIC, 0);

    private final EventCodec codec = new EventCodec(JsonMapper.builder().build());
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final MockConsumer<String, String> consumer = new MockConsumer<>("earliest");
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final List<ProducerRecord<String, String>> deadLetters = new CopyOnWriteArrayList<>();
    private KafkaMessageListenerContainer<String, String> container;

    @AfterEach
    void stop() {
        if (container != null) {
            container.stop();
        }
    }

    @SuppressWarnings("unchecked")
    private KafkaMessageListenerContainer<String, String> start(MessageListener<String, String> listener) {
        when(kafka.send(any(ProducerRecord.class))).thenAnswer(call -> {
            deadLetters.add(call.getArgument(0));
            return CompletableFuture.completedFuture(mock(SendResult.class));
        });
        consumer.updateBeginningOffsets(Map.of(PARTITION, 0L));
        // one record per poll: the error handler seeks back after a failed record, and the mock consumer does not
        // deliver a record twice, so each record is added by its own poll
        for (long offset = 0; offset < 3; offset++) {
            ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, offset, String.valueOf(offset + 1),
                    codec.encode(IngestBatchReceived.of(Instant.now(), offset + 1, 7)));
            consumer.schedulePollTask(() -> consumer.addRecord(record));
        }
        ContainerProperties properties = new ContainerProperties(new TopicPartitionOffset(TOPIC, 0, 0L));
        properties.setMessageListener(listener);
        properties.setAckMode(ContainerProperties.AckMode.RECORD);
        properties.setPollTimeout(50);
        KafkaMessageListenerContainer<String, String> started = new KafkaMessageListenerContainer<>(
                new MockConsumerFactory<>(() -> consumer), properties);
        started.setCommonErrorHandler(new KafkaConfig().workerErrorHandler(kafka,
                new WorkerKafkaProperties(true, 1, (short) 1, 2, Duration.ofMillis(10))));
        started.start();
        return started;
    }

    @Test
    @SuppressWarnings("unchecked")
    void containerGoesOnWithTheNextRecordAfterAnError() {
        AnalysisTrigger analyses = mock(AnalysisTrigger.class);
        List<Long> analysed = new CopyOnWriteArrayList<>();
        when(analyses.runAutomatic(anyLong())).thenAnswer(call -> {
            long project = call.getArgument(0);
            if (project == 1) {
                throw new NoClassDefFoundError("org/testcontainers/postgresql/PostgreSQLContainer");
            }
            if (project == 2) {
                throw new StackOverflowError();
            }
            analysed.add(project);
            return Optional.empty();
        });
        WorkerListeners listeners = new WorkerListeners(codec, mock(ObjectProvider.class), analyses, meters);

        container = start(listeners::batchReceived);

        await().atMost(Duration.ofSeconds(20)).until(() -> analysed, a -> a.contains(3L));
        assertThat(container.isRunning()).isTrue();
        assertThat(meters.get(WorkerListeners.ERRORS).tag("listener", WorkerListeners.BATCH_RECEIVED).counter()
                .count()).isEqualTo(2);
        // both failed records went to the dead-letter topic at once, without retries
        assertThat(deadLetters).extracting(ProducerRecord::topic).containsExactly(Topics.deadLetter(TOPIC),
                Topics.deadLetter(TOPIC));
        assertThat(deadLetters).extracting(ProducerRecord::key).containsExactly("1", "2");
    }

    @Test
    void anErrorThatReachesTheContainerStopsIt() {
        // what happened before the fix (B12): the error handler handles exceptions only
        container = start(record -> {
            throw new NoClassDefFoundError("org/testcontainers/postgresql/PostgreSQLContainer");
        });

        await().atMost(Duration.ofSeconds(20)).until(() -> !container.isRunning());
        assertThat(deadLetters).isEmpty();
    }
}
