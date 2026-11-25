package io.github.akulebyakin.qopt.ingest.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;

import io.github.akulebyakin.qopt.commons.events.Topics;
import io.github.akulebyakin.qopt.ingest.testsupport.AbstractIngestIT;

import org.junit.jupiter.api.Test;

/**
 * The ingest service's side of the observability stack (ADR 0023, step B14): the management port serves every meter
 * that {@code deploy/prometheus/alerts.yml} and the Grafana dashboards query for this service, with the names and
 * tags of docs/backend/observability.md section 2. ECS lines with trace IDs are checked in {@code IngestIT}. Needs
 * Docker.
 */
class IngestObservabilityIT extends AbstractIngestIT {

    /** Custom meters of the ingest service as Prometheus names (section 2.1); every series exists from start-up. */
    static final List<String> CUSTOM_METERS = List.of(
            "qopt_ingest_batches_total{result=\"accepted\"}",
            "qopt_ingest_batches_total{result=\"rejected\"}",
            "qopt_ingest_batches_total{result=\"unauthorized\"}",
            "qopt_ingest_batches_total{result=\"failed\"}",
            "qopt_ingest_statements_total ",
            "qopt_events_publish_failures_total{topic=\"" + Topics.INGEST_BATCH_RECEIVED + "\"}");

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

    @Test
    void everyMeterOfTheDashboardsAndAlertsIsScraped() {
        // one request, so that the request timer has a series
        ingest(newKey(), "{}");

        HttpResponse<String> scrape = management("/actuator/prometheus");
        assertThat(scrape.statusCode()).isEqualTo(200);
        assertThat(scrape.body()).contains(CUSTOM_METERS).contains(STANDARD_METERS)
                // the scrape target adds the label service; a meter tag of the same name would be renamed
                .doesNotContain("service=\"");
    }
}
