# Environment variables by container

Source of names: [`.env.example`](../../.env.example) (names only, no values) and the `environment:` blocks of
[`docker-compose.yml`](../../docker-compose.yml), [`deploy/compose.prod.yml`](../../deploy/compose.prod.yml) and
[`deploy/compose.observability.yml`](../../deploy/compose.observability.yml). Values never go into the repository:
locally they are generated into the git-ignored `.env`
(`scripts/docker/generate-env.sh > .env.new && mv .env.new .env`), in production they are Coolify's environment
variables (ADR 0025, [`deployment.md`](../backend/deployment.md) section 11.1).

Legend: **req** = required, `${VAR:?}` in the compose file, compose stops with a message when it is missing (no
default passwords); **opt** = optional with the default shown; **fixed** = set in the compose file, not from `.env`;
**secret** = keep out of logs and chats.

## 1. Compose-level (image selection, ports, paths)

| Variable | Kind | Used by | Meaning |
|---|---|---|---|
| `QOPT_IMAGE_PREFIX` | opt, empty | local file | registry prefix of the platform images, e.g. `ghcr.io/akulebyakin/` |
| `QOPT_IMAGE_TAG` | opt, `dev` | local file | tag of the platform images (`build-images.sh` uses the 12-character commit SHA) |
| `QOPT_REVISION` | opt, `unknown` | local file (build) | full commit SHA written to the image label `org.opencontainers.image.revision` |
| `IMAGE_TAG` | req (prod) | production file | commit SHA of `ghcr.io/akulebyakin/qopt-<module>`; set by `deploy.yml` / `rollback.yml` |
| `QOPT_DOMAIN`, `QOPT_KEYCLOAK_DOMAIN`, `QOPT_GRAFANA_DOMAIN` | req (prod) | production file | host names routed by Traefik |
| `TRAEFIK_ENTRYPOINT`, `TRAEFIK_CERTRESOLVER` | opt, `https`, `letsencrypt` | production file | names in Coolify's Traefik |
| `QOPT_HTTP_PORT` | opt, `8088` | `proxy` (local) | loopback port of the reverse proxy |
| `QOPT_DB_HOST_PORT` | opt, `55433` | `postgres` (local) | loopback port of PostgreSQL |
| `KC_HTTP_PORT` | opt, `8180` | `keycloak` (local) | loopback port of Keycloak |
| `QOPT_DEBUG_PORT` | opt, `5005` | `docker-compose.debug.yml` | loopback port of the JDWP agent of `qopt-api` |
| `PROMETHEUS_PORT`, `ALERTMANAGER_PORT`, `GRAFANA_PORT` | opt, `9090`, `9093`, `3000` | observability (local) | loopback ports |
| `QOPT_SNAPSHOT_HOST_DIR` | opt: `./docker/snapshots` locally, `/srv/qopt/snapshots` in prod | `qopt-api`, `qopt-worker` | host folder with the database copies, mounted read-only; `qopt-api` shows this path on the page Database copies |
| `QOPT_SNAPSHOT_MAX_UPLOAD_SIZE` | opt, `2GB` | `qopt-api` | largest upload of a database copy (ADR 0078) |
| `QOPT_SNAPSHOT_MIN_FREE_SPACE` | opt: `5GB` locally, `10GB` in prod | `qopt-api` | an upload that would leave less free disk space is refused |
| `DOCKER_GID` | req | `qopt-worker` | group id of the Docker socket, joined through `group_add` |
| `COMPOSE_FILE`, `COMPOSE_PROJECT_NAME` | opt | Docker Compose | file selection (e.g. with observability), project name (default `qopt`) |

## 2. Per container

### `postgres`
| Variable | Kind | Meaning |
|---|---|---|
| `POSTGRES_USER` | fixed `postgres` | container superuser, used once by `deploy/db-init/initdb/01_roles.sh` |
| `POSTGRES_PASSWORD` ← `QOPT_DB_SUPERUSER_PASSWORD` | req, secret | superuser password (first initialisation only) |
| `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_REPORT_PASSWORD`, `QOPT_DB_API_PASSWORD`, `QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`, `QOPT_DB_KEYCLOAK_PASSWORD` | req, secret | passwords of `app_admin`, `qopt_report`, `qopt_api`, `qopt_ingest`, `qopt_worker`, `keycloak`, set by the init script |
| `POSTGRES_EXPORTER_PASSWORD` | opt locally, req in prod; secret | creates the monitoring role `qopt_monitor` when set |

