package io.github.akulebyakin.qopt.ingest.config;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.commons.events.ProjectKeyRotated;
import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import io.github.akulebyakin.qopt.commons.events.Topics;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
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
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Kafka producer and consumer of the ingest service (ADR 0018). Connection settings, idempotence and {@code acks}
 * come from {@code spring.kafka.*} (application.yml); this class fixes what must not be configurable: events are JSON
 * without type headers, the listener reads one explicit target type, and a record that still fails after the bounded
 * retries goes to the dead-letter topic. Observation is on for the template and the listener, so the trace context
 * travels in the record headers (ADR 0023).
 */
@Configuration(proxyBeanMethods = false)
public class KafkaConfig {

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
    ConcurrentKafkaListenerContainerFactory<String, ProjectKeyRotated> kafkaListenerContainerFactory(
            KafkaProperties kafka, JsonMapper json) {
        var values = new ErrorHandlingDeserializer<>(
                new JacksonJsonDeserializer<>(ProjectKeyRotated.class, json, false));
        var consumers = new DefaultKafkaConsumerFactory<>(kafka.buildConsumerProperties(), new StringDeserializer(),
                values);
        var factory = new ConcurrentKafkaListenerContainerFactory<String, ProjectKeyRotated>();
        factory.setConsumerFactory(consumers);
        factory.getContainerProperties().setObservationEnabled(true);
        factory.setCommonErrorHandler(new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(deadLetterTemplate(kafka, json)),
                new FixedBackOff(LISTENER_RETRY_INTERVAL_MS, LISTENER_RETRIES)));
        return factory;
    }

    /**
     * Dead letters keep the failed value as it was: raw bytes when the record could not be deserialised, otherwise
     * the event as JSON.
     */
    static KafkaTemplate<Object, Object> deadLetterTemplate(KafkaProperties kafka, JsonMapper json) {
        // suppliers: every producer gets its own serializers and closes them with itself
        var factory = new DefaultKafkaProducerFactory<Object, Object>(kafka.buildProducerProperties(),
                () -> new DelegatingByTypeSerializer(Map.of(String.class, new StringSerializer(),
                        byte[].class, new ByteArraySerializer())),
                () -> new DelegatingByTypeSerializer(Map.<Class<?>, Serializer<?>>of(
                        byte[].class, new ByteArraySerializer(),
                        QoptEvent.class, new JacksonJsonSerializer<QoptEvent>(json).noTypeInfo()), true));
        return new KafkaTemplate<>(factory);
    }

    /** The topics this service writes or reads, created at start-up if missing (no effect when they exist). */
    @Bean
    KafkaAdmin.NewTopics ingestTopics(IngestProperties properties) {
        return new KafkaAdmin.NewTopics(topics(properties).toArray(NewTopic[]::new));
    }

    static List<NewTopic> topics(IngestProperties properties) {
        int partitions = properties.topics().partitions();
        int replicas = properties.topics().replicas();
        return Stream.of(Topics.INGEST_BATCH_RECEIVED, Topics.PROJECT_KEY_ROTATED,
                        Topics.deadLetter(Topics.PROJECT_KEY_ROTATED))
                .map(name -> TopicBuilder.name(name).partitions(partitions).replicas(replicas).build())
                .toList();
    }
}
