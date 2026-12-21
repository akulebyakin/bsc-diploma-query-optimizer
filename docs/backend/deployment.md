# Deployment (step B13 images and stack, step B16 continuous deployment)

Level: System. Decisions: [ADR 0025](../decisions/0025-deployment-on-hetzner-with-coolify.md) (images, registry,
Coolify), [ADR 0017](../decisions/0017-three-services-and-a-migration-job.md) (services and the migration job).
Architecture: `architecture.md` section 12. Plan: `implementation-plan.md`, step B13.

Sections 1-6: images (B13). Sections 7-10: compose stacks, smoke test, idle memory (B13). Section 11: continuous
deployment and runbook (B16).

## 1. Files

| File | Purpose |
|---|---|
| `docker/java-service.Dockerfile` | One Dockerfile for every Spring Boot module (build argument `MODULE`) |
| `.dockerignore` | Context of the Java images: `pom.xml`, Maven wrapper, module folders |
| `qopt-web/Dockerfile`, `qopt-web/.dockerignore` | Production build of the SPA served by nginx |
| `qopt-web/nginx.conf` | SPA fallback, cache rules, `/healthz`, 404 for unrouted `/api/` |
| `qopt-web/nginx/security-headers.conf` | Security headers, CSP with a placeholder for the inline-script hash |
| `qopt-web/nginx/csp.conf.template` | Rendered at start-up: adds `QOPT_KEYCLOAK_ORIGIN` to `form-action` |
| `qopt-web/scripts/csp-hashes.mjs` | Hashes the inline scripts of the built `index.html`; fails on inline styles or event handlers |
| `scripts/docker/build-images.sh` | Builds the images of existing modules, tagged `qopt-<module>:<git sha>` |

## 2. Java image (`docker/java-service.Dockerfile`)

- **Build stage** `eclipse-temurin:25.0.5.1_2-jdk`: `./mvnw -pl $MODULE -am -DskipTests package` with a BuildKit
  cache on `/root/.m2` (tests run in CI).
- **Jar**: `qopt-migrate` writes its executable jar with classifier `exec`; the Dockerfile takes `*-exec.jar` or else
  the single repackaged jar, and fails unless it finds exactly one.
- **Layers**: `java -Djarmode=tools -jar app.jar extract --layers`; a code change replaces only the application layer
  (57 kB for `qopt-migrate`, against 15.2 MB of dependencies).
- **Runtime stage** `eclipse-temurin:25.0.5.1_2-jre-alpine` (Alpine 3.24.4) with `apk upgrade` of the Alpine packages
  (since 2026-12-03, Trivy fix; `docs/containerization/images.md`): user `qopt` (uid/gid 10001), no login
  shell, no home; `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50.0 -XX:+ExitOnOutOfMemoryError"` (75 % until B17, see
  section 10), so the heap follows the container limit; entry point `java -jar /app/app.jar`.
- **Targets**: `service` (default) has a `HEALTHCHECK` with `wget` on
  `http://127.0.0.1:${MANAGEMENT_PORT}${HEALTHCHECK_PATH}` (defaults `8081`, `/actuator/health`; interval 15 s, start
  period 90 s) and exposes 8080 and the management port. `job` (for `qopt-migrate`) has `HEALTHCHECK NONE`.
- **Labels**: `org.opencontainers.image.title`, `.source`, `.revision` (full commit SHA from `REVISION`).

## 3. Web image (`qopt-web/Dockerfile`)

- **Build stage** `node:22.23.5-alpine`: `npm ci`, `npm run build` with `VITE_API_MOCK=false` and
  `VITE_API_BASE_URL=/api/v1` (also set as `ENV`, so no local file can turn the mock on). Source maps and
  `mockServiceWorker.js` are deleted from `dist`.
- **Runtime stage** `nginx:1.30.8-alpine-slim`, uid 101 on port 8080, set up like `nginxinc/nginx-unprivileged`. That
  image was the planned base, but its newest tag on 2026-11-25 (`1.30.6-alpine-slim`) had 9 HIGH/CRITICAL findings
  that 1.30.8 fixes; switch back when it catches up.
