# Observability configuration (step B14)

Level: System. Decision: [ADR 0023](../decisions/0023-observability-stack.md); architecture sections 9, 10, 12.
Thresholds, retention and memory limits are proposals.

```mermaid
flowchart LR
    S["qopt-api / ingest / worker<br/>:8081 /actuator/prometheus"] --> P[Prometheus]
    PE[postgres-exporter] --> P
    P --> AM[Alertmanager] --> TG[Telegram]
    D["Docker logs (ECS JSON)"] --> AL[Alloy] --> L[Loki]
    P --> G["Grafana (Keycloak sign-in)"]
    L --> G
```

## 1. Files

| File | Purpose |
|---|---|
| `deploy/compose.observability.yml` | `prometheus`, `alertmanager`, `grafana`, `loki`, `alloy`, `postgres-exporter`: pinned images, memory limits, health checks, volumes, required secrets |
| `deploy/observability.env.example` | All variables; copy to `deploy/.env` (git-ignored) for a local run |
| `deploy/prometheus/prometheus.yml` | Scrape jobs `qopt-api`, `qopt-ingest`, `qopt-worker` (`:8081/actuator/prometheus`), `postgres`, `prometheus` |
| `deploy/prometheus/alerts.yml`, `alerts.test.yml` | Alert rules (section 4) and 16 `promtool test rules` tests |
| `deploy/alertmanager/` | `alertmanager.yml` (route, inhibit rules, Telegram receiver), `entrypoint.sh` (renders `${TELEGRAM_CHAT_ID}`), `telegram.tmpl` |
| `deploy/grafana/grafana.ini` | Keycloak OAuth, no sign-up, analytics or plugin downloads, JSON logs |
| `deploy/grafana/provisioning/` | Data sources Prometheus (UID `prometheus`), Loki (UID `loki`); dashboards into folder QOPT, read-only |
| `deploy/grafana/dashboards/` | `service-overview` (rate, 4xx/5xx, latency, up, DB connections), `jvm`, `pipeline` (ingest → analysis → verification), `logs` (variables `service`, `level`, `traceId`, `search`), `assistant` (query tuning assistant, ADR 0046) |
| `deploy/loki/config.yml` | Single-binary Loki, file system, TSDB v13, retention 168 h |
| `deploy/alloy/config.alloy` | Docker log discovery, labels `service` and `level` |
| `scripts/ci/check-observability.sh` | Static checks in the official images (section 8) |

The dashboard JSON is the source; Grafana does not save UI changes (`allowUiUpdates: false`).

## 2. Metric names

Micrometer's Prometheus registry turns dots into underscores and adds `_seconds` to timers and `_total` to counters.

### 2.1 Custom meters (ADR 0023)

