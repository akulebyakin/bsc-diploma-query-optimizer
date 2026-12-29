package io.github.akulebyakin.qopt.boot3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.akulebyakin.qopt.protocol.QueueLag;
import java.util.List;
import java.util.Map;
import org.apache.kafka.common.Metric;
import org.apache.kafka.common.MetricName;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

/** Unread messages from the numbers that the consumers keep (ADR 0113). */
class KafkaLagTest {

    private final KafkaListenerEndpointRegistry registry = mock(KafkaListenerEndpointRegistry.class);

    private static MetricName name(String metric, String topic, int partition) {
        return new MetricName(metric, "consumer-fetch-manager-metrics", "",
                Map.of("topic", topic, "partition", String.valueOf(partition), "client-id", "c"));
    }

    private static Metric value(MetricName name, Object value) {
        return new Metric() {
            @Override
            public MetricName metricName() {
                return name;
            }

            @Override
            public Object metricValue() {
                return value;
            }
        };
    }

    @Test
    void addsUpThePartitionsOfEachTopicOnce() {
        MessageListenerContainer container = mock(MessageListenerContainer.class);
        when(registry.getListenerContainers()).thenReturn(List.of(container));
        when(container.getGroupId()).thenReturn("billing");
        when(container.getAssignedPartitions()).thenReturn(List.of(new TopicPartition("shop.orders", 0),
                new TopicPartition("shop.orders", 1), new TopicPartition("shop.orders", 2),
                new TopicPartition("mail.out", 0)));
        Map<MetricName, Metric> metrics = new java.util.HashMap<>();
        // Kafka clients from 4.1 give both spellings
        for (Object[] m : new Object[][] {{"shop.orders", 0, 5.0}, {"shop_orders", 0, 5.0}, {"shop_orders", 1, 7.0},
                {"shop_orders", 2, Double.NaN}, {"mail_out", 0, 0.0}, {"left", 0, 99.0}}) {
            MetricName name = name("records-lag", (String) m[0], (Integer) m[1]);
            metrics.put(name, value(name, m[2]));
        }
        MetricName average = name("records-lag-avg", "shop.orders", 0);
        metrics.put(average, value(average, 1000.0));
        doReturn(Map.of("c", metrics)).when(container).metrics();

        assertThat(new KafkaLag(() -> registry).get()).containsExactlyInAnyOrder(
                new QueueLag("billing", "shop.orders", 12), new QueueLag("billing", "mail.out", 0));
    }

    @Test
    void saysNothingWithoutListenersOrBeforeTheFirstFetch() {
        assertThat(new KafkaLag(() -> null).get()).isEmpty();
        MessageListenerContainer stopped = mock(MessageListenerContainer.class);
        when(registry.getListenerContainers()).thenReturn(List.of(stopped));
        assertThat(new KafkaLag(() -> registry).get()).isEmpty();
    }
}