- **Routing**: `/assets/*` with `Cache-Control: public, max-age=31536000, immutable` (only for 2xx/3xx, so a 404 is
  not cached); everything else `no-cache`; existing files are served, other paths fall back to `index.html`; `/api/`
  answers 404 instead of HTML when the proxy did not route it; `/healthz` for the health check.
- **Security headers**: `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
  `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy` (camera, geolocation, payment, USB off;
  microphone for this origin only, for dictation in the assistant, ADR 0053), `Cross-Origin-Opener-Policy` and
  `Cross-Origin-Resource-Policy: same-origin`, `Strict-Transport-Security` (the same value as the API; Traefik adds
  none); `server_tokens off`.
- **Content security policy**:
  `default-src 'self'; script-src 'self' 'sha256-…'; style-src 'self'; img-src 'self'; font-src 'self';
  connect-src 'self'; worker-src 'self'; manifest-src 'self'; object-src 'none'; base-uri 'self';
  frame-ancestors 'none'; form-action 'self' [QOPT_KEYCLOAK_ORIGIN]`.
  The only inline script (applies display settings before the first paint) is allowed by its SHA-256 hash, computed
  from the built file at image build, so the policy cannot go stale. Fonts, icons and styles are same-origin files.
  `form-action` includes Keycloak because sign-out is a form `POST /logout` that redirects to Keycloak; set
  `QOPT_KEYCLOAK_ORIGIN` (e.g. `https://auth.example.org`).

## 4. Building

```bash
scripts/docker/build-images.sh                 # all modules found
scripts/docker/build-images.sh qopt-web        # one module
IMAGE_PREFIX=ghcr.io/akulebyakin/ scripts/docker/build-images.sh   # registry names
```

The script builds `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate` (when listed in the root `pom.xml`) and
`qopt-web` (when its Dockerfile exists). Tag: 12-character commit SHA, plus `-dirty` for uncommitted changes. By hand:

```bash
docker build -f docker/java-service.Dockerfile --target job --build-arg MODULE=qopt-migrate \
  --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-migrate:dev .
docker build -f docker/java-service.Dockerfile --build-arg MODULE=qopt-api \
  --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-api:dev .
docker build --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-web:dev qopt-web
```

Behind a TLS-intercepting proxy, pass the proxy CA as a BuildKit secret (never stored in a layer) and the proxy to
Maven. `DOCKER_BUILD_ARGS` is split on spaces, so no argument may contain one (and `MAVEN_OPTS` can carry only one
property; for more, call `docker build` directly):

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

Docker 29.9.3, trivy 0.76.2 (DB of 2026-11-25), Chromium from Playwright.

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
| Web `form-action` with `QOPT_KEYCLOAK_ORIGIN` | `form-action 'self' https://auth.example.org`; container healthy |
| CSP in a browser (production image and the mock build in the same nginx, signed-in pages) | 0 violations |
| `trivy image --severity HIGH,CRITICAL` | 0 in both images; one MEDIUM each (zlib CVE-2026-4738, no fixed package in the base images yet) |

| Image | Size | `docker save \| gzip` | Base |
|---|---|---|---|
| `qopt-migrate` | 343 MB | 90.4 MB | `eclipse-temurin:25.0.5.1_2-jre-alpine` (315 MB of it) |
| `qopt-web` | 31.3 MB | 8.8 MB | `nginx:1.30.8-alpine-slim` |

Idle web container: 5.1 MiB. Java services: section 10.

## 6. Not done yet / limitations

- `qopt-worker` needs the Docker socket (ADR 0017); as uid 10001 it gets the socket's group via `group_add`
  (`DOCKER_GID`, section 7).
- `spring-boot-jarmode-tools` stays in `lib/` (removing it needs a `pom.xml` change).
- No multi-architecture build; base images pinned by tag, not by digest. Registry push: section 11.
- Not checked in the stack: a restore or replay started by `qopt-worker` through the socket; Testcontainers then
  reaches the copy through the Docker host's gateway address.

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

