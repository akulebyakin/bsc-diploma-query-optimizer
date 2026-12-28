# Deployment (step B13 images and stack, step B16 continuous deployment)

ADR 0025 (images, registry, Coolify), ADR 0017 (services, migration job); architecture section 12. Sections 1-6:
images; 7-10: compose stacks, smoke test, memory; 11: continuous deployment and runbook. Image details and
measurements for the containerization criterion: [`docs/containerization/`](../containerization/README.md).

## 1. Files

| File | Purpose |
|---|---|
| `docker/java-service.Dockerfile` | One Dockerfile for every Spring Boot module (build argument `MODULE`) |
| `.dockerignore` | Context of the Java images: `pom.xml`, Maven wrapper, module folders |
| `qopt-web/Dockerfile`, `qopt-web/.dockerignore` | Production build of the SPA served by nginx |
| `qopt-web/nginx.conf` | SPA fallback, cache rules, `/healthz`, 503 for unrouted `/api/`, `/oauth2/`, `/login`, `/logout` |
| `qopt-web/nginx/security-headers.conf` | Security headers, CSP with a placeholder for the inline-script hash |
| `qopt-web/nginx/csp.conf.template` | Rendered at start-up: adds `QOPT_KEYCLOAK_ORIGIN` and GitHub to `form-action` |
| `qopt-web/scripts/csp-hashes.mjs` | Hashes the inline scripts of the built `index.html`; fails on inline styles or event handlers |
| `scripts/docker/build-images.sh` | Builds the images of existing modules, tagged `qopt-<module>:<git sha>` |

## 2. Java image (`docker/java-service.Dockerfile`)

| Part | Value |
|---|---|
| Build stage | `eclipse-temurin:25.0.5.1_2-jdk`, `./mvnw -pl $MODULE -am -DskipTests package`, BuildKit cache on `/root/.m2` |
| Jar | `*-exec.jar` (classifier of `qopt-migrate`) or the single repackaged jar; fails unless exactly one |
| Layers | `jarmode=tools extract --layers`: a code change replaces only the app layer (57 kB vs 15.2 MB deps) |
| Runtime stage | `eclipse-temurin:25.0.5.1_2-jre-alpine` + `apk upgrade`; user `qopt` 10001, no shell, no home |
| JVM | `-XX:MaxRAMPercentage=50.0 -XX:+ExitOnOutOfMemoryError` (75 % until B17, section 10) |
| Targets | `service`: `HEALTHCHECK` on `:${MANAGEMENT_PORT}/actuator/health` (15 s, start 90 s); `job` (`qopt-migrate`): none |
| Labels | OCI `title`, `source`, `revision` |

## 3. Web image (`qopt-web/Dockerfile`)

| Part | Value |
|---|---|
| Build stage | `node:22.23.5-alpine`, `npm run build` with `VITE_API_MOCK=false` (also as `ENV`); source maps and `mockServiceWorker.js` removed |
| Runtime stage | `nginx:1.30.8-alpine-slim`, uid 101, port 8080 (unprivileged image had 9 HIGH/CRITICAL on 2026-11-25) |
| Routing | `/assets/*` immutable for 1 year (2xx/3xx only); rest `no-cache`; SPA fallback to `index.html`; unrouted `/api/`, `/oauth2/`, `/login`, `/logout` → 503 + `Retry-After: 30` (API down during a deploy); `/healthz` |
| Headers | CSP, `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy` (microphone self-only for dictation, ADR 0053), COOP, CORP; `server_tokens off`; HSTS (same value as the API) |

CSP: `default-src 'self'; script-src 'self' 'sha256-…'; style-src 'self'; img-src 'self'; font-src 'self';
connect-src 'self'; worker-src 'self'; manifest-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none';
form-action 'self' [QOPT_KEYCLOAK_ORIGIN] https://github.com`. The one inline script is allowed by a hash computed at build
(`csp-hashes.mjs`); `form-action` includes Keycloak because sign-out posts a form that redirects there, and GitHub because the GitHub App
is created with a form (ADR 0102).

## 4. Building

```bash
scripts/docker/build-images.sh                 # all modules found
scripts/docker/build-images.sh qopt-web        # one module
IMAGE_PREFIX=ghcr.io/akulebyakin/ scripts/docker/build-images.sh   # registry names
```

