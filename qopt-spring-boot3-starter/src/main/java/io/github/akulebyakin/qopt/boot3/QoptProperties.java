package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.CollectorConfig;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code qopt.*} properties of the collector (ADR 0004). Bound by {@link QoptAutoConfiguration} inside fail-open code,
 * so that a malformed value disables collection instead of stopping the application (NFR6).
 */
@ConfigurationProperties(prefix = "qopt")
public class QoptProperties {

    /** Turns collection on; off by default. */
    private boolean enabled = false;

    /** Sends the JPA mapping report once after start (ADR 0064). */
    private boolean mappingReport = true;

    /** Project token issued by the platform. */
    private String token;

    /** Base URL of the platform, e.g. {@code http://localhost:8080}. */
    private String collectorUrl;

    /** Packages of application code for code location; defaults to the auto-configuration packages. */
    private List<String> appPackages = new ArrayList<>();

    /** Application name in batches; defaults to {@code spring.application.name}. */
    private String appName;

    /** Events waiting to be sent; further events are dropped and counted. */
    private int queueCapacity = CollectorConfig.DEFAULT_QUEUE_CAPACITY;

    /** Maximum number of events per batch. */
    private int batchSize = CollectorConfig.DEFAULT_BATCH_SIZE;

    /** Maximum time an event waits before its batch is sent. */
    private Duration flushInterval = CollectorConfig.DEFAULT_FLUSH_INTERVAL;

    /** HTTP connect timeout. */
    private Duration connectTimeout = CollectorConfig.DEFAULT_CONNECT_TIMEOUT;

    /** HTTP request timeout. */
    private Duration requestTimeout = CollectorConfig.DEFAULT_REQUEST_TIMEOUT;

    /** Longest time without a request to the platform; then an empty batch shows that the application runs. */
    private Duration heartbeatInterval = CollectorConfig.DEFAULT_HEARTBEAT_INTERVAL;

    /** What the application runs for: application or tests; by default found out at start (ADR 0076). */
    private TrafficSource source;

    /** Share of the HTTP requests that are collected, from 0 to 1 (ADR 0094). */
    private double sampleRate = 1;

    /** Names the runs of scheduled jobs, message listeners and asynchronous methods (ADR 0086). */
    private boolean backgroundRuns = true;

    /** Share of the runs of background work that are collected, from 0 to 1. */
    private double backgroundSampleRate = 1;

    /** Counts the rows that the application reads from each result. */
    private boolean countRows = true;

    /**
     * Reports failed requests, jobs, activities and asynchronous methods, and the wait and attempts of Temporal
     * activities (ADR 0113). Needs a platform that knows these fields.
     */
    private boolean runOutcomes = true;

    /** Also reports failed calls of message listeners and unread messages of Kafka topics; costs more (ADR 0113). */
    private boolean listenerOutcomes;

    /**
     * Version of the application, by which two versions are compared, e.g. the commit; defaults to
     * {@code spring.application.version} (ADR 0090).
     */
    private String appVersion;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isMappingReport() {
        return mappingReport;
    }

    public void setMappingReport(boolean mappingReport) {
        this.mappingReport = mappingReport;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getCollectorUrl() {
        return collectorUrl;
    }

    public void setCollectorUrl(String collectorUrl) {
        this.collectorUrl = collectorUrl;
    }

    public List<String> getAppPackages() {
        return appPackages;
    }

    public void setAppPackages(List<String> appPackages) {
        this.appPackages = appPackages;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public void setAppVersion(String appVersion) {
        this.appVersion = appVersion;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public Duration getFlushInterval() {
        return flushInterval;
    }

    public void setFlushInterval(Duration flushInterval) {
        this.flushInterval = flushInterval;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getRequestTimeout() {
        return requestTimeout;
    }

    public void setRequestTimeout(Duration requestTimeout) {
        this.requestTimeout = requestTimeout;
    }

    public Duration getHeartbeatInterval() {
        return heartbeatInterval;
    }

    public void setHeartbeatInterval(Duration heartbeatInterval) {
        this.heartbeatInterval = heartbeatInterval;
    }

    public TrafficSource getSource() {
        return source;
    }

    public void setSource(TrafficSource source) {
        this.source = source;
    }

    public double getSampleRate() {
        return sampleRate;
    }

    public void setSampleRate(double sampleRate) {
        this.sampleRate = sampleRate;
    }

    public boolean isBackgroundRuns() {
        return backgroundRuns;
    }

    public void setBackgroundRuns(boolean backgroundRuns) {
        this.backgroundRuns = backgroundRuns;
    }

    public double getBackgroundSampleRate() {
        return backgroundSampleRate;
    }

    public void setBackgroundSampleRate(double backgroundSampleRate) {
        this.backgroundSampleRate = backgroundSampleRate;
    }

    public boolean isCountRows() {
        return countRows;
    }

    public void setCountRows(boolean countRows) {
        this.countRows = countRows;
    }

    public boolean isRunOutcomes() {
        return runOutcomes;
    }

    public void setRunOutcomes(boolean runOutcomes) {
        this.runOutcomes = runOutcomes;
    }

    public boolean isListenerOutcomes() {
        return listenerOutcomes;
    }

    public void setListenerOutcomes(boolean listenerOutcomes) {
        this.listenerOutcomes = listenerOutcomes;
    }
}
