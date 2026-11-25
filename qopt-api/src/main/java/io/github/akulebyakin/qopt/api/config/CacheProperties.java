package io.github.akulebyakin.qopt.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Lifetimes of the Redis caches of the API ({@code qopt.cache.*}, ADR 0022). Entries are evicted by the worker's
 * completion events; the lifetime is the fallback when such an event is lost.
 *
 * @param verificationOptionsTtl recorded-request counts of the Verify form
 * @param latestAnalysisTtl      latest analysis of a project
 * @param rolesTtl               reference table {@code role}, which only a migration changes (no event evicts it)
 */
@ConfigurationProperties("qopt.cache")
public record CacheProperties(@DefaultValue("5m") Duration verificationOptionsTtl,
        @DefaultValue("5m") Duration latestAnalysisTtl, @DefaultValue("1h") Duration rolesTtl) {

    public CacheProperties {
        if (verificationOptionsTtl == null || verificationOptionsTtl.isNegative() || verificationOptionsTtl.isZero()
                || latestAnalysisTtl == null || latestAnalysisTtl.isNegative() || latestAnalysisTtl.isZero()
                || rolesTtl == null || rolesTtl.isNegative() || rolesTtl.isZero()) {
            throw new IllegalArgumentException("qopt.cache lifetimes must be positive");
        }
    }
}