- **Secrets**: every password is `${VAR:?}`, so compose names a missing one. Generate all with
  `scripts/docker/generate-env.sh > .env.new && mv .env.new .env`. The Grafana client secret is
  `GRAFANA_OAUTH_CLIENT_SECRET` for both Keycloak and Grafana; the Keycloak database password is
  `QOPT_DB_KEYCLOAK_PASSWORD` (`deploy/keycloak/compose.keycloak.yml` keeps `KC_DB_PASSWORD`).
- **Keycloak addresses**: `KC_HOSTNAME` (default `http://localhost:8180`) is the browser address and the issuer.
  With `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`, calls to `http://keycloak:8080` from inside the network get endpoints
  on that address while the issuer stays the browser address. So `qopt-api` uses no OpenID discovery: browser
  endpoints on the issuer, token/JWK/user-info calls on the internal URL, issuer checked against the browser address
  (`docs/backend/keycloak.md` section 5). Realm redirect URIs come from `QOPT_PUBLIC_URL`.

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
- **Observability** (optional): `docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d`
  includes `deploy/compose.observability.yml` (B14) with variables from the same `.env`. Checked with
  `docker compose config` only in this step (needs the `qopt_monitor` role of B14b and a Telegram token file).
- **Project name** `qopt`: volumes `qopt_qopt-metadata`, `qopt_kafka-data`.

## 8. Production stack (`deploy/compose.prod.yml`)

- Images `ghcr.io/akulebyakin/qopt-<module>:${IMAGE_TAG}`; no `build`, no published ports.
- Traefik labels on host `${QOPT_DOMAIN}` with TLS and the path rules of section 7; Keycloak on
  `${QOPT_KEYCLOAK_DOMAIN}`; Grafana on `${QOPT_GRAFANA_DOMAIN}` (port 3000, via
  `deploy/compose.observability.prod.yml`: root URL, secure cookies, Keycloak-only sign-in). Entry point and resolver
  default to `https` and `letsencrypt` (`TRAEFIK_ENTRYPOINT`, `TRAEFIK_CERTRESOLVER`).
- Required: every secret of section 7 plus `IMAGE_TAG`, `QOPT_DOMAIN`, `QOPT_KEYCLOAK_DOMAIN`, `QOPT_GRAFANA_DOMAIN`,
  `DOCKER_GID` and the observability secrets (`QOPT_SNAPSHOT_HOST_DIR` is optional, default `/srv/qopt/snapshots`); `docker compose config` with an empty
  environment fails (checked by the smoke test).
- Keycloak's admin console and master realm (`/admin`, `/realms/master`) answer only addresses in
  `QOPT_KEYCLOAK_ADMIN_ALLOW` (CIDRs, comma-separated; default `127.0.0.1/32` = nobody from outside). To open it for
  a while, set the own IP (`x.x.x.x/32`) in Coolify and redeploy. The platform uses the internal address.
- Memory limits as in section 7; replay containers 1 GB and 2 CPUs.
- **Checked against Coolify 4.7.10 on the first deployment (2026-12-07, section 11.8).** Entry point `https` and
  resolver `letsencrypt` match the defaults. Coolify adds its own network (named after the resource UUID) to every
  service, also those of the included files, and connects its proxy to it. The proxy is on no other network of
  the stack, so every routed service carries the label `traefik.docker.network` with that network
  (`${COOLIFY_RESOURCE_UUID}`); without it Traefik may route to an address it cannot reach (section 11.8). `include` with a list of files works only
  when the base directory of the resource is `/deploy`: Coolify reads the included files relative to the base
  directory, not to the compose file. Bind mounts inside `deploy/` are served from
  `/data/coolify/applications/<uuid>/` (setting "Preserve Repository During Deployment"). Limits found:
  - a volume source must not use `${VAR:?message}` (Coolify refuses the file), so `QOPT_SNAPSHOT_HOST_DIR` has the
    default `/srv/qopt/snapshots` and is no longer required;
  - Coolify escapes `${...}` in labels by default, which breaks the `Host(...)` rules; "Escape special characters in
    labels" is off on the resource;
  - a mount whose source is outside `deploy/` resolves to a path next to the resource directory
    (`/data/coolify/applications/docker/...`, `/data/coolify/applications/docs/...`), which Coolify does not fill.
    The first deployment had two such mounts and both files were copied to the server by hand;
  - for a bind mount whose source does not exist on the server yet, Coolify creates a directory of that name before
    it copies `deploy/`. A single-file mount added to the compose file later therefore makes the copy fail
    (`cannot overwrite directory ... with non-directory`), after the old containers are already removed (incident in
    section 11.8). The file mounts that existed when the resource was created are not affected. Rule: a mount added
    to `deploy/compose.prod.yml` has a directory as its source, not a single file.
  Because of the last two points the bootstrap files are in `deploy/db-init/`: `initdb/01_roles.sh` is mounted as
  the directory `/docker-entrypoint-initdb.d`, and `sql/01_roles.sql`, a copy of the reference script
  `docs/database/sql/01_roles.sql`, as the directory `/qopt-sql` (two directories, because PostgreSQL would run a
  `.sql` file in `initdb/` by itself, without the password variables). `scripts/checks/check-deploy-copies.sh`
  (first step of the `ci` job `changes`, every run) fails when the copy differs from the reference script. The local
  stack (`docker-compose.yml`) mounts the script and the reference file themselves. PostgreSQL reads both only when
  it initialises an empty volume, so the change does not touch a running database.