Tag: 12-character commit SHA (`-dirty` with uncommitted changes). By hand:

```bash
docker build -f docker/java-service.Dockerfile --target job --build-arg MODULE=qopt-migrate \
  --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-migrate:dev .
docker build -f docker/java-service.Dockerfile --build-arg MODULE=qopt-api \
  --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-api:dev .
docker build --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-web:dev qopt-web
```

Behind a TLS-intercepting proxy, pass the CA as a BuildKit secret and the proxy to Maven (`DOCKER_BUILD_ARGS` is split on spaces):

```bash
DOCKER_BUILD_ARGS="--network host --secret id=extra_ca,src=/path/to/ca.crt \
  --build-arg HTTPS_PROXY=$HTTPS_PROXY --build-arg NO_PROXY=$NO_PROXY \
  --build-arg MAVEN_OPTS=-Dhttps.proxyHost=127.0.0.1" scripts/docker/build-images.sh
```

Migration job against an empty database prepared with `docs/database/sql/01_roles.sql`:

```bash
docker run --rm --network <net> -e QOPT_DB_URL=jdbc:postgresql://<db-host>:5432/qopt \
  -e QOPT_DB_ADMIN_PASSWORD=... qopt-migrate:<sha>
```

## 5. Verification (2026-11-25, commit `b28bb8c`)

Docker 29.9.3, trivy 0.76.2.

| Check | Result |
|---|---|
| Build both images | exit 0; `qopt-migrate:b28bb8c20dad`, `qopt-web:b28bb8c20dad` |
| Unknown module (`build-images.sh qopt-api`, before it existed) | exit 2 with the list of modules found |
| Migration job on fresh `postgres:18.0` | 17 migrations applied, exit 0; second run "up to date", exit 0; wrong password exit 1 |
| Non-root | `qopt-migrate` 10001:10001; `qopt-web` 101:101 |
| Labels | title, source, full revision SHA |
| Health check of the `service` target (stand-in module) | healthy after about 8 s; a 404 path stays unhealthy |
| Web routes `/`, `/projects/1/problems` | 200 `text/html`, `no-cache`, all security headers |
| Web hashed asset / missing asset / `/api/v1/session` | 200 with immutable cache / 404 / 404, no long cache |
| Web `form-action` with `QOPT_KEYCLOAK_ORIGIN` | `form-action 'self' https://auth.example.org https://github.com`; container healthy |
| CSP in a browser (production image and the mock build in the same nginx, signed-in pages) | 0 violations |
| `trivy image --severity HIGH,CRITICAL` | 0 in both images; one MEDIUM each (zlib CVE-2026-4738, no fixed package in the base images yet) |

| Image | Size | `docker save \| gzip` | Base |
|---|---|---|---|
| `qopt-migrate` | 343 MB | 90.4 MB | `eclipse-temurin:25.0.5.1_2-jre-alpine` (315 MB of it) |
| `qopt-web` | 31.3 MB | 8.8 MB | `nginx:1.30.8-alpine-slim` |

Idle web container: 5.1 MiB. Java services: section 10.

## 6. Not done yet / limitations

- `qopt-worker` needs the Docker socket (ADR 0017), joined via `group_add` (`DOCKER_GID`).
- No multi-architecture build; base images pinned by tag, not digest; `spring-boot-jarmode-tools` stays in `lib/`.

## 7. Local stack (`docker-compose.yml`)