### `qopt-migrate`
| Variable | Kind | Meaning |
|---|---|---|
| `QOPT_DB_URL` | fixed `jdbc:postgresql://postgres:5432/qopt` | target database |
| `QOPT_DB_ADMIN_PASSWORD` | req, secret | connects as `app_admin` |

### `kafka`
All fixed in the compose file (`KAFKA_NODE_ID`, `KAFKA_PROCESS_ROLES`, listeners, replication factors 1,
`KAFKA_LOG_DIRS`, `KAFKA_HEAP_OPTS=-Xms256m -Xmx256m`). No secret: plain text on the internal networks only (ADR 0018).

### `redis`
| Variable | Kind | Meaning |
|---|---|---|
| `REDIS_PASSWORD`, `REDISCLI_AUTH` ← `QOPT_REDIS_PASSWORD` | req, secret | `--requirepass`; `REDISCLI_AUTH` for the health check |

### `keycloak`
| Variable | Kind | Meaning |
|---|---|---|
| `KC_DB`, `KC_DB_URL`, `KC_DB_USERNAME` | fixed | database `keycloak` on `postgres` as role `keycloak` |
| `KC_DB_PASSWORD` ← `QOPT_DB_KEYCLOAK_PASSWORD` | req, secret | |
| `KC_HOSTNAME` | opt `http://localhost:8180`; prod `https://${QOPT_KEYCLOAK_DOMAIN}` | browser address and issuer |
| `KC_HOSTNAME_STRICT`, `KC_HOSTNAME_BACKCHANNEL_DYNAMIC`, `KC_PROXY_HEADERS`, `KC_HTTP_ENABLED`, `KC_HEALTH_ENABLED`, `KC_METRICS_ENABLED` | fixed | proxy and management settings |
| `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD` | req, secret | temporary admin of realm `master` |
| `QOPT_API_CLIENT_SECRET`, `QOPT_SCRIPTS_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET` | req, secret | client secrets substituted into `realm-qopt.json` at import |
| `GRAFANA_CLIENT_SECRET` ← `GRAFANA_OAUTH_CLIENT_SECRET` | req, secret | client `grafana` (same value as Grafana's) |
| `QOPT_API_REDIRECT_URI`, `QOPT_API_POST_LOGOUT_REDIRECT_URI` | from `QOPT_PUBLIC_URL` (opt `http://localhost:8088`) / `QOPT_DOMAIN` | redirect URIs of client `qopt-api` |
| `GRAFANA_REDIRECT_URI`, `GRAFANA_POST_LOGOUT_REDIRECT_URI` | from `GRAFANA_ROOT_URL` / `QOPT_GRAFANA_DOMAIN` | redirect URIs of client `grafana` |
| `JAVA_OPTS_KC_HEAP` | fixed | heap 65 % of the container limit |

### `qopt-api`
| Variable | Kind | Meaning |
|---|---|---|
| `QOPT_DB_URL` | fixed | `jdbc:postgresql://postgres:5432/qopt` |
| `QOPT_DB_API_PASSWORD` | req, secret | role `qopt_api` |
| `QOPT_KAFKA_BOOTSTRAP_SERVERS` | fixed `kafka:9092` | |
| `QOPT_REDIS_HOST` (fixed `redis`), `QOPT_REDIS_PASSWORD` | req, secret | sessions and caches |
| `QOPT_OIDC_ISSUER_URI` | from `KC_HOSTNAME` / `QOPT_KEYCLOAK_DOMAIN` | issuer as the browser sees it |
| `QOPT_KEYCLOAK_URL` | fixed `http://keycloak:8080` | back channel (token, keys, Admin API) |
| `QOPT_API_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET` | req, secret | Keycloak clients |
| `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD` | req; password secret | first administrator (removed from Coolify after the first sign-in) |
| `QOPT_SCRIPTS_ACCOUNT_EMAIL` | opt, empty | platform account of the client `qopt-scripts` |
| `QOPT_VIRTUAL_THREADS` ← `QOPT_API_VIRTUAL_THREADS` | opt `true` (local file only) | ADR 0020; `false` only for the load-test comparison |
| `QOPT_SNAPSHOT_DIR` | fixed `/srv/qopt/snapshots` | mount point of the snapshot folder |
| `QOPT_SNAPSHOT_UPLOAD_DIR` | fixed `/srv/qopt/snapshot-uploads` | volume `snapshot-uploads`; empty = no uploads |
| `JAVA_TOOL_OPTIONS` | image default `-XX:MaxRAMPercentage=50.0 -XX:+ExitOnOutOfMemoryError` | overridden only by `docker-compose.debug.yml` (adds JDWP) |
| `QOPT_ASSISTANT_*` (chat switch, provider URL, model, API key, prices, fallback provider, rate limit, token budget) | opt, off by default (`QOPT_ASSISTANT_CHAT_ENABLED=false`); keys secret | query tuning assistant, ADR 0046; set in `deploy/compose.prod.yml` only, list in `.env.example` and `docs/ai-assistant/deployment.md` |
| further optional settings | opt | session timeout, cookie flag, cache lifetimes, collector URL: `.env.example`, section Keycloak |

### `qopt-ingest`
`QOPT_DB_URL` (fixed), `QOPT_DB_INGEST_PASSWORD` (req, secret), `QOPT_KAFKA_BOOTSTRAP_SERVERS` (fixed),
`QOPT_REDIS_HOST` (fixed), `QOPT_REDIS_PASSWORD` (req, secret), `QOPT_VIRTUAL_THREADS` ← `QOPT_INGEST_VIRTUAL_THREADS`
(opt `true`, local file only); optional limits `QOPT_INGEST_MAX_BODY_SIZE` (8MB), `QOPT_INGEST_MAX_STATEMENTS` (5000).

### `qopt-worker`
| Variable | Kind | Meaning |
|---|---|---|
| `QOPT_DB_URL` (fixed), `QOPT_DB_WORKER_PASSWORD` | req, secret | role `qopt_worker` |
| `QOPT_KAFKA_BOOTSTRAP_SERVERS` | fixed `kafka:9092` | |
| `QOPT_SNAPSHOT_DIR`, `QOPT_SNAPSHOT_UPLOAD_DIR` | fixed | snapshot folder and uploaded copies, both mounted read-only |
| `QOPT_REPLAY_MEMORY`, `QOPT_REPLAY_CPUS` | opt `1GB`, `2.0` locally; fixed in prod | limits of each replay container, recorded with every result (ADR 0005) |
| analysis settings | opt | `QOPT_ANALYSIS_*`, `QOPT_VERIFICATION_WORKER_ENABLED`, `QOPT_ENDPOINT_STATS_REFRESH_*`: `.env.example`, last section |

### `qopt-web`
| Variable | Kind | Meaning |
|---|---|---|
| `QOPT_KEYCLOAK_ORIGIN` | from `KC_HOSTNAME` / `https://${QOPT_KEYCLOAK_DOMAIN}` | Keycloak origin allowed in the CSP `form-action` (rendered at start-up) |

Build-time only (not runtime variables): `VITE_API_MOCK=false`, `VITE_API_BASE_URL=/api/v1` in `qopt-web/Dockerfile`.

### `proxy` (local only)
No variables of its own; its command reads `COMPOSE_PROJECT_NAME` (default `qopt`) to watch only this project and to
use the network `<project>_frontend`.

### Observability containers
| Container | Variables |
|---|---|
| `prometheus` | `QOPT_ENVIRONMENT` (opt `local`; `production` in prod), `PROMETHEUS_RETENTION` (opt `15d`) |
| `alertmanager` | `TELEGRAM_CHAT_ID` (req), secret file `TELEGRAM_BOT_TOKEN_FILE` (req, secret, mounted as `/run/secrets/telegram_bot_token`) |
| `grafana` | `GF_SECURITY_ADMIN_PASSWORD` ← `GRAFANA_ADMIN_PASSWORD` (req, secret), `GF_AUTH_GENERIC_OAUTH_CLIENT_SECRET` ← `GRAFANA_OAUTH_CLIENT_SECRET` (req, secret), `GRAFANA_ROOT_URL`, `GRAFANA_COOKIE_SECURE`, `GRAFANA_DISABLE_LOGIN_FORM`, `GRAFANA_OAUTH_ENABLED`, `KEYCLOAK_PUBLIC_URL`, `KEYCLOAK_INTERNAL_URL` (opt; fixed in prod), `GF_PATHS_CONFIG` (fixed) |
| `loki`, `alloy` | none |
| `postgres-exporter` | `DATA_SOURCE_URI` (from `QOPT_DB_HOST`, `QOPT_DB_PORT`, opt), `DATA_SOURCE_USER` ← `POSTGRES_EXPORTER_USER` (opt `qopt_monitor`), `DATA_SOURCE_PASS` ← `POSTGRES_EXPORTER_PASSWORD` (req, secret) |

## 3. Services run on the host

For `./mvnw` runs outside compose `.env.example` also lists `QOPT_DB_URL`, `QOPT_DB_ADMIN_USER` and
`QOPT_KAFKA_BOOTSTRAP_SERVERS=localhost:9092`; see [`docs/run-locally.md`](../run-locally.md).
