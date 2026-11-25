package io.github.akulebyakin.qopt.worker.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.worker.WorkerApplication;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisTrigger;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.KafkaProbe;
import tools.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.annotation.DirtiesContext;

/**
 * The worker's side of the observability stack (ADR 0023, step B14): the management port serves every meter that
 * {@code deploy/prometheus/alerts.yml} and the Grafana dashboards query, before any job ran; the production
 * configuration writes ECS JSON on the console; a log line written while handling an event carries the trace ID of
 * the {@code traceparent} header the producer sent. Needs Docker.
 */
@SpringBootTest(classes = WorkerApplication.class, webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"qopt.worker.kafka.listeners-enabled=true",
                // own consumer group: a cached worker context of another test must not take the record
                "spring.kafka.consumer.group-id=qopt-worker-observability-it"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class WorkerObservabilityIT extends AbstractWorkerIT {

    /** Custom meters of the worker as Prometheus names (docs/backend/observability.md section 2.1). */
    static final List<String> CUSTOM_METERS = List.of(
            "qopt_analysis_duration_seconds_bucket{",
            "qopt_analysis_duration_seconds_count{trigger=\"AUTOMATIC\"}",
            "qopt_analysis_duration_seconds_count{trigger=\"REQUESTED\"}",
            "qopt_analysis_duration_seconds_sum{",
            "qopt_verification_duration_seconds_bucket{",
            "qopt_verification_duration_seconds_count{status=\"DONE\"}",
            "qopt_verification_duration_seconds_sum{",
            "qopt_verification_total{status=\"DONE\",verdict=\"IMPROVES\"}",
            "qopt_verification_total{status=\"DONE\",verdict=\"DEGRADES\"}",
            "qopt_verification_total{status=\"FAILED\",verdict=\"NONE\"}",
            "qopt_verification_total{status=\"REFUSED\",verdict=\"NONE\"}",
            "qopt_verification_queue_depth ",
            "qopt_events_publish_failures_total{topic=\"" + Topics.ANALYSIS_COMPLETED + "\"}",
            "qopt_events_publish_failures_total{topic=\"" + Topics.VERIFICATION_COMPLETED + "\"}");

    /** Standard meters of the JVM dashboard and the service overview (section 2.2). */
    static final List<String> STANDARD_METERS = List.of(
            "jvm_memory_used_bytes{", "jvm_memory_committed_bytes{", "jvm_memory_max_bytes{",
            "jvm_gc_live_data_size_bytes", "jvm_threads_live_threads", "jvm_threads_daemon_threads",
            "jvm_threads_peak_threads", "jvm_threads_states_threads{", "jvm_classes_loaded_classes",
            "jvm_buffer_memory_used_bytes{", "process_cpu_usage", "system_cpu_usage", "process_uptime_seconds",
            "logback_events_total{", "hikaricp_connections_active{", "hikaricp_connections_idle{",
            "hikaricp_connections_pending{");

    private static final long UNKNOWN_PROJECT = 987_654_321L;

    @LocalManagementPort
    int managementPort;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> management(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void everyMeterOfTheDashboardsAndAlertsIsScrapedBeforeTheFirstJob() throws Exception {
        assertThat(management("/actuator/health").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            HttpResponse<String> scrape = management("/actuator/prometheus");
            assertThat(scrape.statusCode()).isEqualTo(200);
            assertThat(scrape.body()).contains(CUSTOM_METERS).contains(STANDARD_METERS)
                    // the scrape target adds the label service; a meter tag of the same name would be renamed
                    .doesNotContain("service=\"");
        });
    }

    @Test
    void productionConfigurationWritesEcsLinesOnTheConsole() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load("qopt-worker",
                new ClassPathResource(WorkerApplication.CONFIG_NAME + ".yml"));
        assertThat(sources).anySatisfy(source ->
                assertThat(source.getProperty("logging.structured.format.console")).isEqualTo("ecs"));
    }

    /**
     * The trace ID of the producer's {@code traceparent} header reaches the log lines of the listener. Logback is
     * configured once per JVM, and cached contexts of other tests write plain lines, so the line is captured with an
     * appender of its own that uses Spring Boot's ECS encoder, as the console appender does in production.
     */
    @Test
    void logLinesOfAnEventCarryTheTraceIdOfItsProducer() {
        LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        StructuredLogEncoder encoder = new StructuredLogEncoder();
        encoder.setFormat("ecs");
        encoder.setContext(logback);
        encoder.start();
        OutputStreamAppender<ILoggingEvent> appender = new OutputStreamAppender<>();
        appender.setContext(logback);
        appender.setEncoder(encoder);
        appender.setOutputStream(captured);
        appender.start();
        Logger logger = logback.getLogger(AnalysisTrigger.class);
        logger.addAppender(appender);
        try {
            String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
            new KafkaProbe(KAFKA.getBootstrapServers()).send(Topics.ANALYSIS_REQUESTED,
                    String.valueOf(UNKNOWN_PROJECT),
                    json.writeValueAsString(AnalysisRequested.of(Instant.now(), UNKNOWN_PROJECT)),
                    Map.of("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01"));

            String marker = "Analysis of project " + UNKNOWN_PROJECT + " skipped";
            await().atMost(Duration.ofSeconds(30)).until(() -> !ecsLines(captured, marker).isEmpty());

            JsonNode line = ecsLines(captured, marker).getFirst();
            assertThat(line.has("@timestamp")).isTrue();
            assertThat(line.path("ecs").path("version").asString()).isNotBlank();
            assertThat(line.path("service").path("name").asString()).isEqualTo("qopt-worker");
            assertThat(line.path("traceId").asString()).isEqualTo(traceId);
            assertThat(line.path("spanId").asString()).matches("[0-9a-f]{16}");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    private List<JsonNode> ecsLines(ByteArrayOutputStream captured, String messagePrefix) {
        return captured.toString(StandardCharsets.UTF_8).lines().filter(line -> line.startsWith("{"))
                .map(json::readTree).filter(node -> node.path("message").asString().startsWith(messagePrefix))
                .toList();
    }
}