| Service | Image | Memory | Health check | Notes |
|---|---|---|---|---|
| `postgres` | `postgres:18.0` | 512 MB | `pg_isready` | roles and databases `qopt`, `keycloak` from `deploy/db-init/initdb/01_roles.sh` on an empty volume; `127.0.0.1:55433` |
| `qopt-migrate` | `qopt-migrate:<tag>` (`job`) | 384 MB | none (exits) | all services wait for `service_completed_successfully` |
| `kafka` | `apache/kafka:4.1.1` | 768 MB | `kafka-broker-api-versions.sh` | KRaft, one node, heap 256 MB, internal network only |
| `redis` | `redis:8.2.2-alpine` | 128 MB | `redis-cli ping` | password, no persistence, `maxmemory 96mb`, `volatile-lru` |
| `keycloak` | `keycloak/keycloak:26.8.2@sha256:7e66…` | 768 MB | `/health/ready` on 9000 | `start --import-realm` with `deploy/keycloak/realm-qopt.json`; `127.0.0.1:8180` |
| `qopt-api` | `qopt-api:<tag>` | 768 MB (512 MB until B17) | `:8081/actuator/health` | snapshot folder read-only |
| `qopt-ingest` | `qopt-ingest:<tag>` | 512 MB | `:8081/actuator/health` | |
| `qopt-worker` | `qopt-worker:<tag>` | 512 MB | `:8081/actuator/health` | Docker socket, `group_add: ${DOCKER_GID}`; snapshot folder read-only |
| `qopt-web` | `qopt-web:<tag>` | 64 MB | `/healthz` | `QOPT_KEYCLOAK_ORIGIN` = `KC_HOSTNAME` |
| `proxy` | `traefik:v3.6.2` | 256 MB (64 MB until B17) | `traefik healthcheck --ping` | stand-in for Coolify's Traefik on `127.0.0.1:8088`, same path rules |

- **Secrets**: every password is `${VAR:?}`; generate with `scripts/docker/generate-env.sh > .env.new && mv .env.new .env`.
- **Keycloak addresses**: `KC_HOSTNAME` is the browser address and issuer; with `KC_HOSTNAME_BACKCHANNEL_DYNAMIC`
  internal calls to `http://keycloak:8080` work while the issuer stays the browser address. So `qopt-api` uses no
  discovery ([`keycloak.md`](keycloak.md) §5).

  | Variable | Local | Production |
  |---|---|---|
  | `QOPT_OIDC_ISSUER_URI` | `http://localhost:8180/realms/qopt` | `https://${QOPT_KEYCLOAK_DOMAIN}/realms/qopt` |
  | `QOPT_KEYCLOAK_URL` | `http://keycloak:8080` | same |
  | `QOPT_API_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET`, `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD` | `.env` | Coolify |
  | `QOPT_PUBLIC_URL` | `http://localhost:8088` | `https://${QOPT_DOMAIN}` |
  | `QOPT_REDIS_HOST`, `QOPT_REDIS_PASSWORD` (port 6379) | `redis`, `.env` | same |
  | `QOPT_KAFKA_BOOTSTRAP_SERVERS` | `kafka:9092` | same |

- **Routing**: `/` → `qopt-web` (priority 1); `/api/v1/ingest` → `qopt-ingest` (100); `/api/`, `/oauth2/`, `/login/`,
  `/logout`, `/swagger-ui`, `/v3/api-docs`, `/api-docs/` → `qopt-api` (50).
- **Observability** (optional): `docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d`.
- **Project name** `qopt`: volumes `qopt_qopt-metadata`, `qopt_kafka-data`, `qopt_snapshot-uploads`.

## 8. Production stack (`deploy/compose.prod.yml`)

- Images `ghcr.io/akulebyakin/qopt-<module>:${IMAGE_TAG}`; no `build`, no published ports.
- Traefik with TLS on `${QOPT_DOMAIN}` (path rules of section 7), `${QOPT_KEYCLOAK_DOMAIN}`, `${QOPT_GRAFANA_DOMAIN}`;
  entry point `https`, resolver `letsencrypt`.
- Required: secrets of section 7, `IMAGE_TAG`, the three domains, `DOCKER_GID`, observability secrets; an empty
  environment fails `docker compose config`. Replay containers: 1 GB, 2 CPUs.

**Coolify 4.7.10 rules (first deployment, section 11.8):**

| Rule | Why |
|---|---|
| Every routed service has label `traefik.docker.network=${COOLIFY_RESOURCE_UUID}` | Coolify's proxy is only on that network; otherwise Traefik may route to an unreachable address |
| Base directory of the resource is `/deploy` | `include` paths are resolved relative to it |
| No `${VAR:?message}` in a volume source | Coolify refuses the file (`QOPT_SNAPSHOT_HOST_DIR` defaults to `/srv/qopt/snapshots`) |
| "Escape special characters in labels" off | escaping breaks `Host(...)` rules |
| Mount sources only inside `deploy/`, and directories, not single files | outside sources are not filled; a new single-file mount fails the copy after old containers are removed |