## 9. Smoke test (`scripts/docker/stack-smoke.sh`)

Starts `docker-compose.yml` under its own project name and ports (18088 proxy, 18089 Keycloak, 18090 PostgreSQL) with
fresh secrets, so a running development stack is untouched. Checks:
- the three compose configurations, and that the production file refuses an empty environment;
- all images present, `qopt-migrate` exited 0, every other service healthy;
- Keycloak's issuer from the host and from inside `qopt-api`;
- routing: `/` and a client route to `qopt-web`, `/api/v1/projects` to `qopt-api`;
- ingest: a project inserted as `qopt_api`; `POST /api/v1/ingest/batches` answers 401 without the key, 202 with it;
  the batch row exists; `qopt-worker` writes an `analysis_run` after the Kafka event `qopt.ingest.batch-received`;
- `docker stats --no-stream` after an idle period, then `docker compose down -v` (`KEEP=1` keeps the stack).

Run on 2026-11-25 (compose files `c1045da`, images `9625df2`):
`QOPT_IMAGE_TAG=9625df254bd4 IDLE_SECONDS=120 scripts/docker/stack-smoke.sh` → "all checks passed", exit 0; 21
migrations applied. Found on the way: Traefik 3.5.3 could not talk to Docker 29.9.3 (API 1.24 too old), so every
route was 404; 3.6.2 works.

## 10. Idle memory per container (historical, 2026-11-25)

**Superseded.** This table records the limits of 2026-11-25 (512 MB `qopt-api`, 64 MB proxy), which B17 raised. Current
limits (memory and CPU): [`docs/containerization/containers.md`](../containerization/containers.md); current
measurements: [`docs/containerization/metrics.md`](../containerization/metrics.md).

`docker stats --no-stream` 120 s after the smoke test's last request, 2026-11-25, in the cloud build container
(Docker 29.9.3, cgroup v1), not the Hetzner VM; values there may differ. Limits as at that time.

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

Two earlier runs the same morning gave similar values (Kafka up to 424 MiB while still busy). The idle total of
about 1.8 GB is below the estimate of `architecture.md` section 12 for the same containers (3.5 GB; observability,
Coolify and replay containers not included). Keycloak is closest to its limit (79 % idle).

**Under load (B17, `docs/testing/load/README.md`):** 512 MB did not hold for `qopt-api`: the kernel killed it three
times in 2.5 minutes at 20 concurrent clients (metaspace about 162 MiB, non-heap and native about 300 MiB or more).
Since then the heap is 50 % of the limit, `qopt-api` has 768 MB and the local proxy 256 MB.

## 11. Continuous deployment and runbook (step B16)

