# Observability configuration (step B14)

Level: System. Decision: [ADR 0023](../decisions/0023-observability-stack.md). Architecture: `architecture.md`
sections 9, 10 and 12. Plan: `implementation-plan.md`, step B14.

B14 has two parts: the **configuration** under `deploy/` with the check script `scripts/ci/check-observability.sh`
(sections 1-8, verified in section 10) and the **code** in the three services, the monitoring role and the CI job
(section 11). Section 9 lists what is still open.

All thresholds, retention periods and memory limits are **proposals**; none was measured on the platform.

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

The Micrometer name is the Prometheus name with dots and without the suffix (e.g. `qopt.analysis.duration`).
- Every series is registered at start-up with value 0. `CANCELLED` is written by the API while a job is still queued,
  so the worker never counts it and it has no series yet. `NONE` (`WorkerMetrics.NO_VERDICT`) means no verdict.
- Dashboard queries sum over the timer tags, so tags added later need no dashboard change.
- `qopt-api` publishes no Kafka event yet; when it does, it registers `qopt.events.publish.failures` with `topic` the
  same way. Its only custom meters are those of the assistant (`AssistantMetrics`, ADR 0046); tags hold ids of models,
  tools and reasons, never message text.

### 2.2 Standard meters used

- `http_server_requests_seconds_*` (tags `method`, `uri`, `status`, `outcome`): service overview,
  `QoptHighServerErrorRate`, `QoptApiLatencyHigh`. Buckets require percentile histograms (section 9).
- JVM and process: `jvm_memory_*`, `jvm_gc_*`, `jvm_threads_*`, `jvm_classes_loaded_classes`,
  `jvm_buffer_memory_used_bytes`, `process_cpu_usage`, `system_cpu_usage`, `process_uptime_seconds`,
  `logback_events_total`, `hikaricp_connections_{active,idle,pending}`.
- postgres_exporter: `pg_up`, `pg_stat_database_numbackends`.
- `up`: `QoptServiceDown`, `QoptDatabaseDown`, "Service up" panel.

### 2.3 Labels

Every target has `job` and a static label `service`, with the same values as the Loki label, so panels and log
queries select the same service. The services therefore set **no** meter tag `service` (Prometheus would rename it to
`exported_service`); the scrape tests of section 11 check this. Alerts get the external label `environment` from
`QOPT_ENVIRONMENT` (default `local`).

## 3. Prometheus

Scrape and evaluation every 15 s on port 8081, the management port the reverse proxy does not route
(`architecture.md` section 8). Retention 15 days (`PROMETHEUS_RETENTION`). `--enable-feature=expand-external-labels`
is needed for `${QOPT_ENVIRONMENT}` in `prometheus.yml`.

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

`alerts.test.yml` checks with synthetic series that each rule fires at the right time with the right labels and
stays silent for near misses (traffic below the minimum, a queue of exactly 10, `DEGRADES`, etc.). It tests the rule
logic, not the thresholds; those are revisited after the load test (B17).

## 5. Alertmanager and Telegram

- One receiver `telegram`; grouped by `alertname` and `service`; `group_wait` 30 s, `group_interval` 5 min,
  `repeat_interval` 4 h; resolved messages sent.
- Inhibit: `QoptDatabaseDown` suppresses 5xx and latency alerts; `QoptServiceDown` suppresses the other alerts of
  that service.
- The bot token is the compose secret `/run/secrets/telegram_bot_token` (source `TELEGRAM_BOT_TOKEN_FILE`, readable by
  uid 65534, `chmod 0444`). Alertmanager cannot read the chat ID from a file or the environment, so `entrypoint.sh`
  substitutes `TELEGRAM_CHAT_ID` and refuses to start if it is not an integer or the token file is missing.
- Owner set-up: create a bot with BotFather, add it to a chat, read the chat ID (`getUpdates`), store the token
  outside the repository and set both variables.

## 6. Logs: Alloy and Loki

Alloy reads the logs of Docker Compose containers through the read-only Docker socket and sets two labels:
- `service`: the compose service name;
- `level`: `log.level` of the ECS JSON line in lower case (flat or nested form); non-JSON lines get `unknown`.

Trace IDs stay in the line (as labels they would create one stream per request); the logs dashboard filters with
`|= "<traceId>"` across all services.

Loki keeps logs 168 h (7 days), enforced by the compactor. If memory or disk on the 8 GB VM runs short, retention is
reduced first (ADR 0023).

## 7. Grafana

Data sources and dashboards are provisioned from files; plugin downloads, update checks and analytics are off, so
the only outbound call is the Keycloak sign-in.