Hence `deploy/db-init/`: `initdb/` is mounted as `/docker-entrypoint-initdb.d`, `sql/01_roles.sql` (a copy of
`docs/database/sql/01_roles.sql`, checked by `scripts/checks/check-deploy-copies.sh` in every `ci` run) as `/qopt-sql`.

## 9. Smoke test (`scripts/docker/stack-smoke.sh`)

Starts the stack under its own project name and ports (18088-18090) with fresh secrets; `KEEP=1` keeps it.

| Check | Expected |
|---|---|
| Compose configurations | valid; production file refuses an empty environment |
| Containers | images present, `qopt-migrate` exit 0, others healthy |
| Keycloak issuer | same from host and from `qopt-api` |
| Routing | `/` → web, `/api/v1/projects` → api |
| Ingest | 401 without key, 202 with it; row stored; worker writes `analysis_run` after the Kafka event |
| Memory | `docker stats` after idle |

Run 2026-11-25 (images `9625df2`): all checks passed. Found: Traefik 3.5.3 could not talk to Docker 29.9.3; 3.6.2 works.

## 10. Idle memory per container (historical, 2026-11-25)

**Superseded** by B17 limits: current values in [`containers.md`](../containerization/containers.md) and
[`metrics.md`](../containerization/metrics.md). `docker stats` 120 s after the smoke test, 2026-11-25, cloud container.

| Container | Memory | Limit | Share |
|---|---|---|---|
| `keycloak` | 608 MiB | 768 MiB | 79.2% |
| `kafka` | 340.7 MiB | 768 MiB | 44.4% |
| `qopt-api` | 251.8 MiB | 512 MiB | 49.2% |
| `qopt-ingest` | 249.8 MiB | 512 MiB | 48.8% |
| `qopt-worker` | 188.6 MiB | 512 MiB | 36.8% |
| `postgres` | 129.1 MiB | 512 MiB | 25.2% |
| `proxy` (local only) | 18.1 MiB | 64 MiB | 28.3% |
| `qopt-web` | 5.1 MiB | 64 MiB | 8.0% |
| `redis` | 3.7 MiB | 128 MiB | 2.9% |
| **Total** | **1,794.9 MiB** | 4,608 MiB | |

Idle total ~1.8 GB (estimate in `architecture.md` §12: 3.5 GB). Under load 512 MB did not hold for `qopt-api` (B17,
[`load`](../testing/load/README.md)): now heap 50 %, `qopt-api` 768 MB, local proxy 256 MB.

## 11. Continuous deployment and runbook (step B16)

ADR 0025, gates ADR 0024. Since 2026-12-07 every green push to `main` deploys (`deploy.yml` 47778424212, §11.8).

### 11.0 Pipeline

| File | Purpose |
|---|---|
| `.github/workflows/deploy.yml` | After a successful `ci` run of a push to `main`: decide whether a deployment is needed, build and push five images, set `IMAGE_TAG` in Coolify, deploy, smoke check |
| `scripts/deploy/deployment-needed.sh` | `deploy=false` when only documentation (`docs/`, root Markdown files) changed since the last deployment that succeeded (ADR 0049) |
| `.github/workflows/rollback.yml` | Manual (input `sha`): deploy the images of an earlier commit of `main` |
| `scripts/deploy/coolify-deploy.sh` | Sets `IMAGE_TAG`, starts the deployment via the Coolify API, waits for its end state |
| `scripts/deploy/smoke-check.sh` | `/` 200 `text/html`; `/api/v1/projects` 401 `application/problem+json` |

```mermaid
flowchart LR
    push["push to main"] --> ci["workflow ci: every job is a gate"]
    ci -->|"conclusion success"| img["deploy.yml / images: build-images.sh, push SHA + main tags to ghcr.io"]
    ci -->|"failure or cancelled"| stop["no deployment"]
    img --> cfg{"Coolify secrets and PUBLIC_HOST set?"}
    cfg -->|no| notice["notice: deployment skipped"]
    cfg -->|yes| env["PATCH envs: IMAGE_TAG = SHA"]
    env --> dep["POST /deploy, poll GET /deployments/uuid"]
    dep --> smoke["smoke check https://PUBLIC_HOST"]
```

