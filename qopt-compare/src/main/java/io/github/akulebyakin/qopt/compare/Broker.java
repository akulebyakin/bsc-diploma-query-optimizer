package io.github.akulebyakin.qopt.compare;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.GroupListing;
import org.apache.kafka.clients.admin.ListGroupsOptions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/** Kafka broker of one version. */
final class Broker implements AutoCloseable {

    static final int PORT = 19092;
    private static final DockerImageName IMAGE = DockerImageName.parse("apache/kafka:4.1.1");

    private final KafkaContainer container;
    private Admin admin;
    private KafkaProducer<String, String> producer;
    private KafkaConsumer<String, String> consumer;

    /** @param host name of the broker in the network of the versions */
    Broker(String host) {
        // the broker starts before it joins that network, so its own name has to stand for every address there
        container = new KafkaContainer(IMAGE).withListener(host + ":" + PORT).withExtraHost(host, "0.0.0.0");
    }

    /** @param topics created before the application starts, or it would notice them only minutes later */
    void start(Set<String> topics) throws InterruptedException, ExecutionException {
        container.start();
        Map<String, Object> client = Map.of("bootstrap.servers", container.getBootstrapServers());
        admin = Admin.create(client);
        admin.createTopics(topics.stream().map(t -> new NewTopic(t, 1, (short) 1)).toList()).all().get();
        producer = new KafkaProducer<>(client, new StringSerializer(), new StringSerializer());
        consumer = new KafkaConsumer<>(client, new StringDeserializer(), new StringDeserializer());
    }

    String containerId() {
        return container.getContainerId();
    }

    /** Waits until the application listens; a message sent earlier could be skipped. */
    void awaitListener(String topic, Duration timeout) throws InterruptedException, ExecutionException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!hasListener(topic)) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("the application does not listen to the topic " + topic);
            }
            Thread.sleep(100);
        }
    }

    private boolean hasListener(String topic) throws InterruptedException, ExecutionException {
        List<String> groups = admin.listGroups(ListGroupsOptions.forConsumerGroups()).all().get().stream()
                .map(GroupListing::groupId).toList();
        return admin.describeConsumerGroups(groups).all().get().values().stream()
                .flatMap(g -> g.members().stream()).flatMap(m -> m.assignment().topicPartitions().stream())
                .anyMatch(p -> p.topic().equals(topic));
    }

    void send(Trigger.Message message) throws InterruptedException, ExecutionException {
        producer.send(new ProducerRecord<>(message.topic(), message.key(), message.value())).get();
    }

    /** Next offset of every partition of the topics; a topic that does not exist yet is left out. */
    Map<TopicPartition, Long> ends(List<String> topics) {
        Map<String, List<PartitionInfo>> existing = consumer.listTopics();
        List<TopicPartition> partitions = topics.stream().flatMap(t -> existing.getOrDefault(t, List.of()).stream())
                .map(p -> new TopicPartition(p.topic(), p.partition())).toList();
        return partitions.isEmpty() ? Map.of() : consumer.endOffsets(partitions);
    }

    /** Values of the messages written since the offsets, per topic and partition in order. */
    Map<String, List<String>> since(Map<TopicPartition, Long> from, List<String> topics, Duration timeout) {
        Map<TopicPartition, Long> ends = ends(topics);
        Map<String, List<String>> messages = new HashMap<>();
        if (ends.isEmpty()) {
            return messages;
        }
        consumer.assign(ends.keySet());
        ends.keySet().forEach(p -> consumer.seek(p, from.getOrDefault(p, 0L)));
        long deadline = System.nanoTime() + timeout.toNanos();
        while (ends.entrySet().stream().anyMatch(e -> consumer.position(e.getKey()) < e.getValue())) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("messages of " + topics + " could not be read in time");
            }
            for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(200))) {
                messages.computeIfAbsent(r.topic(), t -> new ArrayList<>()).add(r.value() == null ? "null" : r.value());
            }
        }
        return messages;
    }

    @Override
    public void close() {
        if (admin != null) {
            admin.close(Duration.ZERO);
        }
        if (producer != null) {
            producer.close(Duration.ZERO);
        }
        if (consumer != null) {
            consumer.close();
        }
        container.stop();
    }
}