| Prometheus name | Type | Tags | Producer | Used by |
|---|---|---|---|---|
| `qopt_ingest_batches_total` | counter | `result` (`accepted`, `rejected`, `unauthorized`, `failed`) | qopt-ingest | pipeline dashboard |
| `qopt_ingest_statements_total` | counter | - | qopt-ingest | pipeline dashboard |
| `qopt_analysis_duration_seconds` | timer | `trigger` (`REQUESTED`, `AUTOMATIC`) | qopt-worker | pipeline dashboard |
| `qopt_verification_duration_seconds` | timer | `status` | qopt-worker | pipeline dashboard |
| `qopt_verification_total` | counter | `status` (`DONE`, `FAILED`, `REFUSED`, `CANCELLED`), `verdict` (`IMPROVES`, `NEUTRAL`, `DEGRADES`, `INCONCLUSIVE`, `NONE`) | qopt-worker | pipeline, `QoptVerificationFailures` |
| `qopt_verification_queue_depth` | gauge | - | qopt-worker | pipeline, `QoptVerificationBacklog` |
| `qopt_events_publish_failures_total` | counter | `topic` | qopt-ingest (`qopt.ingest.batch-received`), qopt-worker (`qopt.analysis.completed`, `qopt.verification.completed`) | pipeline, `QoptEventPublishFailures` |
| `qopt_worker_listener_errors_total` | counter | `listener` (the three worker listeners) | qopt-worker | logs and Prometheus; `Error`s contained by a listener (ADR 0030) |
| `qopt_assistant_requests_total` | counter | `outcome` (`answered`, `rejected`, `unavailable`, `error`), `model` (configured id; `none` when no model was used) | qopt-api | assistant dashboard, `QoptAssistantUnavailable` |
| `qopt_assistant_latency_seconds` | timer, percentile histogram | `outcome` | qopt-api | assistant dashboard (p50/p95), `QoptAssistantSlow` |
| `qopt_assistant_tokens_total` | counter | `model`, `direction` (`input`, `output`) | qopt-api | assistant dashboard |
| `qopt_assistant_cost_usd_total` | counter | `model` | qopt-api | assistant dashboard, `QoptAssistantSpendHigh`; estimate from `QOPT_ASSISTANT_*_PRICE`, not the invoice |
| `qopt_assistant_tool_calls_total` | counter | `tool` (the five tools), `outcome` (`ok`, `error`) | qopt-api | assistant dashboard |
| `qopt_assistant_fallback_total` | counter | - | qopt-api | assistant dashboard |
| `qopt_assistant_rejected_total` | counter | `reason` (`empty`, `too_long`, `injection`, `rate_limit`, `budget`) | qopt-api | assistant dashboard |
| `qopt_assistant_model_calls_total` | counter | `model`, `outcome` (`ok` or the failure kind) | qopt-api | assistant dashboard; every provider call, retries included |
| `qopt_assistant_feedback_total` | counter | `rating` (`UP`, `DOWN`) | qopt-api | assistant dashboard |
| `qopt_mcp_tool_calls_total` | counter | `tool` (the ten agent tools), `outcome` (`ok`, `refused`, `rate_limited`) | qopt-api | logs and Prometheus; AI agents over MCP (ADR 0063) |

| Note | |
|---|---|
| Micrometer name | Prometheus name with dots, without the suffix (`qopt.analysis.duration`) |
| Zero series | every series registered at start-up with 0; `CANCELLED` (written by the API) has no series; `NONE` = no verdict |
| Dashboards | sum over timer tags, so new tags need no dashboard change |
| qopt-api | only the assistant meters (`AssistantMetrics`, ADR 0046); tags hold ids, never message text |

### 2.2 Standard meters used
| Meters | Used by |
|---|---|
| `http_server_requests_seconds_*` (`method`, `uri`, `status`, `outcome`; percentile histograms) | service overview, `QoptHighServerErrorRate`, `QoptApiLatencyHigh` |
| `jvm_*`, `process_*`, `system_cpu_usage`, `logback_events_total`, `hikaricp_connections_*` | JVM dashboard |
| `pg_up`, `pg_stat_database_numbackends` | `QoptDatabaseDown`, service overview |
| `up` | `QoptServiceDown`, "Service up" panel |

### 2.3 Labels
Each target has `job` and a static label `service` equal to the Loki label. Services set **no** meter tag `service`
(it would become `exported_service`; checked by the scrape tests). Alerts get `environment` from `QOPT_ENVIRONMENT`.

## 3. Prometheus
| Setting | Value |
|---|---|
| Scrape and evaluation | every 15 s, port 8081 (not routed by the reverse proxy) |
| Retention | 15 days (`PROMETHEUS_RETENTION`) |
| Flag | `--enable-feature=expand-external-labels` (for `${QOPT_ENVIRONMENT}`) |

## 4. Alerts