| Aspect | Rule |
|---|---|
| Gates | `workflow_run` of `ci`, push to `main`, conclusion `success`: every job on such a push is a gate (`java` with Sonar, `web`, `api-docs`, `system`, `observability`, `secret-scan`, `database-scripts`, `libraries-jdk17`); nightly jobs do not stop a deployment; no `continue-on-error` since PR #252 |
| Docs-only change | not deployed (ADR 0049): a deployment recreates every container (~3 min) and signs users out (sessions in Redis without persistence) |
| Images | all five or none; tags: 12-char SHA and `main`; workflow token with `packages: write` |
| Coolify API | bearer token; `PATCH /api/v1/applications/{uuid}/envs` `IMAGE_TAG`; `POST /api/v1/deploy?uuid=`; poll `GET /api/v1/deployments/{uuid}` |
| Smoke check | up to 300 s: `/` HTML and `/api/v1/projects` 401 Problem Details (Actuator is not public) |
| Concurrency | `deploy.yml` and `rollback.yml` share group `production` |
| Not configured | without `COOLIFY_*` or `PUBLIC_HOST`: "Deployment skipped", images still pushed |

### 11.1 Owner's one-time tasks

Owner's accounts needed. Secrets: `openssl rand -hex 32`, kept only in Coolify or a password manager.

1. **GitHub Actions** enabled for the repository.
2. **Domain**: `A` records for `<domain>`, `auth.<domain>`, `grafana.<domain>` (or `sslip.io`); Traefik gets certificates.
3. **GHCR read access**: a `read:packages` PAT on the VM, or public packages (current state, no secrets in them).
4. **Telegram bot**: `@BotFather` → `/newbot`; `chat.id` from `getUpdates`; token alone in a file readable by uid
   65534; set `TELEGRAM_BOT_TOKEN_FILE`, `TELEGRAM_CHAT_ID`.
5. **NVD API key** as GitHub secret `NVD_API_KEY`.
6. **Coolify resource**: Docker Compose from `deploy/compose.prod.yml`, Git auto-deploy off; create `IMAGE_TAG` once
   with a pushed SHA tag; set the domains; note the UUID and kind.
7. **Coolify API token** that can deploy and write variables.
8. **GitHub settings** (Settings, Secrets and variables, Actions):

   | Kind | Name | Value |
   |---|---|---|
   | secret | `COOLIFY_URL` | Coolify base URL, e.g. `https://coolify.<domain>` (without `/api/v1`) |
   | secret | `COOLIFY_TOKEN` | token of step 7 |
   | secret | `COOLIFY_RESOURCE_UUID` | UUID of step 6 |
   | variable | `PUBLIC_HOST` | platform host, e.g. `qopt.<domain>` (no scheme) |
   | variable | `COOLIFY_RESOURCE_KIND` | optional: `applications` (default) or `services` |
   | secret | `CF_ACCESS_CLIENT_ID`, `CF_ACCESS_CLIENT_SECRET` | only when Coolify is behind Cloudflare Access: a service token allowed by a Service Auth policy of the Access application; `coolify-deploy.sh` sends both as headers |
   | secret | `NVD_API_KEY` | key of step 5 |

9. **Secrets in Coolify**: every `${VAR:?}` in `deploy/compose.prod.yml` (authoritative). Currently:

   | Group | Names |
   |---|---|
   | Database roles | `QOPT_DB_SUPERUSER_PASSWORD` (first initialisation only), `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_REPORT_PASSWORD`, `QOPT_DB_API_PASSWORD`, `QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`, `QOPT_DB_KEYCLOAK_PASSWORD`, `POSTGRES_EXPORTER_PASSWORD` |
   | Keycloak (`keycloak.md` section 4) | `KC_DB_PASSWORD`, `KC_HOSTNAME`, `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD`, `QOPT_API_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET`, `QOPT_SCRIPTS_CLIENT_SECRET`, `QOPT_API_REDIRECT_URI`, `QOPT_API_POST_LOGOUT_REDIRECT_URI`, `GRAFANA_CLIENT_SECRET` / `GRAFANA_OAUTH_CLIENT_SECRET` (same value), `GRAFANA_REDIRECT_URI`, `GRAFANA_POST_LOGOUT_REDIRECT_URI` |
   | `qopt-api` | `QOPT_OIDC_ISSUER_URI` (`https://auth.<domain>/realms/qopt`), `QOPT_KEYCLOAK_URL`, `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD` (11.3), `QOPT_SCRIPTS_ACCOUNT_EMAIL` (optional), `QOPT_REDIS_PASSWORD` |
   | `qopt-web` | `QOPT_KEYCLOAK_ORIGIN` (`https://auth.<domain>`) |
   | Observability | `TELEGRAM_CHAT_ID`, `TELEGRAM_BOT_TOKEN_FILE`, `GRAFANA_ADMIN_PASSWORD`, `GRAFANA_ROOT_URL` |
   | Optional | `QOPT_ASSISTANT_*` (chat assistant; list in `docs/ai-assistant/deployment.md`) |
   | Pipeline | `IMAGE_TAG` (set by `deploy.yml`) |

   `QOPT_COOKIE_SECURE` stays `true`.

