# Observability configuration (step B14)

Level: System. Decision: [ADR 0023](../decisions/0023-observability-stack.md). Architecture: `architecture.md`
sections 9, 10 and 12. Plan: `implementation-plan.md`, step B14.

Step B14 is split in two. The **configuration part** is the files under `deploy/` and the check script
`scripts/ci/check-observability.sh` (sections 1-8, verified in section 10). The **code part** (branch
`feat/b14b-service-meters`) is the meters, management and logging settings in the three services, the monitoring
database role and the CI job (section 11). Wiring `deploy/compose.observability.yml` into the main compose files
belongs to B13; section 9 lists what is still open.

All thresholds, retention periods and memory limits below are **proposals**. None was measured on the platform.

## 1. Files

| File | Purpose |
|---|---|
| `deploy/compose.observability.yml` | Compose file with `prometheus`, `alertmanager`, `grafana`, `loki`, `alloy`, `postgres-exporter`: exact image tags, memory limits, health checks, named volumes, secrets as required variables |
| `deploy/observability.env.example` | All variables of the compose file; copy to `deploy/.env` (git-ignored) for a local run |
| `deploy/prometheus/prometheus.yml` | Scrape jobs `qopt-api`, `qopt-ingest`, `qopt-worker` (`:8081/actuator/prometheus`), `postgres` (exporter), `prometheus`; rule file; Alertmanager target |
| `deploy/prometheus/alerts.yml` | Alert rules of ADR 0023 plus `QoptDatabaseDown` (section 4) |
| `deploy/prometheus/alerts.test.yml` | 12 unit tests of the rules for `promtool test rules` |
| `deploy/alertmanager/alertmanager.yml` | Route, inhibit rules and the Telegram receiver; a template with the single placeholder `${TELEGRAM_CHAT_ID}` |
| `deploy/alertmanager/entrypoint.sh` | Checks that `TELEGRAM_CHAT_ID` is an integer and the token secret is readable, renders the placeholder into `/tmp/alertmanager.yml`, starts Alertmanager |
| `deploy/alertmanager/telegram.tmpl` | Text of the Telegram message (status, alert name, environment, summary and description per alert) |
| `deploy/grafana/grafana.ini` | Grafana settings: generic OAuth with Keycloak, no sign-up, no analytics, no plugin downloads, JSON logs |
| `deploy/grafana/provisioning/datasources/datasources.yml` | Data sources Prometheus (UID `prometheus`) and Loki (UID `loki`) |
| `deploy/grafana/provisioning/dashboards/dashboards.yml` | Loads the dashboards from `/etc/grafana/dashboards` into folder QOPT, read-only in the UI |
| `deploy/grafana/dashboards/service-overview.json` | Request rate, 5xx share, 4xx rate, latency per service and per endpoint; service up; database connections |
| `deploy/grafana/dashboards/jvm.json` | Heap, non-heap, GC, CPU, threads, HikariCP, classes, log events, uptime |
| `deploy/grafana/dashboards/pipeline.json` | Ingest → analysis → verification meters and event publish failures |
| `deploy/grafana/dashboards/logs.json` | Loki log volume and log lines, variables `service`, `level`, `traceId`, `search` |
| `deploy/loki/config.yml` | Single-binary Loki on the local file system, TSDB schema v13, retention 168 h with the compactor |
| `deploy/alloy/config.alloy` | Docker log discovery, labels `service` and `level`, push to Loki |
| `scripts/ci/check-observability.sh` | Static checks in the official images (section 8) |

The dashboard JSON is the source; Grafana does not save UI changes back (`allowUiUpdates: false`).

## 2. Metric names

Prometheus names are what Micrometer's Prometheus registry produces from the meter names: dots become underscores,
timers get `_seconds`, counters get `_total`. The services register the meters in the code part.

### 2.1 Custom meters (ADR 0023)

