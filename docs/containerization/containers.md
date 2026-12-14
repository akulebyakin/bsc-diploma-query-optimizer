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

- Memory and CPU are limits (`deploy.resources.limits`), the same in the local and the production file.
- CPU limits are caps, not reservations: their sum (13 CPUs locally, 12 in production without the local proxy) is
  larger than a 4-core host on purpose; they stop one container from taking every core (for example Keycloak or a JVM
  during start-up) but do not reserve cores for the replay container.
- "Published" means on the host, always `127.0.0.1` locally; production publishes nothing and Coolify's Traefik is the
  only entry.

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

Production differences (`deploy/compose.prod.yml`):

- images `ghcr.io/akulebyakin/qopt-<module>:${IMAGE_TAG}` and no `build`; no published ports;
- Traefik labels with `Host(...)` rules and TLS, and `traefik.docker.network` (section 2);
- host-specific values required, except `QOPT_SNAPSHOT_HOST_DIR` (default `/srv/qopt/snapshots`: Coolify 4.7.10
  refuses `${VAR:?}` in a volume source);
- replay limits fixed to `1GB` and `2.0` instead of variables;
- the two database role files are mounted as the directories `deploy/db-init/initdb` and `deploy/db-init/sql` (the
  SQL file is a copy of `docs/database/sql/01_roles.sql`, kept equal by `scripts/checks/check-deploy-copies.sh` in
  `ci`); directories because Coolify fails on a newly added single-file mount
  ([`deployment.md`](../backend/deployment.md) sections 8 and 11.8).

## 2. Networks

Four named networks in every file (identical definitions, so that `include` merges them):

| Network | Members | Purpose |
|---|---|---|
| `frontend` | `proxy`, `qopt-web`, `qopt-api`, `qopt-ingest`, `keycloak`, `grafana` | what the reverse proxy routes to; Grafana's back channel to Keycloak |
| `backend` | `kafka`, `keycloak`, `qopt-api`, `qopt-ingest`, `qopt-worker` | events and the Keycloak back channel of `qopt-api` |
| `data` | `postgres`, `redis`, `qopt-migrate`, `keycloak`, `qopt-api`, `qopt-ingest`, `qopt-worker` | state |
| `observability` | `prometheus`, `alertmanager`, `grafana`, `loki`, `alloy`, `postgres-exporter`, and the scraped `qopt-api`, `qopt-ingest`, `qopt-worker`, `postgres` | metrics and logs |

Effect: `qopt-web` and the proxy cannot reach PostgreSQL, Redis or Kafka; Kafka is reachable only from the three
services; the observability containers see only the management ports of the services and PostgreSQL. The local
Traefik is told to use `frontend` (`--providers.docker.network`), because the routed services sit on several networks.

**`data` is `internal:` in production only** (since 2026-12-14). A container that is only on an internal network
cannot publish a port (checked on 2026-12-03 with Docker 29.9.3: a Redis container on an internal network with
`127.0.0.1:16379:6379` refused the connection), and the local `postgres` publishes a loopback port for `./mvnw` runs
and `psql`, so `docker-compose.yml` keeps `data` as a plain bridge. `deploy/compose.prod.yml` publishes no port, and
the observability `include` does not define `data`, so there it is `internal: true`: the network has no gateway out of
the host. Limit: Coolify adds its own network to every service (below), so a container on `data` can still reach the
outside through that network; `internal` removes the route of `data` itself, not every route. `frontend`, `backend`
and `observability` are unchanged. The replay containers run on Docker's default bridge, outside these networks;
`qopt-worker` reaches them through the Docker host's gateway address.

**Coolify (checked on the deployments of 2026-12-07, Coolify 4.7.10; `deployment.md` sections 8 and 11.8).** Coolify
adds its own network, named after the resource UUID, to every service and connects its Traefik only to that network.
On the first pipeline deployment (`deploy.yml` run 47737442251) Traefik picked an address on another network: `/api/**`
and Keycloak timed out although every container was healthy. The five routed services (`keycloak`, `qopt-api`,
`qopt-ingest`, `qopt-web`, `grafana`) therefore carry the label
`traefik.docker.network: ${COOLIFY_RESOURCE_UUID:-qopt_frontend}`; with it the smoke check passes.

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