### 11.2 First start

1. Finish 11.1 and merge to `main`. Before the Coolify secrets exist, `deploy.yml` only pushes images and writes
   "Deployment skipped"; take the SHA tag from its summary for `IMAGE_TAG` (11.1 step 6).
2. First deployment by hand in Coolify (Deploy) to watch the logs: PostgreSQL creates the roles on the empty volume;
   `qopt-migrate` applies the migrations and exits 0; Keycloak imports realm `qopt` once (`IGNORE_EXISTING`);
   `qopt-api` creates the first administrator (11.3); all services become healthy.
3. Check: `https://<PUBLIC_HOST>/` shows sign-in; sign-in via `https://auth.<domain>` works;
   `scripts/deploy/smoke-check.sh` with `PUBLIC_HOST` passes.
4. Ingest over the internet: run the pinned PetClinic of `bench/petclinic` with the starter pointed at
   `https://<PUBLIC_HOST>/api/v1/ingest` and the demo project's key (no test data in production, ADR 0025).
5. From then on every green push to `main` deploys. To show that a failing gate blocks deployment (B16 acceptance),
   a commit that fails a `ci` job leaves `deploy.yml` "skipped".
6. Coolify states seen: `in_progress`, then `finished` or `failed`.

### 11.3 First administrator

- **Platform.** Before the first start set `QOPT_ADMIN_USER` (e-mail) and `QOPT_ADMIN_PASSWORD` (temporary, at least
  7 characters with a Latin letter and a symbol, not the user name). When no active `ADMINISTRATOR` exists, `qopt-api` creates the Keycloak user via
  client `qopt-api-admin` and the platform account (`AdminBootstrap`). Sign in once and set a new password, then
  delete `QOPT_ADMIN_PASSWORD` from Coolify.
- **Keycloak `master`.** `KC_BOOTSTRAP_ADMIN_USERNAME` / `_PASSWORD` create a temporary admin. Sign in to
  `https://auth.<domain>/admin/`, create a permanent admin in `master` (role `admin`, strong password, optional 2FA),
  sign in as it, delete the temporary one, remove `KC_BOOTSTRAP_ADMIN_PASSWORD` from Coolify (`keycloak.md` section 8).

### 11.4 Copying a snapshot

The platform never connects to a target database (ADR 0005). Up to 2 GB a DBA or an administrator uploads the dump in
the UI (SCR-12, ADR 0078; volume `snapshot-uploads`, refused when less than 10 GB would stay free). A larger one is
copied to the VM:

```bash
# on a machine with access to the target database (read-only role)
pg_dump -Fc -d "<target connection>" -f petclinic-2026-11-25.dump
scp petclinic-2026-11-25.dump <vm>:/tmp/
# on the VM: into the snapshot folder that deploy/compose.prod.yml mounts read-only into qopt-api and qopt-worker
sudo install -m 0444 /tmp/petclinic-2026-11-25.dump <snapshot folder>/
```

The file must be readable by uid 10001 (`0444` is enough). Then press "Add" next to it in the UI (SCR-12).

### 11.5 Backup with `pg_dump`

Manual (the VM is a single point of failure, ADR 0025): before every deployment with a migration, and regularly.

```bash
pg=$(docker ps --format '{{.Names}}' | grep -m1 postgres)     # Coolify adds the resource UUID to container names
stamp=$(date -u +%Y%m%dT%H%M%SZ)
docker exec "$pg" pg_dump -U app_admin -d qopt -Fc > "qopt-$stamp.dump"
docker exec "$pg" pg_dump -U keycloak -d keycloak -Fc > "keycloak-$stamp.dump"
```

