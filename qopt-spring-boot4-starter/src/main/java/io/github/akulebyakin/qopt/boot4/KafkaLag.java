package io.github.akulebyakin.qopt.boot4;

import io.github.akulebyakin.qopt.protocol.QueueLag;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.kafka.common.Metric;
import org.apache.kafka.common.MetricName;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

/**
 * Reads how many messages the Kafka listeners are behind (ADR 0113). The consumers keep this number themselves from
 * their last fetch, so nothing is asked from the broker.
 */
class KafkaLag implements Supplier<List<QueueLag>> {

    private final Supplier<KafkaListenerEndpointRegistry> registry;

    KafkaLag(Supplier<KafkaListenerEndpointRegistry> registry) {
        this.registry = registry;
    }

    @Override
    public List<QueueLag> get() {
        KafkaListenerEndpointRegistry listeners = registry.get();
        List<QueueLag> all = new ArrayList<>();
        if (listeners != null) {
            for (MessageListenerContainer container : listeners.getListenerContainers()) {
                add(container, all);
            }
        }
        return all;
    }

    private static void add(MessageListenerContainer container, List<QueueLag> all) {
        Collection<TopicPartition> partitions = container.getAssignedPartitions();
        String group = container.getGroupId();
        if (partitions == null || partitions.isEmpty() || group == null) {
            return;
        }
        Map<String, Double> lags = new HashMap<>();
        for (Map<MetricName, ? extends Metric> metrics : container.metrics().values()) {
            for (Map.Entry<MetricName, ? extends Metric> metric : metrics.entrySet()) {
                MetricName name = metric.getKey();
                if (name.name().equals("records-lag") && metric.getValue().metricValue() instanceof Double lag
                        && !lag.isNaN()) {
                    lags.put(key(name.tags().get("topic"), name.tags().get("partition")), lag);
                }
            }
        }
        Map<String, Long> topics = new HashMap<>();
        for (TopicPartition p : partitions) {
            String partition = String.valueOf(p.partition());
            Double lag = lags.get(key(p.topic(), partition));
            if (lag == null) {
                // Kafka clients before 4.1 write the dots of a topic as underscores
                lag = lags.get(key(p.topic().replace('.', '_'), partition));
            }
            if (lag != null) {
                topics.merge(p.topic(), Math.max(0, lag.longValue()), Long::sum);
            }
        }
        topics.forEach((topic, messages) -> all.add(new QueueLag(group, topic, messages)));
    }

    private static String key(String topic, String partition) {
        return topic + '/' + partition;
    }
}