| Prometheus name | Micrometer meter | Type | Tags | Producer | Used by |
|---|---|---|---|---|---|
| `qopt_ingest_batches_total` | `qopt.ingest.batches` | counter | `result` (for example `accepted`, `rejected`) | qopt-ingest | pipeline dashboard |
| `qopt_ingest_statements_total` | `qopt.ingest.statements` | counter | - | qopt-ingest | pipeline dashboard |
| `qopt_analysis_duration_seconds` | `qopt.analysis.duration` | timer (`_count`, `_sum`, `_max`, `_bucket`) | `trigger` (`REQUESTED`, `AUTOMATIC`) | qopt-worker | pipeline dashboard |
| `qopt_verification_duration_seconds` | `qopt.verification.duration` | timer (`_count`, `_sum`, `_max`, `_bucket`) | `status` (final status, as below) | qopt-worker | pipeline dashboard |
| `qopt_verification_total` | `qopt.verification` | counter | `status` (API `VerificationStatus`: `DONE`, `FAILED`, `REFUSED`, `CANCELLED`), `verdict` (`IMPROVES`, `NEUTRAL`, `DEGRADES`, `INCONCLUSIVE`, or `NONE` when there is no verdict) | qopt-worker | pipeline dashboard, `QoptVerificationFailures` |
| `qopt_verification_queue_depth` | `qopt.verification.queue.depth` | gauge | - | qopt-worker | pipeline dashboard, `QoptVerificationBacklog` |
| `qopt_events_publish_failures_total` | `qopt.events.publish.failures` | counter | `topic` | every service that publishes (qopt-ingest: `qopt.ingest.batch-received`; qopt-worker: `qopt.analysis.completed`, `qopt.verification.completed`) | pipeline dashboard, `QoptEventPublishFailures` |
| `qopt_worker_listener_errors_total` | `qopt.worker.listener.errors` | counter | `listener` (`qopt-worker-verification-requested`, `qopt-worker-analysis-requested`, `qopt-worker-batch-received`) | qopt-worker | logs and Prometheus; records whose handling threw an `Error` that the listener contained (ADR 0030) |

Code part (B14): `NONE` is the verdict value for verifications without a verdict (`WorkerMetrics.NO_VERDICT`). The
two timer tags `trigger` and `status` were added in B5; the dashboard queries sum over them (`sum by (le)`, `sum(...)`),
so they need no change. Every series a service can produce is registered at start-up with value 0: ingest results
`accepted`, `rejected`, `unauthorized`, `failed`; worker statuses `DONE` (with each of the four verdicts), `FAILED` and
`REFUSED` (with `NONE`). `CANCELLED` is written by the API while a job is still queued, so the worker never counts it;
it is a valid value of the tag but has no series yet. `qopt-api` publishes no Kafka event yet and therefore has no
custom meter; when it starts publishing (`analysis.requested`, `verification.requested`, `project.key-rotated`), it
registers `qopt.events.publish.failures` with the tag `topic` in the same way.

### 2.2 Standard meters used

- `http_server_requests_seconds_{count,sum,max,bucket}` (Spring MVC observation; tags `method`, `uri`, `status`,
  `outcome`): service overview, `QoptHighServerErrorRate`, `QoptApiLatencyHigh`. Buckets exist only with
  percentile histograms enabled (section 9).
- JVM and process binders: `jvm_memory_*`, `jvm_gc_*`, `jvm_threads_*`, `jvm_classes_loaded_classes`,
  `jvm_buffer_memory_used_bytes`, `process_cpu_usage`, `system_cpu_usage`, `process_uptime_seconds`,
  `logback_events_total`; HikariCP `hikaricp_connections_{active,idle,pending}`.
- postgres_exporter: `pg_up`, `pg_stat_database_numbackends`.
- `up` (Prometheus, per scrape target): `QoptServiceDown`, `QoptDatabaseDown`, "Service up" panel.

### 2.3 Labels

Every scrape target carries `job` and a static label `service` (`qopt-api`, `qopt-ingest`, `qopt-worker`,
`postgres`, `prometheus`). `service` has the same values as the Loki label, so a panel and a log query select the same
service. The services therefore set no meter tag `service` (no `management.metrics.tags.service`): Prometheus would
keep the target label and rename the scraped one to `exported_service`. The scrape tests of section 11 check that no
scraped series has a `service` label. Prometheus adds the external label `environment` from `QOPT_ENVIRONMENT` (default `local`) to alerts.

## 3. Prometheus

Scrape and evaluation interval 15 s. Targets are compose service names on port 8081, the management port that the
reverse proxy does not route (`architecture.md` section 8). TSDB retention 15 days (`PROMETHEUS_RETENTION`,
proposal). The flag `--enable-feature=expand-external-labels` is needed for `${QOPT_ENVIRONMENT}` in
`prometheus.yml`.

## 4. Alerts

