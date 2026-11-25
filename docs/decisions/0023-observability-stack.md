# ADR 0023: Observability - JSON logs, trace IDs, Prometheus, Grafana, Loki, Alertmanager to Telegram

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role

## Context
The criterion asks for structured logging (minimum) and, for the maximum, Prometheus with Grafana dashboards,
centralized logs (Loki or ELK), correlation IDs across services and alerting to Telegram or e-mail. The VM has 8 GB of
memory shared with the application (ADR 0025). The platform today writes plain text logs and has no metrics.

## Options
| Criterion | A. Loki + Alloy | B. ELK (Elasticsearch, Logstash, Kibana) |
|---|---|---|
| Memory (estimate) | Hundreds of MB | Several GB |
| Fits with Prometheus and Grafana | Same UI (Grafana) | Second UI |
| Full-text search | Label filter + line search | Full index |

Tracing: Micrometer Tracing with the OpenTelemetry bridge (trace IDs in logs and headers) versus adding a tracing back
end (Tempo). Tempo is not required by the criterion and costs memory.

## Decision
- **Logs:** Spring Boot structured logging, ECS JSON format on the console, in every service; `traceId` and `spanId`
  from the MDC in every line; service name and environment as fields. Rules: no personal data, keys, tokens or bind
  values in logs; the NFR4 scan test runs on the logs of all services.
- **Correlation:** Micrometer Tracing with the OpenTelemetry bridge; W3C `traceparent` propagated through HTTP clients
  and Kafka headers (observation enabled on `KafkaTemplate` and listeners); sampling 100%; no exporter. The API returns
  the trace ID in a response header and as `reference` in Problem Details, so a user's error report leads to the logs.
- **Log collection:** Grafana Alloy reads the Docker container logs and sends them to Loki with labels `service` and
  `level`; retention proposal 7 days.
- **Metrics:** Actuator and Micrometer Prometheus registry on the management port; custom meters
  `qopt_ingest_batches_total{result}`, `qopt_ingest_statements_total`, `qopt_analysis_duration_seconds`,
  `qopt_verification_duration_seconds`, `qopt_verification_total{status,verdict}`, `qopt_verification_queue_depth`,
  `qopt_events_publish_failures_total`; `postgres_exporter` for the database.
- **Dashboards:** Grafana provisioned from files in `deploy/grafana/` (data sources and dashboards as JSON): service
  overview (request rate, error rate, latency per endpoint), JVM, pipeline (ingest → analysis → verification), logs
  with a trace-ID search. Grafana sign-in through Keycloak (client `grafana`).
- **Alerts:** rules in `deploy/prometheus/alerts.yml`: service down, 5xx share, API p95 latency, verification
  backlog, failed verifications, event publish failures. Thresholds are proposals until measured. Alertmanager sends
  to Telegram (bot token and chat ID as secrets). `promtool test rules` and `amtool check-config` run in CI.

## Consequences
- One UI (Grafana) for metrics and logs; a log line's trace ID finds the same request in all three services.
- No trace waterfall view; Tempo can be added later without code changes (the bridge is already there).
- Memory of the whole stack must be watched; Loki retention is the first thing to reduce.
