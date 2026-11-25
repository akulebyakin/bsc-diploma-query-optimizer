package io.github.akulebyakin.qopt.worker.messaging;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.commons.events.Topics;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Topics and error handling of the worker's listeners (ADR 0018). A record whose handling throws is retried
 * {@code qopt.worker.kafka.retries} times, then published unchanged to {@code <topic>.DLT} (same partition) and
 * skipped; an unreadable record, and a record whose handling threw an {@link Error} that the listener contained
 * ({@link ListenerErrorException}), go there at once. A verification that fails during its replay is not such an error:
 * the job ends FAILED in the database and the record counts as handled.
 */
@Configuration
@EnableConfigurationProperties(WorkerKafkaProperties.class)
class KafkaConfig {

    /** Topics the worker consumes; each gets a dead-letter topic. */
    static final List<String> CONSUMED = List.of(Topics.VERIFICATION_REQUESTED, Topics.ANALYSIS_REQUESTED,
            Topics.INGEST_BATCH_RECEIVED);
    /** Topics the worker produces. */
    static final List<String> PRODUCED = List.of(Topics.VERIFICATION_COMPLETED, Topics.ANALYSIS_COMPLETED);

    @Bean
    KafkaAdmin.NewTopics workerTopics(WorkerKafkaProperties properties) {
        return new KafkaAdmin.NewTopics(topics(properties).toArray(NewTopic[]::new));
    }

    /** The consumed topics with their dead-letter topics, and the produced topics. */
    static List<NewTopic> topics(WorkerKafkaProperties properties) {
        List<NewTopic> topics = new ArrayList<>();
        for (String topic : CONSUMED) {
            topics.add(new NewTopic(topic, properties.partitions(), properties.replicas()));
            topics.add(new NewTopic(Topics.deadLetter(topic), properties.partitions(), properties.replicas()));
        }
        for (String topic : PRODUCED) {
            topics.add(new NewTopic(topic, properties.partitions(), properties.replicas()));
        }
        return topics;
    }

    @Bean
    CommonErrorHandler workerErrorHandler(KafkaOperations<String, String> kafka, WorkerKafkaProperties properties) {
        // <topic>.DLT as named in Topics (ADR 0018); Spring Kafka's own default suffix is "-dlt"
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, error) -> new TopicPartition(Topics.deadLetter(record.topic()), record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(properties.retryInterval().toMillis(), properties.retries()));
        handler.addNotRetryableExceptions(UnreadableEventException.class, ListenerErrorException.class);
        return handler;
    }
}