| Alert | Condition (proposal) | Severity |
|---|---|---|
| `QoptServiceDown` | `up == 0` for a platform service for 1 min | critical |
| `QoptDatabaseDown` | `pg_up == 0` or the exporter not scraped, for 1 min (addition to the ADR 0023 list) | critical |
| `QoptHighServerErrorRate` | 5xx share of a service above 5% over 5 min, for 5 min, with at least 0.1 requests/s; Actuator URIs excluded | warning |
| `QoptApiLatencyHigh` | p95 of `qopt-api` requests above 500 ms for 10 min | warning |
| `QoptVerificationBacklog` | `qopt_verification_queue_depth` above 10 for 15 min | warning |
| `QoptVerificationFailures` | 3 or more verifications with `status="FAILED"` within 30 min (a `DEGRADES` verdict is not a failure) | warning |
| `QoptEventPublishFailures` | any increase of `qopt_events_publish_failures_total` within 5 min | warning |

The tests in `alerts.test.yml` use synthetic series. They check that each rule fires at the expected time with the
expected labels and text, and that it stays silent for near misses: healthy services, the observability components,
traffic below the minimum, Actuator errors, a queue of exactly 10, `DEGRADES` verdicts, a failure that left the
window. They test the rule logic, not whether the thresholds are right; the thresholds are revisited after the load
test (B17).

## 5. Alertmanager and Telegram

One receiver, `telegram`, for all alerts; grouped by `alertname` and `service`; `group_wait` 30 s,
`group_interval` 5 min, `repeat_interval` 4 h; resolved messages are sent. Inhibit rules: `QoptDatabaseDown`
suppresses the 5xx and latency alerts; `QoptServiceDown` suppresses the other alerts of the same service.

Secrets: the bot token is read by Alertmanager from `/run/secrets/telegram_bot_token`, a compose secret whose source
file is `TELEGRAM_BOT_TOKEN_FILE`. Alertmanager runs as uid 65534, so the file must be readable by that user
(`chmod 0444`). Alertmanager has no `chat_id_file` option and does not expand environment variables, so
`entrypoint.sh` replaces `${TELEGRAM_CHAT_ID}` with the environment value and refuses to start when the value is not
an integer or the token file is missing.

Owner set-up: create a bot with Telegram's BotFather, add it to a test chat, read the chat ID (for example from the
bot API's `getUpdates`), put the token into a file outside the repository and set the two variables.

## 6. Logs: Alloy and Loki

Alloy lists containers through the read-only Docker socket, keeps those started by Docker Compose and reads their
log streams. Labels:
- `service`: the compose service name (`com.docker.compose.service`);
- `level`: `log.level` of the ECS JSON line, lower case. Spring Boot writes it either as a flat key `"log.level"` or
  as a nested object, depending on the version; both are accepted. Lines that are not JSON get `unknown`.

No other field becomes a label. Trace IDs stay in the line: as labels they would create one stream per request. The
logs dashboard filters lines with `|= "<traceId>"`, which finds the same request in every service that logged it.

Loki: single binary, file system storage, TSDB index with 24 h periods, retention 168 h (7 days, proposal) enforced
by the compactor. If memory or disk on the 8 GB VM runs short, the retention is the first thing to reduce (ADR 0023).

## 7. Grafana

Data sources and dashboards are provisioned from files. Plugin preinstallation, update checks and analytics are off,
so the container makes no outbound calls apart from Keycloak sign-in.

Sign-in through Keycloak (generic OAuth), settings in `grafana.ini`:
- realm `qopt`, confidential client `grafana`, standard flow with PKCE; scopes `openid profile email`;
- the browser goes to `KEYCLOAK_PUBLIC_URL`; Grafana calls the token and user-info endpoints at
  `KEYCLOAK_INTERNAL_URL`;
- role mapping: client roles of the client `grafana`, read from `resource_access.grafana.roles`. `admin` → Grafana
  Admin, `viewer` → Viewer, neither → sign-in refused (`role_attribute_strict`). Grafana roles are independent of
  the platform roles in `user_role` (ADR 0019);
- the local `admin` account stays as a break-glass login; `GRAFANA_DISABLE_LOGIN_FORM=true` hides the form once
  Keycloak sign-in works.

What the Keycloak realm (B7, `deploy/keycloak/realm-qopt.json`) must contain: client `grafana` (confidential,
standard flow, redirect URI `<GRAFANA_ROOT_URL>login/generic_oauth`, post-logout redirect `<GRAFANA_ROOT_URL>login`),
client roles `admin` and `viewer`, and a "client roles" mapper for this client with claim
`resource_access.${client_id}.roles` added to the ID token and the user-info response. Grafana reads roles from
those two places; the Keycloak default adds client roles only to the access token.

Variables: `GRAFANA_ADMIN_PASSWORD` and `GRAFANA_OAUTH_CLIENT_SECRET` (required); `GRAFANA_ROOT_URL` (with trailing
slash), `GRAFANA_COOKIE_SECURE`, `GRAFANA_DISABLE_LOGIN_FORM`, `GRAFANA_OAUTH_ENABLED`, `KEYCLOAK_PUBLIC_URL`,
`KEYCLOAK_INTERNAL_URL` (defaults in `observability.env.example`).