| Alert | Condition | Severity |
|---|---|---|
| `QoptServiceDown` | `up == 0` for a platform service for 1 min | critical |
| `QoptDatabaseDown` | `pg_up == 0` or exporter not scraped for 1 min (added to the ADR 0023 list) | critical |
| `QoptHighServerErrorRate` | 5xx share > 5 % over 5 min, for 5 min, at ≥ 0.1 req/s; Actuator excluded | warning |
| `QoptApiLatencyHigh` | p95 of `qopt-api` > 500 ms for 10 min; assistant endpoints excluded (they wait for a model) | warning |
| `QoptVerificationBacklog` | queue depth > 10 for 15 min | warning |
| `QoptVerificationFailures` | ≥ 3 `FAILED` verifications in 30 min (`DEGRADES` is not a failure) | warning |
| `QoptEventPublishFailures` | any increase of publish failures in 5 min | warning |
| `QoptAssistantUnavailable` | ≥ 3 assistant messages without an answer (503) in 15 min | warning |
| `QoptAssistantSlow` | p95 of answered assistant messages > 10 s for 15 min | warning |
| `QoptAssistantSpendHigh` | estimated assistant cost > 1 USD in 24 h | warning |

`alerts.test.yml` checks with synthetic series that each rule fires on time and stays silent for near misses. It
tests the logic, not the thresholds.

## 5. Alertmanager and Telegram
| Setting | Value |
|---|---|
| Receiver | `telegram`; group by `alertname`, `service`; wait 30 s, interval 5 min, repeat 4 h; resolved sent |
| Inhibit | `QoptDatabaseDown` mutes 5xx and latency; `QoptServiceDown` mutes the other alerts of that service |
| Bot token | secret `/run/secrets/telegram_bot_token` (`TELEGRAM_BOT_TOKEN_FILE`, `chmod 0444`) |
| Chat ID | `entrypoint.sh` substitutes `TELEGRAM_CHAT_ID`; refuses to start if not an integer or the token is missing |
| Owner set-up | BotFather bot → add to chat → read chat ID (`getUpdates`) → set both variables |

## 6. Logs: Alloy and Loki
| Setting | Value |
|---|---|
| Source | Docker Compose containers via the read-only Docker socket |
| Labels | `service` (compose name), `level` (`log.level` of the ECS line, lower case; `unknown` for non-JSON) |
| Trace IDs | stay in the line, not a label; search with `\|= "<traceId>"` |
| Retention | 168 h by the compactor; reduced first if the VM runs short |

## 7. Grafana
Provisioned from files; plugin downloads, update checks and analytics off.

| Setting | Value |
|---|---|
| Sign-in | Keycloak realm `qopt`, client `grafana`, PKCE, scopes `openid profile email`; browser → `KEYCLOAK_PUBLIC_URL`, server → `KEYCLOAK_INTERNAL_URL` |
| Roles | claim `grafana_roles`: `grafana-admin` → Admin, `grafana-viewer` → Viewer, none → refused; independent of platform roles |
| Break-glass | local `admin`; `GRAFANA_DISABLE_LOGIN_FORM=true` hides the form |
| Variables | required `GRAFANA_ADMIN_PASSWORD`, `GRAFANA_OAUTH_CLIENT_SECRET`; others in `observability.env.example` |

## 8. Compose file and checks

| Service | Image | Memory limit |
|---|---|---|
| prometheus | `prom/prometheus:v3.5.0` | 256M |
| alertmanager | `prom/alertmanager:v0.28.1` | 64M |
| grafana | `grafana/grafana:12.1.0` | 192M |
| loki | `grafana/loki:3.5.3` | 256M |
| alloy | `grafana/alloy:v1.10.0` | 128M |
| postgres-exporter | `prometheuscommunity/postgres-exporter:v0.17.1` | 32M |

Limits total 928 MB. Ports bind to 127.0.0.1 (Grafana 3000, Prometheus 9090, Alertmanager 9093); on the VM the reverse
proxy routes `grafana.<domain>`. Required: `TELEGRAM_CHAT_ID`, `TELEGRAM_BOT_TOKEN_FILE`, `GRAFANA_ADMIN_PASSWORD`,
`GRAFANA_OAUTH_CLIENT_SECRET`, `POSTGRES_EXPORTER_PASSWORD`.

