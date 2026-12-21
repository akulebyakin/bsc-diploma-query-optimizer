# Containers

Level: System. Every service of the compose files:

| File | Use |
|---|---|
| [`docker-compose.yml`](../../docker-compose.yml) | local stack |
| [`deploy/compose.prod.yml`](../../deploy/compose.prod.yml) | production on Coolify (ADR 0025), running since 2026-12-07 |
| [`deploy/compose.observability.yml`](../../deploy/compose.observability.yml) | observability; included by [`docker-compose.observability.yml`](../../docker-compose.observability.yml) (local) and by the production file |
| [`deploy/compose.observability.prod.yml`](../../deploy/compose.observability.prod.yml) | production additions for Grafana (host name, TLS, Keycloak-only sign-in) |
| [`docker-compose.debug.yml`](../../docker-compose.debug.yml) | debug override (section 5) |

Images: [`images.md`](images.md). Variables: [`env-vars.md`](env-vars.md). Measured memory and CPU:
[`metrics.md`](metrics.md).

## 1. Platform services

Memory and CPU are `deploy.resources.limits`, equal in both files. CPU limits are caps, not reservations (sum 13
locally, 12 in production, on purpose larger than 4 cores). "Published" = on the host, always `127.0.0.1`; production
publishes nothing (Coolify's Traefik is the only entry).

| Service | Role | Ports (container) | Published locally | Volumes | Health check | Memory | CPU | Stop grace |
|---|---|---|---|---|---|---|---|---|
| `postgres` | PostgreSQL 18, databases `qopt` and `keycloak`; one role per service (`docs/database/security.md`) | 5432 | `127.0.0.1:${QOPT_DB_HOST_PORT:-55433}` | `qopt-metadata` (data); `deploy/db-init/initdb/01_roles.sh` and `docs/database/sql/01_roles.sql` read-only | `pg_isready` every 2 s (prod 5 s) | 512M | 2.0 | 60 s |
| `qopt-migrate` | Flyway migrations as `app_admin`, then exits; every service waits for exit code 0 (ADR 0017) | none | no | none | none: a job (`HEALTHCHECK NONE`, section 4) | 384M | 1.0 | 30 s |
| `kafka` | One KRaft node (broker and controller), events between the services (ADR 0018) | 9092, 9093 | no | `kafka-data` | `kafka-broker-api-versions.sh` every 15 s | 768M | 1.0 | 60 s |
| `redis` | Sessions of `qopt-api`, key cache of `qopt-ingest` (ADR 0022); no persistence | 6379 | no | none | `redis-cli ping` every 5 s | 128M | 0.5 | 10 s (default) |
| `keycloak` | Sign-in, realm `qopt` imported at start (ADR 0019) | 8080, 9000 (management) | `127.0.0.1:${KC_HTTP_PORT:-8180}` → 8080 | realm file and theme read-only | `/health/ready` on 9000 over bash `/dev/tcp` | 768M | 2.0 | 60 s |
| `qopt-api` | JSON API and backend for frontend (ADR 0016, 0019) | 8080, 8081 (management) | no (through the proxy) | snapshot folder read-only | `wget` `:8081/actuator/health`, every 10 s (prod 15 s), start period 120 s | 768M | 2.0 | 30 s |
| `qopt-ingest` | Collector endpoint `POST /api/v1/ingest/batches` (ADR 0017) | 8080, 8081 | no | none | as `qopt-api` | 512M | 2.0 | 30 s |
| `qopt-worker` | Analysis and replay verification; starts the replay containers through the Docker socket (ADR 0005, 0025) | 8080, 8081 | no | Docker socket (read-write), snapshot folder read-only | as `qopt-api` | 512M | 1.0 | 30 s |
| `qopt-web` | SPA on unprivileged nginx with the content security policy | 8080 | no (through the proxy) | none | `wget /healthz` every 10 s (prod 15 s) | 64M | 0.5 | 10 s (default) |
| `proxy` (local only) | Traefik v3.6 as a stand-in for Coolify's Traefik: same path rules on one origin | 8088 | `127.0.0.1:${QOPT_HTTP_PORT:-8088}` | Docker socket read-only (labels) | `traefik healthcheck --ping` | 256M | 1.0 | 10 s (default) |
| replay container (per job) | `postgres:18.0` started by `qopt-worker` for one verification, removed afterwards | random | on the Docker host's gateway, for the worker | none | Testcontainers wait strategy | `QOPT_REPLAY_MEMORY` (1GB) | `QOPT_REPLAY_CPUS` (2.0) | removed by the worker |

| Production difference (`deploy/compose.prod.yml`) | Why |
|---|---|
| images `ghcr.io/akulebyakin/qopt-<module>:${IMAGE_TAG}`, no `build`, no ports | built by CI |
| Traefik labels `Host(...)`, TLS, `traefik.docker.network` | section 2 |
| host values required, except `QOPT_SNAPSHOT_HOST_DIR` (default `/srv/qopt/snapshots`) | Coolify 4.7.10 refuses `${VAR:?}` in a volume source |
| replay limits fixed `1GB`, `2.0` | |
| role files mounted as directories `deploy/db-init/initdb`, `deploy/db-init/sql` (copy kept equal by `scripts/checks/check-deploy-copies.sh`) | Coolify fails on a new single-file mount ([`deployment.md`](../backend/deployment.md) 8, 11.8) |

## 2. Networks

Four named networks in every file (identical definitions, so that `include` merges them):

| Network | Members | Purpose |
|---|---|---|
| `frontend` | `proxy`, `qopt-web`, `qopt-api`, `qopt-ingest`, `keycloak`, `grafana` | what the reverse proxy routes to; Grafana's back channel to Keycloak |
| `backend` | `kafka`, `keycloak`, `qopt-api`, `qopt-ingest`, `qopt-worker` | events and the Keycloak back channel of `qopt-api` |
| `data` | `postgres`, `redis`, `qopt-migrate`, `keycloak`, `qopt-api`, `qopt-ingest`, `qopt-worker` | state |
| `observability` | `prometheus`, `alertmanager`, `grafana`, `loki`, `alloy`, `postgres-exporter`, and the scraped `qopt-api`, `qopt-ingest`, `qopt-worker`, `postgres` | metrics and logs |

| Rule | Reason |
|---|---|
| Isolation | `qopt-web` and the proxy cannot reach PostgreSQL, Redis, Kafka; Kafka only from the three services; observability sees only management ports and PostgreSQL. Local Traefik uses `frontend` (`--providers.docker.network`) |
| No network is `internal:` | an internal-only container cannot publish a port (checked 2026-12-03, Docker 29.9.3), and local `postgres` publishes a loopback port; an internal `data` only in production would need a second definition, which `include` forbids |
| Replay containers | Docker's default bridge; `qopt-worker` reaches them via the host gateway |
| Coolify (4.7.10, 2026-12-07) | adds its own network per resource and connects Traefik only there; on the first deployment (run 47737442251) Traefik picked another network and `/api/**` timed out. Routed services (`keycloak`, `qopt-api`, `qopt-ingest`, `qopt-web`, `grafana`) carry `traefik.docker.network: ${COOLIFY_RESOURCE_UUID:-qopt_frontend}` |

## 3. Observability services

From `deploy/compose.observability.yml` (ADR 0023, [`docs/backend/observability.md`](../backend/observability.md)).
Started locally with `docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d`; always on in
production. All on `observability`; Grafana also on `frontend`.

| Service | Image | Role | Published locally | Volumes | Health check | Memory | CPU |
|---|---|---|---|---|---|---|---|
| `prometheus` | `prom/prometheus:v3.5.0` | scrapes `:8081/actuator/prometheus` of the services, the exporter, Alertmanager; rules in `alerts.yml` | `127.0.0.1:9090` | config read-only, `prometheus-data` | `wget /-/ready` | 256M | 0.5 |
| `alertmanager` | `prom/alertmanager:v0.28.1` | sends alerts to Telegram | `127.0.0.1:9093` | config read-only, `alertmanager-data`; secret `telegram_bot_token` | `wget /-/ready` | 64M | 0.25 |
| `grafana` | `grafana/grafana:12.1.0` | dashboards, sign-in through Keycloak | `127.0.0.1:3000` (prod: Traefik on `${QOPT_GRAFANA_DOMAIN}`) | config and dashboards read-only, `grafana-data` | `wget /api/health` | 192M | 0.5 |
| `loki` | `grafana/loki:3.5.3` | log store | no | config read-only, `loki-data` | `wget /ready` | 256M | 0.5 |
| `alloy` | `grafana/alloy:v1.10.0` | reads container logs through the Docker socket (read-only) and sends them to Loki | no | config read-only, Docker socket read-only, `alloy-data` | `/-/ready` on 12345 over bash `/dev/tcp` (no curl or wget in the image); added 2026-12-03 | 128M | 0.5 |
| `postgres-exporter` | `prometheuscommunity/postgres-exporter:v0.17.1` | PostgreSQL metrics as role `qopt_monitor` | no | none | `wget /metrics` | 32M | 0.25 |

Totals: 928 MB memory and 2.5 CPUs as limits.

## 4. Common settings

| Setting | Rule |
|---|---|
| Logging | `json-file`, rotation 10 MB x 3 (`x-logging`); Alloy reads via the Docker API; nginx logs linked to stdout/stderr (build fails otherwise); Spring services log ECS JSON |
| Shutdown | `SIGTERM`, then `SIGKILL` after `stop_grace_period`: Java 30 s (graceful shutdown is the Spring Boot default; `java` is PID 1 in exec form), PostgreSQL/Kafka/Keycloak 60 s, nginx (`SIGQUIT`) and Traefik 10 s |
| Restart | `unless-stopped`; `"no"` for `qopt-migrate` |
| Start order | `postgres` healthy → `qopt-migrate` exited 0 + `kafka` healthy → services (+ `redis`, `keycloak`) → `proxy` after `qopt-web` |
| Users | Java uid 10001, `qopt-web` uid 101; `qopt-worker` joins the socket group (`group_add: ${DOCKER_GID}`) |
| `qopt-migrate` without health check | a job: `service_completed_successfully` (exit 0) is the stronger condition |

## 5. Debugging `qopt-api` (local only)

[`docker-compose.debug.yml`](../../docker-compose.debug.yml) adds a JDWP agent to `qopt-api` and publishes port 5005
only on `127.0.0.1`:

```bash
docker compose -f docker-compose.yml -f docker-compose.debug.yml up -d qopt-api
```

Then attach the IDE ("Remote JVM Debug" in IntelliJ IDEA) to `localhost:5005` (`QOPT_DEBUG_PORT` changes the host
port). `suspend=n`, so the service starts without a debugger. While a breakpoint stops all threads the health check
fails; after six failures compose shows the container as unhealthy but does not restart it. The override is not used
by CI or production.