## 8. Compose file and checks

| Service | Image | Memory limit (proposal) |
|---|---|---|
| prometheus | `prom/prometheus:v3.5.0` | 256M |
| alertmanager | `prom/alertmanager:v0.28.1` | 64M |
| grafana | `grafana/grafana:12.1.0` | 192M |
| loki | `grafana/loki:3.5.3` | 256M |
| alloy | `grafana/alloy:v1.10.0` | 128M |
| postgres-exporter | `prometheuscommunity/postgres-exporter:v0.17.1` | 32M |

Sum of limits: 928 MB. `architecture.md` section 12 budgets about 1 GB for Redis and observability together, so the
limits leave little for Redis; the budget is checked when B13 and B16 measure the real stack. Ports are published on
127.0.0.1 only (Grafana 3000, Prometheus 9090, Alertmanager 9093); on the VM the reverse proxy routes
`grafana.<domain>`.

Required variables: `TELEGRAM_CHAT_ID`, `TELEGRAM_BOT_TOKEN_FILE`, `GRAFANA_ADMIN_PASSWORD`,
`GRAFANA_OAUTH_CLIENT_SECRET`, `POSTGRES_EXPORTER_PASSWORD`. Without them `docker compose` stops with a message
naming the variable.

Local run of the stack alone:
```bash
cp deploy/observability.env.example deploy/.env   # fill in the five required values
docker compose -f deploy/compose.observability.yml up -d
# Grafana: http://localhost:3000 (admin / GRAFANA_ADMIN_PASSWORD)
```
Alone, the stack cannot reach the platform services or PostgreSQL: `QoptServiceDown` and `QoptDatabaseDown` fire
after a minute. With the platform, the main compose file includes this one (`include:` resolves the relative paths
against `deploy/`), so all containers share one network.

`scripts/ci/check-observability.sh` (needs Docker) runs, with the image tags taken from the compose file:
`promtool check config`, `promtool check rules`, `promtool test rules`; `amtool check-config` on the config rendered
with a placeholder chat ID; `amtool template render` of the Telegram template; `loki -verify-config`; `alloy fmt`
(the file must already be formatted); JSON validity, unique UIDs and provisioned data sources of the four dashboards;
`docker compose config` with placeholder secrets.

## 9. What the services deliver, and what is still open

| # | Item | Status |
|---|---|---|
| 1 | **Meters**: the seven meters of section 2.1 with these names and tags | done (B4, B5; completed in B14, section 11) |
| 2 | **Service settings**: `management.server.port=8081`; `management.endpoints.web.exposure.include=health,info,prometheus`; percentile histograms for `http.server.requests` in every service and for `qopt.analysis.duration`, `qopt.verification.duration` in the worker (without buckets the p95 alert and the quantile panels stay empty); `logging.structured.format.console=ecs`; `traceId` and `spanId` in the MDC through Micrometer Tracing (ADR 0023) | done, section 11 |
| 3 | **Monitoring role** `qopt_monitor` (member of `pg_monitor`, no platform data) | done: `docs/database/sql/01_roles.sql`, `docker/db-init/01_roles.sh`, `docs/database/security.md` |
| 4 | **Keycloak realm** (B7): client `grafana` with roles and mapper as in section 7 | open (B7) |
| 5 | **Main compose files** (B13): `include: deploy/compose.observability.yml` in the local and production files; service names `qopt-api`, `qopt-ingest`, `qopt-worker`, `postgres` as in the scrape targets; Traefik route for Grafana in `deploy/compose.prod.yml`; `POSTGRES_EXPORTER_PASSWORD` also in the environment of the `postgres` container, so that `01_roles.sh` creates `qopt_monitor` | open (B13) |
| 6 | **CI**: job `observability` in `.github/workflows/ci.yml` runs `scripts/ci/check-observability.sh` | done |
| 7 | **Acceptance of B14**: the four dashboards show data after a k6 run; a trace ID found in Loki shows the same request in api and worker; stopping a service sends "service down" to a test Telegram chat (screenshot in `docs/backend/deployment.md`) | open: needs the full stack (B13) and the owner's Telegram bot |

## 10. Verification of the configuration part (2026-11-25)

Done in a cloud container with Docker 29.9.3 and Compose 5.7.1; records what was checked, not platform performance.
- `scripts/ci/check-observability.sh`: all checks passed. Deliberately raising two thresholds in a copy of
  `alerts.yml` made the corresponding rule tests fail.