Decision: [ADR 0025](../decisions/0025-deployment-on-hetzner-with-coolify.md); gates:
[ADR 0024](../decisions/0024-quality-gates-and-dependency-scanning.md). Status on 2026-12-07: first deployment done by hand through the Coolify API, then a green pipeline run from the merge
to the smoke check (`deploy.yml` 47778424212, section 11.8). Status on 2026-11-25: workflows written and
pass actionlint; not run on GitHub and nothing deployed yet (the owner's tasks in 11.1 come first).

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

- **Gates.** `deploy.yml` runs on `workflow_run` of `ci` only for a push to `main` of this repository with conclusion
  `success`, so every `ci` job that runs on such a push is a gate: `java` (with the SonarQube step), `web`,
  `api-docs`, `system`, `observability`, `secret-scan`, `database-scripts`, and `libraries-jdk17` when a Java 17
  library or build file changed. A skipped job counts as passed. `mutation`, `dependency-scan` and `image-scan` run
  nightly only and do not stop a deployment. Since PR #252 none of these gates runs with `continue-on-error`
  (status on 2026-12-03: [`docs/cicd/README.md`](../cicd/README.md)). A `workflow_run` trigger is read from the
  default branch.
- **Documentation alone is not deployed** (ADR 0049, since 2026-12-08). The job `changes` compares the commit with the
  one of the last successful deployment; when only files under `docs/` or Markdown files of the repository root
  changed, `images` and `deploy` are skipped and the run is green. Reason: a deployment recreates every container
  (about 3 minutes without service) and signs every user out, because Redis holds the sessions without persistence.
  The diagram below shows the path of a commit that is deployed.
- **Images.** `build-images.sh` for all five modules with `IMAGE_PREFIX=ghcr.io/<owner>/` (stops if one is missing,
  so no partial set is pushed); tags: 12-character SHA and `main`; digests in the job summary; login with the
  workflow token (`packages: write`).
- **Deployment.** Coolify's stack refers to `ghcr.io/<owner>/qopt-<module>:${IMAGE_TAG}`; the script sets `IMAGE_TAG`
  and starts a deployment; Coolify pulls and recreates the containers.
- **Coolify API** (OpenAPI file of Coolify 4, `https://github.com/coollabsio/coolify/blob/v4.x/openapi.yaml`, read
  2026-11-25): bearer token; `PATCH /api/v1/applications/{uuid}/envs` (or `/services/{uuid}/envs`) with
  `{"key":"IMAGE_TAG","value":"<sha>","is_literal":true}`; `POST /api/v1/deploy?uuid=<uuid>&force=false` →
  `deployments[].deployment_uuid`; `GET /api/v1/deployments/{uuid}`, field `status`.
- **Smoke check.** Up to 300 s (`SMOKE_TIMEOUT`): the SPA index, and `GET /api/v1/projects` answered 401 Problem
  Details by `qopt-api`, which proves routing and that the API is up (until 2026-12-07 the script asked
  `/api/v1/session`, which is open to guests and answers 204, so the first deployment failed the check). (Actuator is on the management port
  only and not routed publicly, so it is not used, unlike ADR 0025's wording.)
- **Concurrency.** `deploy.yml` and `rollback.yml` share the group `production` without cancellation.
- **Not configured.** Without `COOLIFY_URL`, `COOLIFY_TOKEN`, `COOLIFY_RESOURCE_UUID` or `PUBLIC_HOST` the `deploy`
  job writes "Deployment skipped" and succeeds; images are still pushed.

### 11.1 Owner's one-time tasks

These need the owner's accounts. Generate every secret with `openssl rand -hex 32` (or `-hex 16`); keep them only in
Coolify or the password manager, never in Git.

1. **GitHub Actions** must be able to run for the repository; without it neither gates nor deployment run.
2. **Domain or `sslip.io` name.** DNS `A` records for `<domain>`, `auth.<domain>`, `grafana.<domain>` to the VM, or
   `<ip-with-dashes>.sslip.io` (sub-names work too). Coolify's Traefik gets the certificates.
3. **GHCR read access for the VM.** Packages are private by default: create a classic PAT with only `read:packages`
   and run `docker login ghcr.io -u <github user> --password-stdin` as the user Coolify uses (or add it as a private
   registry in Coolify). Alternative: make the five packages public (no secrets in them). Not tried yet.
4. **Telegram bot** (alerts, `docs/backend/observability.md`). `@BotFather` → `/newbot`; add the bot to the chat, send
   a message, read `chat.id` from `https://api.telegram.org/bot<token>/getUpdates` (negative for groups). On the VM
   put the token alone in a file readable by uid 65534 (`chmod 0444`); set `TELEGRAM_BOT_TOKEN_FILE` and
   `TELEGRAM_CHAT_ID`.
5. **NVD API key** from `https://nvd.nist.gov/developers/request-an-api-key`, as GitHub secret `NVD_API_KEY`.
6. **Coolify resource.** Docker Compose resource from this repository (branch `main`, file `deploy/compose.prod.yml`),
   with Coolify's own Git deployment off. Create `IMAGE_TAG` once with the SHA tag of an already pushed image (job
   summary of `deploy.yml`). Set the domains of step 2 on `qopt-web`, `qopt-api`, `qopt-ingest`, Keycloak and Grafana.
   Note the resource UUID and whether it is an application (default) or a service.
7. **Coolify API token** (Keys & Tokens) that can deploy and write variables; turn the API on if it is off.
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

9. **Secrets in Coolify** (hidden values). The authoritative list is every `${VAR:?}` in `deploy/compose.prod.yml`;
   Coolify refuses to start while one is missing. Currently:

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
6. On the first pipeline deployment, confirm the end states `coolify-deploy.sh` waits for (`finished`, `failed`,
   `cancelled-by-user`; the OpenAPI file has no enum) and record them here.
   Seen on 2026-12-07: `in_progress`, then `finished` or `failed`; `cancelled-by-user` not seen.

### 11.3 First administrator

- **Platform.** Before the first start set `QOPT_ADMIN_USER` (e-mail) and `QOPT_ADMIN_PASSWORD` (temporary, at least
  12 characters, not the user name). When no active `ADMINISTRATOR` exists, `qopt-api` creates the Keycloak user via
  client `qopt-api-admin` and the platform account (`AdminBootstrap`). Sign in once and set a new password, then
  delete `QOPT_ADMIN_PASSWORD` from Coolify.
- **Keycloak `master`.** `KC_BOOTSTRAP_ADMIN_USERNAME` / `_PASSWORD` create a temporary admin. Sign in to
  `https://auth.<domain>/admin/`, create a permanent admin in `master` (role `admin`, strong password, optional 2FA),
  sign in as it, delete the temporary one, remove `KC_BOOTSTRAP_ADMIN_PASSWORD` from Coolify (`keycloak.md` section 8).

### 11.4 Copying a snapshot

The platform never connects to a target database (ADR 0005); a DBA copies a dump to the VM:

```bash
# on a machine with access to the target database (read-only role)
pg_dump -Fc -d "<target connection>" -f petclinic-2026-11-25.dump
scp petclinic-2026-11-25.dump <vm>:/tmp/
# on the VM: into the snapshot folder that deploy/compose.prod.yml mounts read-only into qopt-api and qopt-worker
sudo install -m 0444 /tmp/petclinic-2026-11-25.dump <snapshot folder>/
```

The file must be readable by uid 10001 (`0444` is enough). Then register it as a database copy in the UI (SCR-12,
role DBA).

### 11.5 Backup with `pg_dump`

Manual for now (the VM is a single point of failure, ADR 0025). Before every deployment that adds a migration and at
regular intervals:

```bash
pg=$(docker ps --format '{{.Names}}' | grep -m1 postgres)     # Coolify adds the resource UUID to container names
stamp=$(date -u +%Y%m%dT%H%M%SZ)
docker exec "$pg" pg_dump -U app_admin -d qopt -Fc > "qopt-$stamp.dump"
docker exec "$pg" pg_dump -U keycloak -d keycloak -Fc > "keycloak-$stamp.dump"
```

Inside the container the socket connection needs no password (default `pg_hba.conf`). Copy the files off the VM.
Restore into an empty database after `docs/database/sql/01_roles.sql`:
`pg_restore -U app_admin -d qopt --no-owner --role=app_admin <file>`. Not tried on the VM yet; try once on a throwaway
container and record it here.

### 11.6 Notes for the first runs

- Status values and the deploy response shape come from the OpenAPI file, not from a run. Without a deployment UUID
  (e.g. kind `services`) the script writes a notice and relies on the smoke check.
- The smoke check allows 300 s after `finished`; Java services have a 90 s start period (section 2). Raise
  `SMOKE_TIMEOUT` if needed.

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

Done through the Coolify API and SSH, not by the pipeline. Images `4690cdc5acda`, pushed by `deploy.yml` run
47731917224 after the first green `ci` run on `main` (47728993333).

| Item | Value |
|---|---|
| VM | `diploma-prod-1`, Hetzner cx33 (4 vCPU, 8 GB, 80 GB), Ubuntu 24.04, Docker 29.10.1; firewall: 80 and 443 open, 22 only from the Coolify host |
| Coolify | 4.7.10 on another VM, behind Cloudflare Access; project `qopt`, environment `production`, Docker Compose application `qopt-platform`, base directory `/deploy`, file `/compose.prod.yml`, Git auto-deployment off |
| Hosts | `qopt.kulebiakin.com`, `qopt-auth.kulebiakin.com`, `qopt-grafana.kulebiakin.com`: `A` records to the VM, not proxied by Cloudflare, so that Traefik obtains the Let's Encrypt certificates by the HTTP challenge |
| Registry | the five `qopt-*` packages in `ghcr.io` are public; the VM pulls without a login |
| On the VM | `DOCKER_GID=988`; `/srv/qopt/snapshots` (empty); `/srv/qopt/secrets/telegram-bot-token` with a placeholder; the two role files of section 8 |
| Secrets | 16 generated values, stored only in Coolify |

Result: the deployment ended with status `finished` (the end state `coolify-deploy.sh` waits for; `failed` was seen
on the earlier attempts). `qopt-migrate` applied 27 migrations (schema at v23) and exited 0; the other 15 containers
are healthy; `AdminBootstrap` created the first administrator. `scripts/deploy/smoke-check.sh` passes after its
correction (11.0). `/` shows the sign-in page, `/oauth2/authorization/keycloak` redirects to the Keycloak sign-in
form on `qopt-auth`, `POST /api/v1/ingest/batches` without a key answers 401, Grafana's `/login` answers 200.

Idle memory about 6 minutes after the start (`docker stats --no-stream`; one reading, not a measurement series):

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

First deployment by the pipeline (same day): `deploy.yml` run 47737442251 for `c110024ae618` set `IMAGE_TAG`, started
the deployment through Cloudflare Access and saw it end with `finished` after about 3 minutes; its smoke check then
failed. `/` answered, but `/api/**` and Keycloak timed out for about 15 minutes although every container was healthy:
the services are on four or five networks and Traefik, connected only to Coolify's network, had picked an address of
another one (from the proxy container only the address in Coolify's network answered). The first deployment had
worked by chance. Fixed with the label `traefik.docker.network` (section 8); after a deployment with the label the
smoke check passes and 5 rounds over the four routes answered as expected. A deployment recreates every container,
PostgreSQL, Kafka and Keycloak included, so the platform is unavailable for about 3 minutes each time.

First green pipeline run (same day): the merge of the label (`26f8d3b327a8`) passed `ci` (run 47774787520) and
`deploy.yml` run 47778424212 built and pushed the images in 68 s, started the deployment at 08:15:02 UTC, saw
`finished` at 08:17:57 and passed the smoke check at 08:18:28. Between `finished` and the passing check
`/api/v1/projects` answered 404 from the proxy for about 30 s, so Coolify reports `finished` before Traefik routes to
the new containers; the smoke check's waiting covers that gap. Three rounds over the four routes afterwards answered
as expected. No manual step was involved.

Failed deployment of the role files (same day): the change that moved the two bootstrap files into `deploy/db-init/`
as single-file mounts (`ab2415e61bda`) passed `ci` with the full set, and `deploy.yml` run 47827432319 failed in
Coolify. Coolify removed the old containers, then could not copy `deploy/` to the server: at 13:13 UTC it had
created the empty directories `db-init/01_roles.sh` and `db-init/01_roles.sql` in the resource directory (seen on
the server). All four routes answered 503 from about 13:13 to 13:22 UTC. Restored without a repository change: the
resource pinned to the commit before the change (`b49f7d8`) and `IMAGE_TAG` set back to `26f8d3b327a8`, deployment
`finished`, smoke check passed, three rounds over the four routes as expected. The empty directories were removed
by hand. The full `ci` set could not have caught this: it never runs Coolify. Consequences: the rule of section 8
(directories, not single files), and a failed Coolify deployment leaves the platform down, because the old
containers are removed first; `coolify-deploy.sh` reports the failure but nothing rolls back automatically.

Not done or not checked:
- sign-in with the first administrator and the change of the temporary password (11.3), by the owner;
- the Keycloak `master` administrator (11.3);
- alerts: the Telegram token file holds a placeholder and `TELEGRAM_CHAT_ID` is `1`, so Alertmanager runs but cannot
  deliver; replace both when the bot exists (11.1 step 4);
- ingest over the internet with PetClinic (11.2 step 4), a database copy (11.4), a backup (11.5);
- initialisation of an empty database volume through Coolify with the files of `deploy/db-init/` (section 8): the
  volume existed before the change, so PostgreSQL has not read the new mounts in production;
- removal of the two hand-made copies on the server (`/data/coolify/applications/docker`,
  `/data/coolify/applications/docs`), unused once a deployment with the directory mounts has succeeded;
- an automatic return to the previous version when a Coolify deployment fails (today by hand, see above).

### 11.9 Live demonstration traffic (2026-12-08)
For the review of the criterion "Real-time analytics" a container `qopt-live-demo` (`python:3.13-alpine`, digest
`sha256:758d0421…a8a5` on 2026-12-08; 64 MB, read-only, no capabilities) runs on the production server **outside the
Coolify resource** and posts synthetic batches to `https://qopt.kulebiakin.com/api/v1/ingest/batches` for the
project `live-demo` (`docs/realtime/README.md`, section 7). It is outside the resource because the resource is pinned
to the compose file of commit `b49f7d8` (11.8), so a service added to `deploy/compose.prod.yml` would not be
deployed, and because it needs nothing from the platform but the public ingest URL.

```bash
# on the server; both files copied to /srv/qopt/live-demo/bin/
bash /srv/qopt/live-demo/bin/live-demo-server.sh start https://qopt.kulebiakin.com
bash /srv/qopt/live-demo/bin/live-demo-server.sh status
bash /srv/qopt/live-demo/bin/live-demo-server.sh stop
```

- `start` creates the project (or gives it a new key) with SQL as `qopt_api`, as `scripts/testing/realtime/measure.sh`
  does, writes the key to `/srv/qopt/live-demo/env` (mode 600) and starts the container with
  `--restart unless-stopped`. The key is never printed. Started over SSH with a temporary firewall rule, removed
  afterwards.
- `stop` removes the container and the key file. The project and its statements stay; nothing in the platform
  depends on the container.
- Growth: about 36 000 rows of `statement_event` per day. Stop it after the review.

### 11.10 Demo account and data (2026-12-07)
For the experts: account `demo@qopt.kulebiakin.com` with the roles `DEVELOPER`,
`TECH_LEAD` and `DBA`, added with `POST /api/v1/users`; the synthetic set `docs/database/sql/20_test_data.sql`
(`docs/database/test-data.md`) loaded with `psql` as `app_admin`, not through the profile `demo`. The figures are made
up, not measured. No snapshot file exists on the VM, so a new verification fails; the detections are dated
2026-11-20 and 2026-11-21, so the problem list shows them only with the period of 30 days and until 2026-12-20. A dump
taken before the load is in `/srv/qopt/backups/` on the VM. Signed in as this account on 2026-12-07 and 2026-12-08
(`LOG.md`). Use and limits for the experts, and the script that moves the synthetic dates forward before a review:
[`docs/demo-account.md`](../demo-account.md).