Copy the files off the VM. Restore after `01_roles.sql`: `pg_restore -U app_admin -d qopt --no-owner --role=app_admin <file>` (not yet tried on the VM).

### 11.6 Notes for the first runs
Without a deployment UUID (kind `services`) the script relies on the smoke check. Raise `SMOKE_TIMEOUT` if the 90 s
start period of the Java services is not enough.

### 11.7 Rollback

1. Pick the commit whose images should run (the summary of an earlier `deploy.yml` run shows the tag).
2. GitHub: Actions → `rollback` → Run workflow, input `sha` (7-40 hex characters of a commit on `main`). It checks
   the commit is on `main` and all five images exist, sets `IMAGE_TAG`, deploys and runs the smoke check. Nothing is
   built.
3. The database is not rolled back: migrations only go forward. Flyway's default `ignoreMigrationPatterns=*:future`
   lets the older `qopt-migrate` start, but older services may not match the newer schema (`ddl-auto=validate` stops
   `qopt-api`). If a migration in between is not backward compatible, restore the 11.5 backup taken before it.
4. Emergency without GitHub Actions: set `IMAGE_TAG` to the earlier tag in Coolify and press Deploy.

### 11.8 First deployment (2026-12-07)

By hand through the Coolify API and SSH. Images `4690cdc5acda` (`deploy.yml` 47731917224, after green `ci` 47728993333).

| Item | Value |
|---|---|
| VM | `diploma-prod-1`, Hetzner cx33 (4 vCPU, 8 GB, 80 GB), Ubuntu 24.04, Docker 29.10.1; firewall: 80 and 443 open, 22 only from the Coolify host |
| Coolify | 4.7.10 on another VM, behind Cloudflare Access; project `qopt`, environment `production`, Docker Compose application `qopt-platform`, base directory `/deploy`, file `/compose.prod.yml`, Git auto-deployment off |
| Hosts | `qopt.kulebiakin.com`, `qopt-auth.kulebiakin.com`, `qopt-grafana.kulebiakin.com`: `A` records to the VM, not proxied by Cloudflare, so that Traefik obtains the Let's Encrypt certificates by the HTTP challenge |
| Registry | the five `qopt-*` packages in `ghcr.io` are public; the VM pulls without a login |
| On the VM | `DOCKER_GID=988`; `/srv/qopt/snapshots` (empty); `/srv/qopt/secrets/telegram-bot-token` with a placeholder; the two role files of section 8 |
| Secrets | 16 generated values, stored only in Coolify |

Result: `finished`; 27 migrations applied; 15 containers healthy; first administrator created; sign-in redirects to Keycloak; ingest without key 401; Grafana `/login` 200.

Idle memory 6 minutes after start (one `docker stats` reading):

| Container | Memory | Limit |
|---|---|---|
| `keycloak` | 565.7 MiB | 768 MiB |
| `kafka` | 431.6 MiB | 768 MiB |
| `qopt-api` | 412.7 MiB | 768 MiB |
| `qopt-ingest` | 242.7 MiB | 512 MiB |
| `qopt-worker` | 209.5 MiB | 512 MiB |
| `postgres` | 124.4 MiB | 512 MiB |
| `grafana` | 99.8 MiB | 192 MiB |
| `loki` | 59.4 MiB | 256 MiB |
| `alloy` | 58.6 MiB | 128 MiB |
| `prometheus` | 33.0 MiB | 256 MiB |
| `alertmanager` | 16.9 MiB | 64 MiB |
| `postgres-exporter` | 7.9 MiB | 32 MiB |
| `qopt-web` | 4.9 MiB | 64 MiB |
| `redis` | 4.4 MiB | 128 MiB |