- **Logging.** Every service uses the `json-file` driver with rotation at 10 MB and 3 files (`x-logging` anchor), so
  one container keeps at most 30 MB of logs on the host. Alloy reads the logs through the Docker API, which works with
  `json-file`. nginx in `qopt-web` writes its access and error logs to stdout and stderr (the base image links both
  files to `/dev/stdout` and `/dev/stderr`; the image build fails if the links are missing). The Spring Boot services
  log ECS JSON to stdout; since 2026-12-14 the nginx access log is JSON with the same flat ECS keys (`log.level`,
  `http.request.method`, `url.original`, `http.response.status_code`, `event.duration_s`, ...; `qopt-web/nginx.conf`),
  so Alloy labels it with `level=info`. Plain text remains: the nginx error log (nginx has no JSON format for it) and
  the logs of the official images (PostgreSQL, Kafka, Redis, Keycloak, Traefik).
- **Shutdown.** `docker compose stop` sends `SIGTERM`, then `SIGKILL` after `stop_grace_period`. Spring Boot shuts down
  gracefully on `SIGTERM` (`server.shutdown=graceful` is the default since Spring Boot 3.4; no service overrides it),
  so the Java services have 30 s; PostgreSQL, Kafka and Keycloak have 60 s to flush and close cleanly. nginx and
  Traefik stop on `SIGTERM` (nginx's image sets `STOPSIGNAL SIGQUIT`, a graceful stop) within the default 10 s.
  The Java entry point is `java` itself (exec form), so the signal reaches the JVM directly.
- **Restart.** `unless-stopped` for long-running services; `"no"` for `qopt-migrate`.
- **Start order.** `depends_on` with conditions: `postgres` healthy → `qopt-migrate` exited 0 and `kafka` healthy →
  the three services (and `redis`, `keycloak` healthy where needed) → `proxy` after `qopt-web` healthy.
- **Users.** The Java images run as uid 10001, `qopt-web` as uid 101; `qopt-worker` joins the group of the Docker socket
  (`group_add: ${DOCKER_GID}`).
- **Hardening.** Section 6.
- **`qopt-migrate` has no health check on purpose.** It is a job: it runs the migrations and exits. A health check
  would never become "healthy" before the process ends; the services wait for `service_completed_successfully`, which
  is the stronger condition (exit code 0).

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

## 6. Hardening of the containers

Set in `docker-compose.yml` and `deploy/compose.prod.yml` (anchor `x-hardened`) since 2026-12-14:

| Container | `cap_drop` | `no-new-privileges` | `read_only` | Writable | User |
|---|---|---|---|---|---|
| `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate` | `ALL` | yes | yes | tmpfs `/tmp` (64 MB: JVM and Tomcat temporary files) | 10001 |
| `qopt-web` | `ALL` | yes | yes | tmpfs `/tmp` (pid file, rendered CSP map, temporary files) | 101 |
| `redis` | `ALL` | yes | yes | the image's `/data` volume (unused: no persistence) | `redis` (before: root) |
| `proxy` (Traefik, local only) | `ALL` | yes | yes | nothing | root (reads the Docker socket it owns) |

Redis ran as root before: the compose command starts with `sh`, so the entry point of the image does not switch to
its user `redis`; `user: redis` fixes that. The nginx image now renders its template to `/tmp`
(`NGINX_ENVSUBST_OUTPUT_DIR=/tmp`, included by `qopt-web/nginx.conf`) instead of `/etc/nginx/conf.d`, so its root file
system can be read-only.

Not hardened: `postgres`, `kafka` and `keycloak` (their entry points change file owners or users at start, which needs
capabilities, and they write to their image file systems), and the observability images. `qopt-worker` keeps the
Docker socket (ADR 0025): with it the container can start any container on the host, which no capability setting
limits. Checked by `scripts/docker/stack-smoke.sh` (`LOG.md`, 2026-12-14).