- `docker compose -f deploy/compose.observability.yml config`: fails with a message for each of the five missing
  secrets; valid with them set.
- Stack start: the six containers plus test doubles (PostgreSQL 18 with a `qopt_monitor` role, and two small Python
  processes named `qopt-api` and `qopt-worker` that served Micrometer-style metrics on 8081 and printed ECS JSON
  lines with both level formats), joined through `include:`. Results: all health checks healthy; targets `qopt-api`,
  `qopt-worker`, `postgres`, `prometheus` up, `qopt-ingest` down (not started); `pg_up` 1; `QoptServiceDown` for
  `qopt-ingest` fired after about a minute and reached Alertmanager with `environment="local"`, which attempted the
  Telegram call (rejected, placeholder token); Loki labels `service` and `level` (`info`, `error`, `unknown`) present;
  a trace ID query returned the line of both test services; Grafana data sources healthy, four dashboards in folder
  QOPT, Keycloak provider listed. Every dashboard query ran without error against the live Prometheus and Loki; the
  panels for meters the test doubles do not emit (GC, HikariCP, analysis) were empty, as expected.
- Memory right after start, without platform load (`docker stats`, one sample): Grafana 84 MiB, Loki 63 MiB, Alloy
  48 MiB, Prometheus 33 MiB, Alertmanager 17 MiB, postgres_exporter 7 MiB. This says nothing about memory under load.

## 11. Code part in the services (B14)

| Item | qopt-api | qopt-ingest | qopt-worker |
|---|---|---|---|
| Management port 8081, exposure `health,info,prometheus` | `application.yml` (`QOPT_API_MANAGEMENT_PORT`) | `application.yml` (`QOPT_MANAGEMENT_PORT`) | `qopt-worker.yml` (`QOPT_WORKER_MANAGEMENT_PORT`); the main connector is off (`server.port=-1`) |
| Custom meters (section 2.1) | none (publishes no event yet) | `IngestMetrics` | `WorkerMetrics`, `EventPublisher` |
| Percentile histograms | `http.server.requests` | `http.server.requests` | `http.server.requests`, `qopt.analysis.duration`, `qopt.verification.duration` |
| ECS JSON on the console, 100% sampling | defaults of `qopt-service-commons` (`ObservabilityEnvironmentPostProcessor`) | the same, also stated in `application.yml` | the same, also stated in `qopt-worker.yml` |
| Trace context | Micrometer Tracing with the OpenTelemetry bridge; `X-Trace-Id` response header and Problem Details `reference` (`qopt-service-commons`) | the same; observation on the Kafka template and listener (`KafkaConfig`) | tracing added in B14 (`pom.xml`); observation on the Kafka template and listeners (`spring.kafka.{template,listener}.observation-enabled`), so a log line written while handling an event carries the trace ID of the producer's `traceparent` header |
| Scrape test: every meter of section 2 that the dashboards and alerts query for the service, no `service` label | `ApiObservabilityIT` | `IngestObservabilityIT` | `WorkerObservabilityIT` (before the first job) |
| ECS and trace ID test | `LoggingIT` | `IngestIT` | `WorkerObservabilityIT` |

Changes in B14: the worker's publish failure counter had the tag `service` instead of `topic`, and the worker's timers
had no histogram buckets, so the quantile panels of the pipeline dashboard stayed empty; the worker had no tracing;
`qopt-ingest` set a common meter tag `service` (section 2.3). The meters and their names are otherwise unchanged.
`jvm_gc_pause_seconds` appears only after the first collection, so the scrape tests do not require it.
Logback is configured once per JVM, and the worker's integration tests keep several contexts cached side by side, so
`WorkerObservabilityIT` checks the ECS setting in `qopt-worker.yml` and captures the event's log line with an appender
of its own that uses Spring Boot's ECS encoder, in its own consumer group.

Monitoring role: `docs/database/sql/01_roles.sql` creates `qopt_monitor` (member of `pg_monitor`, `CONNECT` on `qopt`,
no usage of schema `public`) when the psql variable `monitor_password` is passed; `docker/db-init/01_roles.sh` passes
`POSTGRES_EXPORTER_PASSWORD` when it is set and prints a notice otherwise. The variable is optional so that the
existing callers of the script (tests, `docs/database/run_all.sh`, the main compose file of B13) keep working; without
the role the exporter cannot log in and `QoptDatabaseDown` fires. `DatabasePrivilegesIT` checks the role (membership,
database rights, no platform relation or function, a statistics query as the role, a denied table read).