Sign-in through Keycloak (generic OAuth, `grafana.ini`):
- realm `qopt`, confidential client `grafana`, standard flow with PKCE, scopes `openid profile email`;
- the browser uses `KEYCLOAK_PUBLIC_URL`, Grafana calls the token and user-info endpoints at `KEYCLOAK_INTERNAL_URL`;
- roles: client roles of `grafana`, put into the claim `grafana_roles` by the realm's "grafana client roles" mapper
  (`deploy/keycloak/realm-qopt.json`). `grafana-admin` → Admin, `grafana-viewer` → Viewer, neither → sign-in refused
  (`role_attribute_strict`). They are independent of the platform roles in `user_role` (ADR 0019);
- the local `admin` account stays as break-glass login; `GRAFANA_DISABLE_LOGIN_FORM=true` hides the form.

Variables: `GRAFANA_ADMIN_PASSWORD`, `GRAFANA_OAUTH_CLIENT_SECRET` (required); `GRAFANA_ROOT_URL` (trailing slash),
`GRAFANA_COOKIE_SECURE`, `GRAFANA_DISABLE_LOGIN_FORM`, `GRAFANA_OAUTH_ENABLED`, `KEYCLOAK_PUBLIC_URL`,
`KEYCLOAK_INTERNAL_URL` (defaults in `observability.env.example`).

## 8. Compose file and checks

| Service | Image | Memory limit |
|---|---|---|
| prometheus | `prom/prometheus:v3.5.0` | 256M |
| alertmanager | `prom/alertmanager:v0.28.1` | 64M |
| grafana | `grafana/grafana:12.1.0` | 192M |
| loki | `grafana/loki:3.5.3` | 256M |
| alloy | `grafana/alloy:v1.10.0` | 128M |
| postgres-exporter | `prometheuscommunity/postgres-exporter:v0.17.1` | 32M |

Limits total 928 MB, while `architecture.md` section 12 budgets about 1 GB for Redis and observability together;
to be checked on the real stack. Ports are bound to 127.0.0.1 only (Grafana 3000, Prometheus 9090, Alertmanager
9093); on the VM the reverse proxy routes `grafana.<domain>`.

Required variables: `TELEGRAM_CHAT_ID`, `TELEGRAM_BOT_TOKEN_FILE`, `GRAFANA_ADMIN_PASSWORD`,
`GRAFANA_OAUTH_CLIENT_SECRET`, `POSTGRES_EXPORTER_PASSWORD`; `docker compose` names any that is missing.

```bash
cp deploy/observability.env.example deploy/.env   # fill in the five required values
docker compose -f deploy/compose.observability.yml up -d
# Grafana: http://localhost:3000 (admin / GRAFANA_ADMIN_PASSWORD)
```
Alone, the stack cannot reach the services, so `QoptServiceDown` and `QoptDatabaseDown` fire after a minute. With
the platform it is included through `include:` (locally `docker-compose.observability.yml`, in production
`deploy/compose.prod.yml`) and shares the services' network.

`check-observability.sh` (Docker, image tags from the compose file) runs `promtool check config`, `check rules`,
`test rules`; `amtool check-config` and `template render`; `loki -verify-config`; `alloy fmt`; JSON validity, unique
UIDs and data sources of the dashboards; `docker compose config` with placeholder secrets.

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

Cloud container, Docker 29.9.3, Compose 5.7.1. This records what was checked, not platform performance.
- `check-observability.sh` passed; raising two thresholds in a copy of `alerts.yml` made their rule tests fail.
- `docker compose config` fails with a message for each missing secret and is valid with them set.
- Stack start with test doubles (PostgreSQL 18 with `qopt_monitor`; fake `qopt-api` and `qopt-worker` serving metrics
  on 8081 and printing ECS lines): all containers healthy; targets up except the deliberately missing `qopt-ingest`;
  `QoptServiceDown` fired after about a minute and reached Alertmanager with `environment="local"` (Telegram call
  rejected, placeholder token); Loki labels `service` and `level` present; a trace ID query returned lines of both
  services; Grafana data sources healthy, four dashboards, Keycloak provider listed; every dashboard query ran
  without error.
- Memory right after start, no load (one `docker stats` sample): Grafana 84 MiB, Loki 63, Alloy 48, Prometheus 33,
  Alertmanager 17, postgres_exporter 7. This says nothing about memory under load.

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

Fixed in B14: the worker's publish failure counter used tag `service` instead of `topic`; worker timers had no
buckets (empty quantile panels); the worker had no tracing; `qopt-ingest` set a meter tag `service`.
`jvm_gc_pause_seconds` appears only after the first collection, so the scrape tests do not require it. Because
Logback is configured once per JVM, `WorkerObservabilityIT` captures the log line with its own ECS appender.

Monitoring role: `01_roles.sql` creates `qopt_monitor` (member of `pg_monitor`, `CONNECT` on `qopt`, no usage of
schema `public`) when `monitor_password` is passed; `01_roles.sh` passes `POSTGRES_EXPORTER_PASSWORD` if set. The
variable is optional so existing callers keep working; without the role `QoptDatabaseDown` fires.
`DatabasePrivilegesIT` checks the role's membership and rights.
