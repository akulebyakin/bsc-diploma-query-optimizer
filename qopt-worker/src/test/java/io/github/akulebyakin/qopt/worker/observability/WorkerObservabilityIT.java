package io.github.akulebyakin.qopt.worker.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.events.AnalysisRequested;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.worker.WorkerApplication;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.KafkaProbe;
import tools.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.test.annotation.DirtiesContext;

/**
 * The worker's side of the observability stack (ADR 0023, step B14): the management port serves every meter that
 * {@code deploy/prometheus/alerts.yml} and the Grafana dashboards query, before any job ran; the console writes ECS
 * JSON; a log line written while handling an event carries the trace ID of the {@code traceparent} header the producer
 * sent. Needs Docker.
 */
@SpringBootTest(classes = WorkerApplication.class, webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"logging.structured.format.console=ecs", "qopt.worker.kafka.listeners-enabled=true"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ExtendWith(OutputCaptureExtension.class)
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
    void logLinesOfAnEventCarryTheTraceIdOfItsProducer(CapturedOutput output) {
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
        new KafkaProbe(KAFKA.getBootstrapServers()).send(Topics.ANALYSIS_REQUESTED, String.valueOf(UNKNOWN_PROJECT),
                json.writeValueAsString(AnalysisRequested.of(Instant.now(), UNKNOWN_PROJECT)),
                Map.of("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01"));

        String marker = "Analysis of project " + UNKNOWN_PROJECT + " skipped";
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(output.getOut()).contains(marker));

        List<JsonNode> lines = output.getOut().lines().filter(line -> line.startsWith("{"))
                .map(json::readTree).filter(node -> node.path("message").asString().startsWith(marker)).toList();
        assertThat(lines).hasSize(1);
        JsonNode line = lines.getFirst();
        assertThat(line.has("@timestamp")).isTrue();
        assertThat(line.path("log").path("level").asString().isEmpty()
                ? line.path("log.level").asString() : line.path("log").path("level").asString()).isEqualTo("INFO");
        assertThat(line.path("service").path("name").asString()).isEqualTo("qopt-worker");
        assertThat(line.path("traceId").asString()).isEqualTo(traceId);
        assertThat(line.path("spanId").asString()).matches("[0-9a-f]{16}");
    }
}
