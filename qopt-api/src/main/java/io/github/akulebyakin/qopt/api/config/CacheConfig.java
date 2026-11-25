package io.github.akulebyakin.qopt.api.config;

import java.time.Duration;

import io.github.akulebyakin.qopt.api.analysis.service.AnalysisSummary;
import io.github.akulebyakin.qopt.api.verification.service.RecordedRequests;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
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
 * Redis caches of the API (ADR 0022), keys prefixed {@value #KEY_PREFIX}, values as JSON of one record type each, no
 * null values, lifetimes from {@link CacheProperties}:
 * <ul>
 *   <li>{@value #RECORDED_REQUESTS}: recorded-request counts of a suggestion (Verify form), evicted by
 *       {@code VerificationCompleted};</li>
 *   <li>{@value #LATEST_ANALYSIS}: latest analysis of a project, evicted by {@code AnalysisCompleted}.</li>
 * </ul>
 * A Redis failure never fails a request: the error is logged and the value is read from the database.
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig implements CachingConfigurer {

    /** Prefix of every cache key written by this service. */
    public static final String KEY_PREFIX = "qopt:api:";
    public static final String RECORDED_REQUESTS = "recordedRequests";
    public static final String LATEST_ANALYSIS = "latestAnalysis";

    private static final Logger log = LoggerFactory.getLogger(CacheConfig.class);

    @Bean
    RedisCacheManagerBuilderCustomizer apiCaches(CacheProperties properties, JsonMapper json) {
        return builder -> builder
                .withCacheConfiguration(RECORDED_REQUESTS,
                        cache(properties.verificationOptionsTtl(), json, RecordedRequests.class))
                .withCacheConfiguration(LATEST_ANALYSIS,
                        cache(properties.latestAnalysisTtl(), json, AnalysisSummary.class));
    }

    static RedisCacheConfiguration cache(Duration ttl, JsonMapper json, Class<?> type) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(KEY_PREFIX)
                .entryTtl(ttl)
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(new JacksonJsonRedisSerializer<>(json, type)));
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    /** Logs the operation and the exception type only; the request continues without the cache. */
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

        @Override
        public void handleCacheClearError(RuntimeException exception, Cache cache) {
            warn("clear", cache, exception);
        }

        private static void warn(String operation, Cache cache, RuntimeException exception) {
            log.warn("Cache {} failed: cache={} ({}); falling back to the database", operation, cache.getName(),
                    exception.getClass().getSimpleName());
        }
    }
}