The VM used 3,066 MiB of 7,751 MiB in total (with Coolify's proxy and sentinel).

Events the same day:

| Run | What happened | Consequence |
|---|---|---|
| `deploy.yml` 47737442251 (`c110024`) | `finished`, but `/api/**` and Keycloak timed out ~15 min: Traefik picked an address on a network it is not on | label `traefik.docker.network` (section 8) |
| `deploy.yml` 47778424212 (`26f8d3b`) | first fully green pipeline run: images 68 s, `finished` after ~3 min, smoke check passed; 404 for ~30 s between `finished` and routing | smoke check's wait covers the gap |
| `deploy.yml` 47827432319 (`ab2415e`) | Coolify removed old containers, then failed to copy single-file mounts; 503 for 9 min | restored by pinning `b49f7d8` and the previous `IMAGE_TAG`; rule: mount directories only; no automatic rollback exists |

Open: owner's first sign-in and Keycloak `master` admin (11.3); real Telegram token (placeholder now); PetClinic
ingest over the internet, a database copy, a backup (11.2-11.5); first initialisation from `deploy/db-init/`; remove
the hand-made copies in `/data/coolify/applications/{docker,docs}`; automatic rollback on a failed deployment.

#### Release 0.10.0 (2026-12-26)

| Step | Result |
|---|---|
| Images `2d52e5755cd8` (`deploy.yml` 51882281892), migrations V34-V39 | smoke check passed |
| Coolify commit moved from `b49f7d8` to `2d52e57` (first deployment with the directory mounts) | `finished` in 2 min; `/api/**` answered 503 for ~40 s more; site, API, Keycloak and Grafana checked |
| Backup before it (11.5) | none; checked instead: the previous version's integration tests pass on the new schema, the migrations leave demo data unchanged |

Coolify stays pinned to `2d52e57`: a later change in `deploy/` needs a new commit there. Way back: commit `b49f7d8`
with the same `IMAGE_TAG`; uploads of database copies are off then.

### 11.9 PetClinic on the server (2026-12-28)
Spring PetClinic from [`petclinic-qopt-demo`](https://github.com/akulebyakin/petclinic-qopt-demo) with the collector, its own
PostgreSQL and a small client feed the project `petclinic-live` ([`docs/realtime/`](../realtime/README.md) §7). At most 832 MB,
256 MB more while the migrations run. The platform does not depend on it.

| | |
|---|---|
| Address | <https://petclinic.kulebiakin.com>, name `andrei`; Traefik asks for the password (basic authentication). DNS: `A` record, DNS only |
| Coolify | application `qopt-live-demo` beside `qopt-platform`: build pack Docker Compose, base directory `/`, file `/compose.server.yml`, latest commit of `main` |
| Setting | "Escape special characters in labels" off; with it the address answers `503` |
| Variables | `QOPT_URL`, `LIVE_DEMO_PROJECT_KEY` (access key of the project), `LIVE_DEMO_DB_PASSWORD` (random), `PETCLINIC_DOMAIN`, `PETCLINIC_PASSWORD` (to look it up; nothing reads it), `PETCLINIC_BASIC_AUTH` (`name:{SHA}hash` of it) |
| New password | change `PETCLINIC_PASSWORD` and `PETCLINIC_BASIC_AUTH`, deploy |
| Update | merge into `main`: the Coolify service `petclinic-autodeploy` looks at the branch every 15 s and starts the deployment; a changed table is a new Flyway file in `demo/migrations` |
| Who may merge | the owner only (ruleset `main only by owner`), because a merge runs code on the server |
| Time | 1 min 27 s from the merge to the new version, 32 s of them without an answer (measured without a change of the Java code) |
| Automatic deployment off | stop `petclinic-autodeploy` in Coolify; its token can only start deployments |
| New key | create it on the project's Connection page, change the variable, deploy; without a valid key the collector logs refused batches |
| Undo | stop `petclinic-autodeploy`, then `qopt-live-demo` |

Until 2026-12-28 it was the unchanged PetClinic of `deploy/live-demo/` (last in commit `860b756`); its volume
`petclinic-data` is still on the server.

Coolify's own webhook is not used: Cloudflare Access stands in front of Coolify and turns GitHub away. The service reads
the public repository without signing in; a private one needs a key for it and for the build.
Testers clone the branch `usability-test`, which keeps every planted problem.

The generator of synthetic batches (container `qopt-live-demo`, 2026-12-08) was stopped and its folder
`/srv/qopt/live-demo` deleted on 2026-12-27. `scripts/demo/live-demo-server.sh` can start it again; its data are random.

### 11.10 Demo account and data (2026-12-07)
Account `demo@qopt.kulebiakin.com` (DEVELOPER, TECH_LEAD, DBA) with the synthetic set `20_test_data.sql` loaded as `app_admin`. Use, limits and the date-refresh script: [`docs/demo-account.md`](../demo-account.md). A dump from before the load is in `/srv/qopt/backups/`.
