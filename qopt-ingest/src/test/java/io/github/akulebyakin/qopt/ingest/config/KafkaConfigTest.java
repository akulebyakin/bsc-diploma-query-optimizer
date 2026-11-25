package io.github.akulebyakin.qopt.ingest.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import io.github.akulebyakin.qopt.commons.events.Topics;
import tools.jackson.databind.json.JsonMapper;

import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.util.unit.DataSize;

/** The Kafka beans can be built without a broker; the broker itself is covered by IngestIT. */
class KafkaConfigTest {

    private final KafkaConfig config = new KafkaConfig();
    private final KafkaProperties kafka = new KafkaProperties();
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void templateAndListenerFactoryHaveObservationAndErrorHandling() {
        var template = config.eventTemplate(kafka, json);
        assertThat(template).isNotNull();
        var factory = config.kafkaListenerContainerFactory(kafka, json);
        assertThat(factory.getContainerProperties().isObservationEnabled()).isTrue();
        assertThat(KafkaConfig.deadLetterTemplate(kafka, json)).isNotNull();
    }

    @Test
    void createsTheTopicsOfThisServiceWithTheConfiguredLayout() {
        IngestProperties properties = new IngestProperties(DataSize.ofMegabytes(8), 5000,
                new IngestProperties.KeyCache(Duration.ofMinutes(10)), new IngestProperties.TopicSettings(3, 1));
        assertThat(config.ingestTopics(properties)).isNotNull();
        assertThat(KafkaConfig.topics(properties))
                .extracting(NewTopic::name, NewTopic::numPartitions, t -> t.replicationFactor())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(Topics.INGEST_BATCH_RECEIVED, 3, (short) 1),
                        org.assertj.core.groups.Tuple.tuple(Topics.PROJECT_KEY_ROTATED, 3, (short) 1),
                        org.assertj.core.groups.Tuple.tuple(Topics.PROJECT_KEY_ROTATED + ".DLT", 3, (short) 1));
    }
}
