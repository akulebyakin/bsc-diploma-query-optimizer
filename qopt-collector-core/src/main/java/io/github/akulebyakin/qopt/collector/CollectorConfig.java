package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.TrafficSource;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Collector settings; the starters bind them from {@code qopt.*} properties.
 *
 * @param collectorUrl   base URL of the platform, e.g. {@code http://localhost:8080}; the ingest path is appended
 * @param token          project token sent as {@code Authorization: Bearer <token>}
 * @param appName        application name reported in every batch
 * @param appPackages    packages whose frames count as application code (US1.2)
 * @param queueCapacity  maximum number of events waiting to be sent; further events are dropped and counted
 * @param batchSize      maximum number of events per batch
 * @param flushInterval  maximum time an event waits before its batch is sent
 * @param connectTimeout HTTP connect timeout
 * @param requestTimeout HTTP request timeout
 * @param heartbeatInterval longest time without a request to the platform: when no batch was sent for this long,
 *                          an empty batch tells the platform that the application is running (ADR 0060)
 * @param source         what the application runs for (ADR 0076); null to find out from the call stack: a collector
 *                       started by a test framework reports {@link TrafficSource#TESTS}
 * @param backgroundSampleRate share of the runs of background work that are collected, from 0 to 1 (ADR 0086)
 * @param countRows      counts the rows that the application reads from each result (ADR 0086)
 * @param appVersion     version of the application, by which two versions are compared (ADR 0090); null if unknown
 * @param requestSampleRate share of the HTTP requests that are collected, from 0 to 1 (US1.3, ADR 0094)
 * @param runOutcomes    reports how requests, jobs, activities and asynchronous methods ended, and the wait and attempt
 *                       of Temporal activities (ADR 0113)
 * @param listenerOutcomes with {@code runOutcomes}, also reports how the calls of message listeners ended and the
 *                       unread messages of Kafka topics; off by default, because it cost more than allowed (ADR 0113)
 */
public record CollectorConfig(
        URI collectorUrl,
        String token,
        String appName,
        List<String> appPackages,
        int queueCapacity,
        int batchSize,
        Duration flushInterval,
        Duration connectTimeout,
        Duration requestTimeout,
        Duration heartbeatInterval,
        TrafficSource source,
        double backgroundSampleRate,
        boolean countRows,
        String appVersion,
        double requestSampleRate,
        boolean runOutcomes,
        boolean listenerOutcomes) {

    private static final List<String> TEST_FRAMEWORKS =
            List.of("org.junit.", "org.testng.", "org.springframework.test.context.");

    /** Longest version the platform stores; a longer one is cut, so that it cannot get a batch rejected. */
    static final int MAX_APP_VERSION = 100;

    public static final int DEFAULT_QUEUE_CAPACITY = 10_000;
    public static final int DEFAULT_BATCH_SIZE = 500;
    public static final Duration DEFAULT_FLUSH_INTERVAL = Duration.ofSeconds(5);
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(5);
    public static final Duration DEFAULT_HEARTBEAT_INTERVAL = Duration.ofSeconds(60);

    public CollectorConfig {
        Objects.requireNonNull(collectorUrl, "collectorUrl");
        if (!"http".equalsIgnoreCase(collectorUrl.getScheme()) && !"https".equalsIgnoreCase(collectorUrl.getScheme())) {
            throw new IllegalArgumentException("collectorUrl must be an http or https URL");
        }
        if (collectorUrl.getRawUserInfo() != null) {
            // credentials belong in the token; a URL with user information would also end up in logs
            throw new IllegalArgumentException("collectorUrl must not contain user information");
        }
        if (collectorUrl.getHost() == null) {
            throw new IllegalArgumentException("collectorUrl must have a host");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token must be set");
        }
        appName = nameOrDefault(appName);
        appPackages = appPackages == null ? List.of() : List.copyOf(appPackages);
        if (queueCapacity < 1 || batchSize < 1) {
            throw new IllegalArgumentException("queueCapacity and batchSize must be positive");
        }
        requirePositive(flushInterval, "flushInterval");
        requirePositive(connectTimeout, "connectTimeout");
        requirePositive(requestTimeout, "requestTimeout");
        requirePositive(heartbeatInterval, "heartbeatInterval");
        if (!(backgroundSampleRate >= 0 && backgroundSampleRate <= 1)) {
            throw new IllegalArgumentException("backgroundSampleRate must be between 0 and 1");
        }
        if (!(requestSampleRate >= 0 && requestSampleRate <= 1)) {
            throw new IllegalArgumentException("requestSampleRate must be between 0 and 1");
        }
        source = source == null ? detectSource(Thread.currentThread().getStackTrace()) : source;
        appVersion = appVersion == null || appVersion.isBlank() ? null : appVersion.strip();
        if (appVersion != null && appVersion.length() > MAX_APP_VERSION) {
            appVersion = appVersion.substring(0, MAX_APP_VERSION);
        }
    }

    /** The name under which an application appears: statements and mapping report have to agree on it (ADR 0098). */
    static String nameOrDefault(String appName) {
        return appName == null || appName.isBlank() ? "application" : appName;
    }

    /** Settings with default queue, batch and timeout values. */
    public static CollectorConfig of(URI collectorUrl, String token, String appName, List<String> appPackages) {
        return new CollectorConfig(collectorUrl, token, appName, appPackages, DEFAULT_QUEUE_CAPACITY,
                DEFAULT_BATCH_SIZE, DEFAULT_FLUSH_INTERVAL, DEFAULT_CONNECT_TIMEOUT, DEFAULT_REQUEST_TIMEOUT,
                DEFAULT_HEARTBEAT_INTERVAL, null, 1, true, null, 1, true, false);
    }

    /** Settings of an application whose version is unknown. */
    public CollectorConfig(URI collectorUrl, String token, String appName, List<String> appPackages, int queueCapacity,
            int batchSize, Duration flushInterval, Duration connectTimeout, Duration requestTimeout,
            Duration heartbeatInterval, TrafficSource source, double backgroundSampleRate, boolean countRows) {
        this(collectorUrl, token, appName, appPackages, queueCapacity, batchSize, flushInterval, connectTimeout,
                requestTimeout, heartbeatInterval, source, backgroundSampleRate, countRows, null, 1, true, false);
    }

    /** The same settings with the version of the application. */
    public CollectorConfig withAppVersion(String version) {
        return new CollectorConfig(collectorUrl, token, appName, appPackages, queueCapacity, batchSize, flushInterval,
                connectTimeout, requestTimeout, heartbeatInterval, source, backgroundSampleRate, countRows, version,
                requestSampleRate, runOutcomes, listenerOutcomes);
    }

    /** The same settings with a share of the HTTP requests to collect, from 0 to 1. */
    public CollectorConfig withRequestSampleRate(double rate) {
        return new CollectorConfig(collectorUrl, token, appName, appPackages, queueCapacity, batchSize, flushInterval,
                connectTimeout, requestTimeout, heartbeatInterval, source, backgroundSampleRate, countRows, appVersion,
                rate, runOutcomes, listenerOutcomes);
    }

    /** The same settings with these outcomes switched on or off (ADR 0113). */
    public CollectorConfig withOutcomes(boolean runs, boolean listeners) {
        return new CollectorConfig(collectorUrl, token, appName, appPackages, queueCapacity, batchSize, flushInterval,
                connectTimeout, requestTimeout, heartbeatInterval, source, backgroundSampleRate, countRows, appVersion,
                requestSampleRate, runs, listeners);
    }

    /** {@link TrafficSource#TESTS} if a test framework is on the call stack. */
    static TrafficSource detectSource(StackTraceElement[] stack) {
        for (StackTraceElement frame : stack) {
            for (String framework : TEST_FRAMEWORKS) {
                if (frame.getClassName().startsWith(framework)) {
                    return TrafficSource.TESTS;
                }
            }
        }
        return TrafficSource.APPLICATION;
    }

    /** True if the token would travel unencrypted to another machine (http to a non-loopback host, NFR5). */
    public boolean sendsTokenInClear() {
        if (!"http".equalsIgnoreCase(collectorUrl.getScheme())) {
            return false;
        }
        String host = collectorUrl.getHost().toLowerCase(Locale.ROOT);
        return !(host.equals("localhost") || host.endsWith(".localhost") || host.startsWith("127.")
                || host.equals("[::1]") || host.equals("::1"));
    }

    /** The token is a secret and is left out. */
    @Override
    public String toString() {
        return "CollectorConfig[collectorUrl=" + collectorUrl + ", appName=" + appName + ", appPackages="
                + appPackages + ", queueCapacity=" + queueCapacity + ", batchSize=" + batchSize + ", flushInterval="
                + flushInterval + ", connectTimeout=" + connectTimeout + ", requestTimeout=" + requestTimeout
                + ", heartbeatInterval=" + heartbeatInterval + ", source=" + source + ", backgroundSampleRate="
                + backgroundSampleRate + ", requestSampleRate=" + requestSampleRate + ", countRows=" + countRows
                + ", runOutcomes=" + runOutcomes + ", listenerOutcomes=" + listenerOutcomes
                + ", appVersion=" + appVersion + "]";
    }

    private static void requirePositive(Duration d, String name) {
        if (d == null || d.isZero() || d.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
