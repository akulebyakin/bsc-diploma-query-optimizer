package io.github.akulebyakin.qopt.api.live.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Live telemetry wiring: settings, and the Redis subscription of this replica to the snapshots that any replica
 * publishes ({@link LiveFanOut}). Its own listener container, separate from the one of Spring Session.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LiveProperties.class)
public class LiveConfig {

    @Bean
    @ConditionalOnProperty(name = "qopt.live.enabled", havingValue = "true", matchIfMissing = true)
    RedisMessageListenerContainer liveSnapshotSubscription(RedisConnectionFactory redis, LiveFanOut fanOut) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redis);
        container.addMessageListener(fanOut, new PatternTopic(LiveFanOut.CHANNEL_PATTERN));
        return container;
    }
}
