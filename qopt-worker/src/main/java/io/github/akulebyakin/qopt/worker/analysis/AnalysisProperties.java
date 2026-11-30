package io.github.akulebyakin.qopt.worker.analysis;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Analysis settings ({@code qopt.analysis.*}).
 *
 * @param jdbcUrl              JDBC URL of the analysis database: a copy restored from a project snapshot, never the
 *                             target database (ADR 0005); blank = US2.2 and US3.1 are skipped
 * @param nPlusOneThreshold    US2.1: repeats per request that make an N+1 problem
 * @param fullScanRowThreshold US2.2: a sequential scan is flagged when the table's estimated rows exceed this
 * @param statementTimeout     timeout of each catalog query and {@code EXPLAIN} on the analysis database
 * @param maxPlanningTime      US2.2 stops planning after this time; the run is then {@code PARTIAL}
 * @param maxFingerprints      US2.2 plans at most this many SELECT fingerprints (largest total time first)
 * @param window               only statements started at most this long before the newest recorded statement of the
 *                             project are analysed, so a problem fixed in the application can become NOT_DETECTED;
 *                             0 analyses all statements (ADR 0036; 24 h is a proposal, not a measured value)
 */
@ConfigurationProperties("qopt.analysis")
public record AnalysisProperties(
        String jdbcUrl,
        String username,
        String password,
        @DefaultValue("10") int nPlusOneThreshold,
        @DefaultValue("10000") long fullScanRowThreshold,
        @DefaultValue("10s") Duration statementTimeout,
        @DefaultValue("60s") Duration maxPlanningTime,
        @DefaultValue("1000") int maxFingerprints,
        @DefaultValue("24h") Duration window) {

    public AnalysisProperties {
        // same bounds as the CHECK constraints of analysis_run (V8): a wrong value stops start-up instead of
        // failing when a run is stored; one repeat is not an N+1 pattern
        if (nPlusOneThreshold < 2) {
            throw new IllegalArgumentException("qopt.analysis.n-plus-one-threshold must be at least 2");
        }
        if (fullScanRowThreshold < 1) {
            throw new IllegalArgumentException("qopt.analysis.full-scan-row-threshold must be at least 1");
        }
        if (window == null || window.isNegative()) {
            throw new IllegalArgumentException("qopt.analysis.window must not be negative");
        }
        if (maxFingerprints < 1) {
            throw new IllegalArgumentException("qopt.analysis.max-fingerprints must be at least 1");
        }
    }

    boolean databaseConfigured() {
        return jdbcUrl != null && !jdbcUrl.isBlank();
    }
}
