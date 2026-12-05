package io.github.akulebyakin.qopt.api.config;

import java.util.List;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import io.github.akulebyakin.qopt.commons.events.Topics;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Kafka producer and consumer of the API service (ADR 0018). Connection settings, idempotence and {@code acks} come
 * from {@code spring.kafka.*}; this class fixes what must not be configurable:
 * <ul>
 *   <li>events are JSON without type headers, keyed by the project ID;</li>
 *   <li>listeners receive the record value as a string and name the event type themselves
 *       ({@code EventCodec}); a record that still fails after the bounded retries, or cannot be read at all, is
 *       published unchanged to {@code <topic>.DLT};</li>
 *   <li>observation is on for the template and the listeners, so the W3C trace context of the HTTP request travels
 *       in the record headers ({@code traceparent}, ADR 0023).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KafkaTopicsProperties.class)
public class KafkaConfig {

    /** Topics the API publishes to (consumed by the worker; the key rotation by the ingest service). */
    static final List<String> PRODUCED = List.of(Topics.VERIFICATION_REQUESTED, Topics.ANALYSIS_REQUESTED,
            Topics.PROJECT_KEY_ROTATED);
    /** Topics the API consumes (published by the worker); each has a dead-letter topic. */
    static final List<String> CONSUMED = List.of(Topics.VERIFICATION_COMPLETED, Topics.ANALYSIS_COMPLETED);
    /**
     * Read by the live telemetry in its own group ({@code LiveIngestListener}); created if missing, so the listener
     * can start before the ingest service. No dead-letter topic of the API: the listener never fails a record.
     */
    static final List<String> LIVE_CONSUMED = List.of(Topics.INGEST_BATCH_RECEIVED);

    /** Retries of a failing record before it goes to the dead-letter topic, one second apart. */
    static final long LISTENER_RETRIES = 2;
    static final long LISTENER_RETRY_INTERVAL_MS = 1_000;

    @Bean
    KafkaTemplate<String, QoptEvent> eventTemplate(KafkaProperties kafka, JsonMapper json) {
        // suppliers: every producer gets its own serializers and closes them with itself
        var factory = new DefaultKafkaProducerFactory<String, QoptEvent>(kafka.buildProducerProperties(),
                StringSerializer::new, () -> new JacksonJsonSerializer<QoptEvent>(json).noTypeInfo());
        KafkaTemplate<String, QoptEvent> template = new KafkaTemplate<>(factory);
        template.setObservationEnabled(true);
        return template;
    }

    @Bean
    ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(KafkaProperties kafka) {
        var consumers = new DefaultKafkaConsumerFactory<>(kafka.buildConsumerProperties(), new StringDeserializer(),
                new StringDeserializer());
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(consumers);
        factory.getContainerProperties().setObservationEnabled(true);
        factory.setCommonErrorHandler(errorHandler(deadLetterTemplate(kafka)));
        return factory;
    }

    /** Retries, then {@code <topic>.DLT} on the same partition; an unreadable event is not retried. */
    static DefaultErrorHandler errorHandler(KafkaTemplate<String, String> deadLetters) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(deadLetters,
                (record, error) -> new TopicPartition(Topics.deadLetter(record.topic()), record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(LISTENER_RETRY_INTERVAL_MS, LISTENER_RETRIES));
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }

    /** Dead letters keep the failed value as it was received (a string). */
    static KafkaTemplate<String, String> deadLetterTemplate(KafkaProperties kafka) {
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(kafka.buildProducerProperties(),
                new StringSerializer(), new StringSerializer()));
    }

    /** The topics this service writes or reads, created at start-up if missing (no effect when they exist). */
    @Bean
    KafkaAdmin.NewTopics apiTopics(KafkaTopicsProperties properties) {
        return new KafkaAdmin.NewTopics(topics(properties).toArray(NewTopic[]::new));
    }

    static List<NewTopic> topics(KafkaTopicsProperties properties) {
        return Stream.of(PRODUCED.stream(), CONSUMED.stream(), CONSUMED.stream().map(Topics::deadLetter),
                        LIVE_CONSUMED.stream())
                .flatMap(names -> names)
                .map(name -> TopicBuilder.name(name).partitions(properties.partitions())
                        .replicas(properties.replicas()).build())
                .toList();
    }
}