```bash
cp deploy/observability.env.example deploy/.env   # fill in the five required values
docker compose -f deploy/compose.observability.yml up -d   # Grafana: http://localhost:3000
```
Alone, the stack fires `QoptServiceDown`; with the platform it is included via `include:` (`docker-compose.observability.yml`,
`deploy/compose.prod.yml`).

`check-observability.sh`: `promtool check config/rules`, `test rules`; `amtool check-config`, `template render`;
`loki -verify-config`; `alloy fmt`; dashboard JSON, UIDs, data sources; `docker compose config` with placeholders.

## 9. What the services deliver, and what is still open

| # | Item | Status |
|---|---|---|
| 1 | **Meters** of section 2.1 with these names and tags | done (B4, B5, B14) |
| 2 | **Service settings**: management port 8081; exposure `health,info,prometheus`; percentile histograms for `http.server.requests` and the worker timers (otherwise the p95 alert and quantile panels stay empty); ECS console logs; `traceId`/`spanId` in the MDC | done, section 11 |
| 3 | **Monitoring role** `qopt_monitor` (member of `pg_monitor`, no platform data) | done: `docs/database/sql/01_roles.sql`, `deploy/db-init/initdb/01_roles.sh`, `docs/database/security.md` |
| 4 | **Keycloak realm**: client `grafana` with roles and mapper as in section 7 | done (B7) |
| 5 | **Compose wiring**: `docker-compose.observability.yml` locally, `include:` with Traefik route for Grafana in `deploy/compose.prod.yml`; `POSTGRES_EXPORTER_PASSWORD` passed to the `postgres` container | done (B13) |
| 6 | **CI**: job `observability` runs `check-observability.sh` | done |
| 7 | **Acceptance**: dashboards show data after a k6 run; one trace ID shows the request in api and worker logs; stopping a service sends "service down" to a test Telegram chat (screenshot in `deployment.md`) | open: needs the owner's Telegram bot |

## 10. Verification of the configuration part (2026-11-25)
| Check | Result |
|---|---|
| `check-observability.sh` | passed; raised thresholds in a copy made their rule tests fail |
| `docker compose config` | names each missing secret; valid with them set |
| Stack with test doubles | all healthy; `QoptServiceDown` reached Alertmanager in about 1 min; Loki labels present; trace-ID query returned lines of two services; four dashboards, every query ran |
| Memory at idle (one sample, MiB) | Grafana 84, Loki 63, Alloy 48, Prometheus 33, Alertmanager 17, postgres_exporter 7 |

## 11. Code part in the services (B14)

| Item | qopt-api | qopt-ingest | qopt-worker |
|---|---|---|---|
| Management port 8081 | `application.yml` (`QOPT_API_MANAGEMENT_PORT`) | `application.yml` (`QOPT_MANAGEMENT_PORT`) | `qopt-worker.yml` (`QOPT_WORKER_MANAGEMENT_PORT`); main connector off |
| Custom meters | none | `IngestMetrics` | `WorkerMetrics`, `EventPublisher` |
| Percentile histograms | `http.server.requests` | `http.server.requests` | also both worker timers |
| ECS logs, 100 % sampling | defaults of `qopt-service-commons` (`ObservabilityEnvironmentPostProcessor`) | same | same |
| Trace context | Micrometer Tracing (OpenTelemetry bridge); `X-Trace-Id` header and Problem Details `reference` | same; Kafka template and listener observed | same; Kafka observation, so event handling logs carry the producer's trace ID |
| Scrape test (all queried meters, no `service` label) | `ApiObservabilityIT` | `IngestObservabilityIT` | `WorkerObservabilityIT` |
| ECS and trace ID test | `LoggingIT` | `IngestIT` | `WorkerObservabilityIT` |

| Fixed in B14 | publish-failure tag `service` → `topic`; worker timers without buckets; no worker tracing; ingest meter tag `service` |
|---|---|
| Monitoring role | `01_roles.sql` creates `qopt_monitor` (`pg_monitor`, `CONNECT` on `qopt`) when `monitor_password` is passed; checked by `DatabasePrivilegesIT` |
