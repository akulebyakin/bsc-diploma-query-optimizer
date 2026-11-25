package io.github.akulebyakin.qopt.api.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The API's side of the observability stack (ADR 0023, step B14): the management port serves every meter that
 * {@code deploy/prometheus/alerts.yml} and the Grafana dashboards query for this service (docs/backend/observability.md
 * section 2.2), including the buckets of the request timer that {@code QoptApiLatencyHigh} needs. The API publishes no
 * Kafka event yet, so it has no custom meter of section 2.1. ECS lines with trace IDs are checked in {@code LoggingIT}.
 * Needs Docker.
 */
class ApiObservabilityIT extends AbstractApiIT {

    /** Standard meters of the JVM dashboard and the service overview (section 2.2). */
    static final List<String> STANDARD_METERS = List.of(
            "http_server_requests_seconds_bucket{", "http_server_requests_seconds_count{",
            "http_server_requests_seconds_sum{", "http_server_requests_seconds_max{",
            "jvm_memory_used_bytes{", "jvm_memory_committed_bytes{", "jvm_memory_max_bytes{",
            "jvm_gc_live_data_size_bytes", "jvm_threads_live_threads", "jvm_threads_daemon_threads",
            "jvm_threads_peak_threads", "jvm_threads_states_threads{", "jvm_classes_loaded_classes",
            "jvm_buffer_memory_used_bytes{", "process_cpu_usage", "system_cpu_usage", "process_uptime_seconds",
            "logback_events_total{", "hikaricp_connections_active{", "hikaricp_connections_idle{",
            "hikaricp_connections_pending{");

    @LocalServerPort
    int serverPort;

    @LocalManagementPort
    int managementPort;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> send(int port, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void everyMeterOfTheDashboardsAndAlertsIsScraped() throws Exception {
        // one request on the application port, whatever its status, so that the request timer has a series
        send(serverPort, "/api/v1/roles");

        HttpResponse<String> scrape = send(managementPort, "/actuator/prometheus");
        assertThat(scrape.statusCode()).isEqualTo(200);
        assertThat(scrape.body()).contains(STANDARD_METERS)
                // the scrape target adds the label service; a meter tag of the same name would be renamed
                .doesNotContain("service=\"");
    }
}
