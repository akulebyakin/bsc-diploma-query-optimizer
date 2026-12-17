package io.github.akulebyakin.qopt.worker.analysis.checks;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the check catalog ({@code qopt.analysis.checks.*}, ADR 0050). The thresholds are proposals, not
 * measured values; Exp.1 reports them with every result.
 *
 * @param enabled          false runs only the N+1 and full-scan detectors, as before ADR 0050
 * @param chattyThreshold  C04: median statements per request of an endpoint that make a finding
 * @param largeResultRows  C08: planner-estimated result rows of an unpaged SELECT that make a finding
 */
@ConfigurationProperties("qopt.analysis.checks")
public record CheckProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("20") int chattyThreshold,
        @DefaultValue("1000") long largeResultRows) {

    public CheckProperties {
        if (chattyThreshold < 2) {
            throw new IllegalArgumentException("qopt.analysis.checks.chatty-threshold must be at least 2");
        }
        if (largeResultRows < 1) {
            throw new IllegalArgumentException("qopt.analysis.checks.large-result-rows must be at least 1");
        }
    }

    /** The defaults, for code that is built without Spring (tests). */
    public static CheckProperties defaults() {
        return new CheckProperties(true, 20, 1000);
    }
}
