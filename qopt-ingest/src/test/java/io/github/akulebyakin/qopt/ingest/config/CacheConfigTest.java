package io.github.akulebyakin.qopt.ingest.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.data.redis.RedisConnectionFailureException;

@ExtendWith(OutputCaptureExtension.class)
class CacheConfigTest {

    private final CacheErrorHandler handler = new CacheConfig().errorHandler();
    private final Cache cache = new ConcurrentMapCache("projectByKeyDigest");
    private final RuntimeException down = new RedisConnectionFailureException("redis down");

    @Test
    void readAndWriteErrorsFallBackToTheDatabaseAndLogNoKey(CapturedOutput output) {
        assertThatCode(() -> {
            handler.handleCacheGetError(down, cache, "secret-digest");
            handler.handleCachePutError(down, cache, "secret-digest", 7L);
            handler.handleCacheEvictError(down, cache, "secret-digest");
        }).doesNotThrowAnyException();
        assertThat(output.getAll()).contains("Cache get failed: cache=projectByKeyDigest (RedisConnectionFailureException)")
                .contains("Cache put failed").contains("Cache evict failed")
                .doesNotContain("secret-digest");
    }

    @Test
    void clearErrorIsRethrownSoTheRotationEventIsRetried() {
        assertThatThrownBy(() -> handler.handleCacheClearError(down, cache)).isSameAs(down);
    }
}
