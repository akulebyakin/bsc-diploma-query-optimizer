package io.github.akulebyakin.qopt.ingest.config;

import io.github.akulebyakin.qopt.ingest.key.ProjectKeyRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

/**
 * Redis cache of the ingest service (ADR 0022): {@code projectByKeyDigest} with the key prefix {@code qopt:ingest:},
 * values as JSON, TTL from {@code qopt.ingest.key-cache.ttl}. A Redis failure never fails a request: the error is
 * logged (without the cache key) and the value is read from the database, so an outage only makes ingest slower.
 * Only clearing the cache after a key rotation fails loudly (see {@link LoggingCacheErrorHandler}).
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    /** Prefix of every Redis key written by this service (ADR 0022). */
    static final String KEY_PREFIX = "qopt:ingest:";

    private static final Logger log = LoggerFactory.getLogger(CacheConfig.class);

    @Bean
    RedisCacheManagerBuilderCustomizer projectKeyCache(IngestProperties properties) {
        RedisCacheConfiguration projectByKeyDigest = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(KEY_PREFIX)
                .entryTtl(properties.keyCache().ttl())
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(new JacksonJsonRedisSerializer<>(Long.class)));
        return builder -> builder.withCacheConfiguration(ProjectKeyRepository.CACHE, projectByKeyDigest);
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    /** Logs the operation and the exception type only: cache keys are key digests and stay out of the logs. */
    static final class LoggingCacheErrorHandler implements CacheErrorHandler {

        @Override
        public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
            warn("get", cache, exception);
        }

        @Override
        public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
            warn("put", cache, exception);
        }

        @Override
        public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
            warn("evict", cache, exception);
        }

        /**
         * A failed clear is rethrown: it happens when a key was replaced, and the old key must not keep working until
         * the TTL ends. The Kafka listener retries and finally sends the event to the dead-letter topic.
         */
        @Override
        public void handleCacheClearError(RuntimeException exception, Cache cache) {
            warn("clear", cache, exception);
            throw exception;
        }

        private static void warn(String operation, Cache cache, RuntimeException exception) {
            log.warn("Cache {} failed: cache={} ({}); falling back to the database", operation, cache.getName(),
                    exception.getClass().getSimpleName());
        }
    }
}
