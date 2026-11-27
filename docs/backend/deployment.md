# Deployment (step B13 images and stack, step B16 continuous deployment)

Level: System. Decisions: [ADR 0025](../decisions/0025-deployment-on-hetzner-with-coolify.md) (images, registry,
Coolify), [ADR 0017](../decisions/0017-three-services-and-a-migration-job.md) (services and the migration job).
Architecture: `architecture.md` section 12. Plan: `implementation-plan.md`, step B13.

Step B13 was done in two parts: the **image part** (sections 1-6: how the images are built and what was checked) and
the **stack part** (sections 7-10: `docker-compose.yml`, `deploy/compose.prod.yml`, `.env.example`, the smoke test and
the measured idle memory). Section 11 is the **continuous deployment and runbook of step B16**: the pipeline, the
owner's one-time tasks, first start, backup and rollback. Later steps extend this file (B14 observability screenshots).

## 1. Files

| File | Purpose |
|---|---|
| `docker/java-service.Dockerfile` | One Dockerfile for every Spring Boot module, chosen with the build argument `MODULE` |
| `.dockerignore` | Context of the Java images (repository root): only `pom.xml`, the Maven wrapper and the module folders |
| `qopt-web/Dockerfile` | Production build of the SPA served by nginx |
| `qopt-web/nginx.conf` | Server block: SPA fallback, cache rules, `/healthz`, 404 for unrouted `/api/` |
| `qopt-web/nginx/security-headers.conf` | Security headers, included in every location (content security policy with a placeholder for the inline-script hash) |
| `qopt-web/nginx/csp.conf.template` | Rendered at start-up: adds `QOPT_KEYCLOAK_ORIGIN` to `form-action` |
| `qopt-web/scripts/csp-hashes.mjs` | Computes the hashes of the inline scripts of the built `index.html`; fails on inline styles or event handlers |
| `qopt-web/.dockerignore` | Context of the web image (`qopt-web/`) |
| `scripts/docker/build-images.sh` | Builds the images of the modules that exist, tagged `qopt-<module>:<git sha>` |

## 2. Java image (`docker/java-service.Dockerfile`)

- **Build stage** `eclipse-temurin:25.0.5.1_2-jdk`: the Maven wrapper builds only the module and what it needs
  (`./mvnw -pl $MODULE -am -DskipTests package`) with a BuildKit cache mount on `/root/.m2`. Tests are skipped in the
  image build because CI runs them (`./mvnw verify`).
- **Executable jar**: `qopt-migrate` keeps the plain jar as its main artifact (other modules use its migrations) and
  writes the executable jar with the classifier `exec`; the Dockerfile takes `*-exec.jar` when it exists and
  otherwise the single repackaged jar. The build fails when it does not find exactly one.
- **Layers**: `java -Djarmode=tools -jar app.jar extract --layers` splits the jar into the Spring Boot layers
  (dependencies, loader, snapshot dependencies, application), copied in that order, so that a code change replaces
  only the last layer (57 kB for `qopt-migrate`, against 15.2 MB of dependencies).
- **Runtime stage** `eclipse-temurin:25.0.5.1_2-jre-alpine` (Alpine 3.24.4): user `qopt` (uid/gid 10001), no shell
  login, no home; `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50.0 -XX:+ExitOnOutOfMemoryError"` (75 % until step B17, see section 10), so the heap follows the
  container memory limit set in the compose files; entry point `java -jar /app/app.jar`.
- **Targets**: `service` (default) adds `HEALTHCHECK` with busybox `wget` on
  `http://127.0.0.1:${MANAGEMENT_PORT}${HEALTHCHECK_PATH}` (defaults `8081` and `/actuator/health`, both can be
  changed with `-e` at run time; interval 15 s, start period 90 s) and exposes 8080 and the management port.
  `job` (for `qopt-migrate`, which exits) has `HEALTHCHECK NONE`.
- **Labels**: `org.opencontainers.image.title` (module), `.source` (repository URL), `.revision` (build argument
  `REVISION`, the full commit SHA).

## 3. Web image (`qopt-web/Dockerfile`)

- **Build stage** `node:22.23.5-alpine`: `npm ci`, then `npm run build` with `VITE_API_MOCK=false` and
  `VITE_API_BASE_URL=/api/v1` (the values of `qopt-web/.env.production`, also set as `ENV` so that no local file can
  turn the mock on). Source maps (`hidden` in `vite.config.ts`) and `mockServiceWorker.js` are deleted from `dist`.
- **Runtime stage** `nginx:1.30.8-alpine-slim`, run as uid 101 on port 8080 in the same way as
  `nginxinc/nginx-unprivileged` (no `user` directive, pid file in `/tmp`, cache and `conf.d` owned by uid 101).
  The unprivileged image was the planned base. Its newest tag on 2026-11-25 (`1.30.6-alpine-slim`, built
  2026-10-19) had 9 HIGH/CRITICAL findings (8 CVEs: six in nginx, fixed in 1.30.8; musl, fixed in 1.2.6-r3; zlib,
  fixed in 1.3.2-r1); `1.30.7`/`1.30.8` tags did not exist. The official image `1.30.8-alpine-slim` (built
  2026-11-23) had none. Switch back when the unprivileged image catches up.
- **Routing in nginx**: `/assets/*` (hashed names) `Cache-Control: public, max-age=31536000, immutable` and 404 for
  missing files (the cache header is sent only for 2xx/3xx, so a 404 is not cached); `/index.html` and every other
  path `Cache-Control: no-cache`; existing files (favicon, icons, images, `robots.txt`) are served, everything else
  falls back to `index.html` (client routes such as `/projects/1/problems`); `/api/` answers 404 instead of HTML
  when the reverse proxy did not route it to a service; `/healthz` for the container health check.
- **Security headers** (all responses): `Content-Security-Policy`, `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy` (camera,
  microphone, geolocation, payment, USB off), `Cross-Origin-Opener-Policy: same-origin`,
  `Cross-Origin-Resource-Policy: same-origin`; `server_tokens off`. HSTS belongs to the TLS terminator (Traefik,
  B16), not to this plain-HTTP server.
- **Content security policy**:
  `default-src 'self'; script-src 'self' 'sha256-…'; style-src 'self'; img-src 'self'; font-src 'self';
  connect-src 'self'; worker-src 'self'; manifest-src 'self'; object-src 'none'; base-uri 'self';
  frame-ancestors 'none'; form-action 'self' [QOPT_KEYCLOAK_ORIGIN]`.
  What the built `index.html` needs: one inline script (applies the saved display settings before the first paint);
  it is allowed by its SHA-256 hash, which the image build computes from the built file
  (`scripts/csp-hashes.mjs`) and writes in place of the placeholder, so the policy cannot go stale. The build has no
  inline `<style>` and no inline event handlers (the script fails if one appears); fonts (Geist, self-hosted), icons
  and style sheets are files of the same origin, and the build has no `data:` images. React sets style values through the CSS
  object model, which `style-src 'self'` does not block. `form-action` allows Keycloak because sign-out is a form
  `POST /logout` that redirects to Keycloak's end-session endpoint (B1, B7); set `QOPT_KEYCLOAK_ORIGIN` (for example
  `https://auth.example.org`) in the compose file.

## 4. Building

```bash
scripts/docker/build-images.sh                 # all modules found; today: qopt-migrate, qopt-web
scripts/docker/build-images.sh qopt-web        # one module
IMAGE_PREFIX=ghcr.io/akulebyakin/ scripts/docker/build-images.sh   # registry names (push is B16)
```

The script builds an image for each module of ADR 0025 that exists: `qopt-api`, `qopt-ingest`, `qopt-worker`,
`qopt-migrate` when the module is listed in the root `pom.xml`, and `qopt-web` when `qopt-web/Dockerfile` exists.
Tag: the 12-character commit SHA, with `-dirty` when the working tree has uncommitted changes. `qopt-platform` was
removed in B11. Single images by hand:

```bash
docker build -f docker/java-service.Dockerfile --target job --build-arg MODULE=qopt-migrate \
  --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-migrate:dev .
docker build -f docker/java-service.Dockerfile --build-arg MODULE=qopt-api \
  --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-api:dev .
docker build --build-arg REVISION="$(git rev-parse HEAD)" -t qopt-web:dev qopt-web
```

Behind a TLS-intercepting proxy (as in the build environment used for section 5), both Dockerfiles accept the proxy
CA as a BuildKit secret, which is never stored in a layer, and Maven gets the proxy through `MAVEN_OPTS`:

```bash
DOCKER_BUILD_ARGS="--network host --secret id=extra_ca,src=/path/to/ca.crt \
  --build-arg HTTPS_PROXY=$HTTPS_PROXY --build-arg NO_PROXY=$NO_PROXY \
  --build-arg MAVEN_OPTS=-Dhttps.proxyHost=127.0.0.1" scripts/docker/build-images.sh
```

(`DOCKER_BUILD_ARGS` is split on spaces, so each argument must be free of spaces.)

Running the migration job against an empty database prepared with `docs/database/sql/01_roles.sql`:

```bash
docker run --rm --network <net> -e QOPT_DB_URL=jdbc:postgresql://<db-host>:5432/qopt \
  -e QOPT_DB_ADMIN_PASSWORD=... qopt-migrate:<sha>
```

## 5. Verification (2026-11-25, commit `b28bb8c`)

Environment: Docker 29.9.3 (containerd image store), trivy 0.76.2 (`aquasec/trivy:latest`, vulnerability DB updated
2026-11-25 01:10 UTC), Chromium from Playwright for the browser check.

| Check | Command | Result |
|---|---|---|
| Build both images | `scripts/docker/build-images.sh` (with the proxy arguments above) | exit 0; `qopt-migrate:b28bb8c20dad`, `qopt-web:b28bb8c20dad` |
| Module detection | `scripts/docker/build-images.sh qopt-api` | exit 2, "no image for 'qopt-api'; modules found: qopt-migrate qopt-web" |
| Migration job, fresh `postgres:18.0` with `docker/db-init/01_roles.sh` + `01_roles.sql` | `docker run --rm ... qopt-migrate:b28bb8c20dad` | "Successfully applied 17 migrations ... now at version v13", exit 0; 17 successful rows in `flyway_schema_history` |
| Migration job again | same command | "Schema "public" is up to date", exit 0 |
| Migration job, wrong password | `-e QOPT_DB_ADMIN_PASSWORD=wrong` | "FATAL: password authentication failed", exit 1 |
| Non-root | `docker image inspect --format '{{.Config.User}}'`; `id` in the container | `qopt-migrate` 10001:10001; `qopt-web` 101:101, master and workers run as `nginx` |
| Labels | `docker image inspect` | title, source, revision `b28bb8c20dadf2b8a4391b554af5c2d682167d78` |
| Health check, `service` target | built with `MODULE=qopt-platform` as a stand-in with the same Dockerfile (the services do not exist yet), run with `-e MANAGEMENT_PORT=8080` | `-e HEALTHCHECK_PATH=/login` (legacy pages on): healthy after about 8 s; a path answering 404: stays unhealthy (exit code 1 on every probe). Image not kept. |
| Web: `/` and `/projects/1/problems` | `curl -D - http://127.0.0.1:18080/<path>` | 200, `text/html`, body identical to `index.html`, `Cache-Control: no-cache`, all security headers |
| Web: hashed asset | `curl -I /assets/<name>.js` | 200, `Cache-Control: public, max-age=31536000, immutable` |
| Web: missing asset, `/api/v1/session` | `curl -D -` | 404, no long cache header |
| Web: `form-action` | `docker run -e QOPT_KEYCLOAK_ORIGIN=https://auth.example.org ...` | `form-action 'self' https://auth.example.org` |
| Web: health | `docker inspect --format '{{.State.Health.Status}}'` | healthy |
| Content security policy in a browser | Playwright: production image on `/`, `/projects/1/problems`, `/sign-in?error=...`; and the mock build (`vite build --mode demo`) mounted into the same nginx image, signed in, on problems, problem details, verifications, a verification with its chart, settings, users | 0 policy violations in the console. The production image shows the sign-in page (no API behind it), so the signed-in pages were checked on the mock build only. |
| Vulnerabilities | `trivy image --scanners vuln --severity HIGH,CRITICAL <image>` | `qopt-migrate:b28bb8c20dad` 0 (Alpine 3.24.4 and the jars, 80 packages); `qopt-web:b28bb8c20dad` 0 (Alpine 3.24.4, 21 packages). Without the severity filter: one MEDIUM in each, zlib 1.3.2-r1 (CVE-2026-4738, fixed in zlib 1.4-r0, which the base images do not have yet; the Alpine package mirror was not reachable from the build environment, so `apk upgrade` was not tried) |

Image sizes (same commit and date):

| Image | `docker image ls` size | `docker save \| gzip` | Base |
|---|---|---|---|
| `qopt-migrate:b28bb8c20dad` | 343 MB (343,039,002 bytes) | 90.4 MB | `eclipse-temurin:25.0.5.1_2-jre-alpine`, 315 MB of it |
| `qopt-web:b28bb8c20dad` | 31.3 MB (31,309,652 bytes) | 8.8 MB | `nginx:1.30.8-alpine-slim` |

Memory of the idle web container after the checks above: 5.1 MiB (`docker stats --no-stream`). The idle memory of the
Java services is measured with the compose stack.

## 6. Not done yet / limitations

- Images of `qopt-api`, `qopt-ingest` and `qopt-worker`: built since the stack part (section 9); all three serve
  health on the management port 8081.
- `qopt-worker` needs the Docker socket (ADR 0017); running as uid 10001, it gets the socket's group with `group_add`
  (`DOCKER_GID`, section 7).
- `spring-boot-jarmode-tools` stays in the image's `lib/` (Spring Boot adds it by default); removing it would need a
  `pom.xml` change.
- No push to a registry, no multi-architecture build, base images pinned by tag, not by digest (B16).
- The compose stack, the production compose file, `.env.example` and the idle memory: sections 7-10.
- `scripts/docker/build-images.sh` splits `DOCKER_BUILD_ARGS` on spaces, so `MAVEN_OPTS` can carry only one property
  through it. The images of section 9 were built with the same `docker build` commands called directly, with
  `MAVEN_OPTS="-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=<port>"`.
- Not checked in the stack: a restore or replay started by `qopt-worker` from inside its container through the socket
  (needs a registered snapshot, B8); Testcontainers then reaches the copy through the Docker host's gateway address.

## 7. Local stack (`docker-compose.yml`)

| Service | Image | Memory limit | Health check | Notes |
|---|---|---|---|---|
| `postgres` | `postgres:18.0` | 512 MB | `pg_isready` | roles and databases `qopt`, `keycloak` from `docker/db-init/01_roles.sh` on an empty volume; `127.0.0.1:55433` |
| `qopt-migrate` | `qopt-migrate:<tag>` (target `job`) | 384 MB | none (exits) | every service waits for `service_completed_successfully` |
| `kafka` | `apache/kafka:4.1.1` | 768 MB | `kafka-broker-api-versions.sh` (own 64 MB heap) | KRaft, one broker and controller, heap 256 MB, plain text on the internal network only |
| `redis` | `redis:8.2.2-alpine` | 128 MB | `redis-cli ping` | `--requirepass`, no persistence, `maxmemory 96mb`, `volatile-lru` |
| `keycloak` | `keycloak/keycloak:26.8.2@sha256:7e66…` | 768 MB | `/health/ready` on 9000 | `start --import-realm` with `deploy/keycloak/realm-qopt.json`; `127.0.0.1:8180` |
| `qopt-api` | `qopt-api:<tag>` | 768 MB (512 MB until B17) | `:8081/actuator/health` | snapshot folder read-only |
| `qopt-ingest` | `qopt-ingest:<tag>` | 512 MB | `:8081/actuator/health` | |
| `qopt-worker` | `qopt-worker:<tag>` | 512 MB | `:8081/actuator/health` | Docker socket, `group_add: ${DOCKER_GID}`; snapshot folder read-only |
| `qopt-web` | `qopt-web:<tag>` | 64 MB | `/healthz` | `QOPT_KEYCLOAK_ORIGIN` = `KC_HOSTNAME` |
| `proxy` | `traefik:v3.6.2` | 256 MB (64 MB until B17) | `traefik healthcheck --ping` | local stand-in for Coolify's Traefik, `127.0.0.1:8088`, same path rules, reads labels through the read-only socket of this project only |

- **Secrets**: every password and client secret is `${VAR:?}`; compose stops with the variable's name when one is
  missing. `scripts/docker/generate-env.sh > .env.new && mv .env.new .env` writes random values for all of them. The Grafana client secret
  has one name (`GRAFANA_OAUTH_CLIENT_SECRET`) for both Keycloak's realm import and Grafana; the Keycloak database
  password is `QOPT_DB_KEYCLOAK_PASSWORD` (the standalone `deploy/keycloak/compose.keycloak.yml` keeps `KC_DB_PASSWORD`).
- **Keycloak addresses**: `KC_HOSTNAME` (default `http://localhost:8180`) is the browser address and the issuer
  (`…/realms/qopt`). `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`: a request to `http://keycloak:8080` from inside the network
  gets token, key and user-info endpoints on that address while the issuer stays the browser address (checked by the
  smoke test). `qopt-api` therefore receives both:

  | Variable for B7 | Local value | Production value |
  |---|---|---|
  | `QOPT_KEYCLOAK_ISSUER_URI` | `http://localhost:8180/realms/qopt` | `https://${QOPT_KEYCLOAK_DOMAIN}/realms/qopt` |
  | `QOPT_KEYCLOAK_INTERNAL_URL` | `http://keycloak:8080` | `http://keycloak:8080` |
  | `QOPT_KEYCLOAK_REALM` | `qopt` | `qopt` |
  | `QOPT_API_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET` | from `.env` | from Coolify |
  | `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD` | from `.env` | from Coolify |
  | `QOPT_PUBLIC_URL` | `http://localhost:8088` | `https://${QOPT_DOMAIN}` |
  | `QOPT_REDIS_HOST`, `QOPT_REDIS_PASSWORD` (port default 6379) | `redis`, from `.env` | same |
  | `QOPT_KAFKA_BOOTSTRAP_SERVERS` | `kafka:9092` | same |

  B7 implemented them as `QOPT_OIDC_ISSUER_URI` and `QOPT_KEYCLOAK_URL`. In the local stack the issuer URL is not
  reachable from inside the container, so `qopt-api` uses no OpenID discovery (since B12): authorization and
  end-session endpoints on the issuer (browser) address, token, JWK set and user-info calls on `QOPT_KEYCLOAK_URL`,
  token issuer checked against the browser address (`docs/backend/keycloak.md` section 5). The redirect URIs of the realm come from `QOPT_PUBLIC_URL` (`/login/oauth2/code/keycloak`,
  post-logout `/`). Redis and Kafka names are those of `qopt-ingest` and `qopt-worker`.
- **Routing** (`proxy`, same rules as production without the host): `/` → `qopt-web` (priority 1),
  `/api/v1/ingest` → `qopt-ingest` (100), `/api/`, `/oauth2/`, `/login/`, `/logout` → `qopt-api` (50).
- **Observability** (optional): `docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d`.
  The second file only `include`s `deploy/compose.observability.yml` (B14), so Prometheus finds `qopt-api:8081`,
  `qopt-ingest:8081`, `qopt-worker:8081` and the exporter finds `postgres`. Its variables come from the same `.env`.
  The stack was checked with `docker compose config` only; it was not started in this step (it needs the
  `qopt_monitor` role of B14b and a Telegram token file).
- **Project name** `qopt`: volumes `qopt_qopt-metadata` and `qopt_kafka-data`. A database volume of the earlier
  database-only file (named after the folder) is not reused.

## 8. Production stack (`deploy/compose.prod.yml`)

- Images `ghcr.io/akulebyakin/qopt-<module>:${IMAGE_TAG}`; no `build`, no published ports.
- Traefik labels on one host `${QOPT_DOMAIN}` with TLS: `Host(...)` → `qopt-web` (priority 1);
  `Host(...) && PathPrefix(/api/v1/ingest)` → `qopt-ingest` (100);
  `Host(...) && (PathPrefix(/api/) || PathPrefix(/oauth2/) || PathPrefix(/login/) || Path(/logout))` → `qopt-api`
  (50); Keycloak on `${QOPT_KEYCLOAK_DOMAIN}`, Grafana on `${QOPT_GRAFANA_DOMAIN}` (port 3000, through
  `deploy/compose.observability.prod.yml`, merged into the include, which also sets Grafana's root URL, secure cookies
  and Keycloak-only sign-in). Entry point and resolver default to `https` and `letsencrypt`
  (`TRAEFIK_ENTRYPOINT`, `TRAEFIK_CERTRESOLVER`).
- Required (`${VAR:?}`): every secret of section 7 plus `IMAGE_TAG`, `QOPT_DOMAIN`, `QOPT_KEYCLOAK_DOMAIN`,
  `QOPT_GRAFANA_DOMAIN`, `QOPT_SNAPSHOT_HOST_DIR`, `DOCKER_GID`, and the observability secrets. `docker compose config`
  with an empty environment fails on the first missing variable (checked by the smoke test).
- Same memory limits as section 7; replay containers fixed at 1 GB and 2 CPUs.
- **Not verified against Coolify** (B16): the entry-point and certificate-resolver names of Coolify's proxy, whether
  Coolify attaches the services to its proxy network by itself, whether it supports `include` with a list of files,
  and whether bind mounts of repository files (`../docker/db-init`, `./keycloak/realm-qopt.json`, the observability
  configuration) are available where Coolify runs the file. B16 checks these against the Coolify documentation and
  the first deployment; `UNVERIFIED` until then.

## 9. Smoke test (`scripts/docker/stack-smoke.sh`)

Starts `docker-compose.yml` under its own project name and ports (18088 proxy, 18089 Keycloak, 18090 PostgreSQL), so a
running development stack is untouched, with secrets from `generate-env.sh` in a private temporary folder; then
checks: the three compose configurations (and that the production file refuses an empty environment); all images
present; `qopt-migrate` exited 0; every other service healthy; Keycloak's issuer from the host and from inside
`qopt-api`; routing through the proxy (`/` and a client route to `qopt-web`, `/api/v1/projects` to `qopt-api`);
a project with a random key inserted **as `qopt_api`** (`INSERT INTO project (name, token_sha256, token_hint)` with
`sha256(convert_to(key,'UTF8'))`, as the API service will do in B8); `POST /api/v1/ingest/batches` through the proxy
answers 401 without the key and 202 with it; the batch row exists; `qopt-worker` writes an `analysis_run` for the
project after the Kafka event `qopt.ingest.batch-received`. Finally `docker stats --no-stream` after an idle period,
then `docker compose down -v`. `KEEP=1` leaves the stack running.

Run on 2026-11-25 (06:46-06:50 UTC), compose files at commit `c1045da`, images built from commit `9625df2` (the image
inputs, `qopt-*/`, `pom.xml` and the Dockerfile, are identical in both):
`QOPT_IMAGE_TAG=9625df254bd4 IDLE_SECONDS=120 scripts/docker/stack-smoke.sh` → "all checks passed", exit 0;
21 successful rows in `flyway_schema_history`; ingest answer `{"batchId":1,"statements":1}`.

Problems found on the way: Traefik 3.5.3 could not read the containers (`client version 1.24 is too old. Minimum
supported API version is 1.40`, Docker 29.9.3), so every route answered Traefik's 404; 3.6.2 negotiates the API
version and works. Docker Hub answered `429 Too Many Requests` to several pulls (redis, eclipse-temurin JRE, node,
traefik); retries after 15-30 s succeeded.

## 10. Idle memory per container

`docker stats --no-stream` 120 s after the smoke test's last request (stack about 3 minutes up), 2026-11-25, compose
files at `c1045da`, images from `9625df2`. Environment: the cloud build container (Docker 29.9.3 inside a VM,
cgroup v1), not the Hetzner VM; values on the VM may differ.

| Container | Memory | Limit | Share of limit |
|---|---|---|---|
| `keycloak` | 608 MiB | 768 MiB | 79.2% |
| `kafka` | 340.7 MiB | 768 MiB | 44.4% |
| `qopt-api` | 251.8 MiB | 512 MiB | 49.2% |
| `qopt-ingest` | 249.8 MiB | 512 MiB | 48.8% |
| `qopt-worker` | 188.6 MiB | 512 MiB | 36.8% |
| `postgres` | 129.1 MiB | 512 MiB | 25.2% |
| `proxy` (Traefik, local only) | 18.1 MiB | 64 MiB | 28.3% |
| `qopt-web` | 5.1 MiB | 64 MiB | 8.0% |
| `redis` | 3.7 MiB | 128 MiB | 2.9% |
| **Total** | **1,794.9 MiB** | 4,608 MiB | |

Two earlier runs the same morning (60 s idle; the first with Traefik 3.5.3, which routed nothing) gave, in MiB:
Keycloak 601-615, Kafka 338-424 (the 424 reading while the broker was still busy, 222% CPU), PostgreSQL 130,
`qopt-api` 251-252, `qopt-ingest` 245-246, `qopt-worker` 188, proxy 14-18, `qopt-web` 4.9, Redis 3.5-4.2. Interpretation: the measured idle total (about 1.8 GB)
is below the estimate of `architecture.md` section 12 for the same containers (PostgreSQL 0.5 + Keycloak 0.7 + Kafka
0.8 + services 1.5 = 3.5 GB; observability, Coolify and a replay container not included). Keycloak is the container
closest to its limit (79% idle); its first sign-ins under load (B17) should be watched before the limit is lowered or
raised. The idle Java services use about half their limit; the heap is sized at 75% of the limit, so heap use, not
resident memory, decides whether 512 MB holds under load (B17).

**Under load (B17, `docs/testing/load/README.md`):** 512 MB did not hold for `qopt-api`: the kernel killed it three
times in 2.5 minutes at 20 concurrent clients (metaspace about 162 MiB, non-heap and native memory about 300 MiB or
more). Since then the heap is 50 % of the limit and `qopt-api` has 768 MB; the local proxy has 256 MB.

## 11. Continuous deployment and runbook (step B16)

Decision: [ADR 0025](../decisions/0025-deployment-on-hetzner-with-coolify.md); gates:
[ADR 0024](../decisions/0024-quality-gates-and-dependency-scanning.md). Section 7 is left for the compose stack of
step B13 (`docker-compose.yml`, `deploy/compose.prod.yml`). Status on 2026-11-25: the workflows are written and pass
actionlint; they have **not run on GitHub yet** and no deployment has been made (the owner's tasks in 11.1 come first).

### 11.0 Pipeline

| File | Purpose |
|---|---|
| `.github/workflows/deploy.yml` | After a successful `ci` run of a push to `main`: build and push the five images, set `IMAGE_TAG` in Coolify, deploy, smoke check |
| `.github/workflows/rollback.yml` | Manual (`workflow_dispatch`, input `sha`): deploy the images of an earlier commit of `main` |
| `scripts/deploy/coolify-deploy.sh` | Sets `IMAGE_TAG`, starts the deployment through the Coolify API and waits for its end state |
| `scripts/deploy/smoke-check.sh` | Public smoke check: `/` 200 `text/html`; `/api/v1/session` 401 `application/problem+json` |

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

- **Gates.** `deploy.yml` uses the `workflow_run` trigger of the workflow `ci` and runs only when that run was a push
  to `main` of this repository and its conclusion is `success`. A `ci` run succeeds only when no job failed or was
  cancelled, so every job of `ci.yml` is a gate: today `java`, `libraries-jdk17`, `web`, `mutation`, `secret-scan`,
  `database-scripts`; step B15 adds `sonar`, `dependency-scan` and `image-scan`. A job skipped with `if:` counts as
  passed, so gate jobs must not be skipped on a push to `main`. This replaces the `needs` list of ADR 0024 with an
  equivalent rule and keeps the deployment out of `ci.yml`. A `workflow_run` trigger is read from the default branch,
  so the workflow takes effect once it is merged.
- **Images.** `scripts/docker/build-images.sh qopt-api qopt-ingest qopt-worker qopt-migrate qopt-web` with
  `IMAGE_PREFIX=ghcr.io/<owner>/`; the script stops when one of the five modules is missing, so a partial set is never
  pushed. Tags: the 12-character commit SHA (the tag the script writes) and `main`. The job summary lists each image
  with its digest. Login with the workflow token (`packages: write`); the label `org.opencontainers.image.source`
  links the packages to the repository.
- **Deployment.** The stack file in Coolify refers to the images as `ghcr.io/<owner>/qopt-<module>:${IMAGE_TAG}`
  (expected from `deploy/compose.prod.yml`, step B13). The script sets the Coolify variable `IMAGE_TAG` to the SHA tag
  and starts a deployment of the resource; Coolify pulls the images and recreates the containers.
- **Coolify API** (OpenAPI file of Coolify 4, `https://github.com/coollabsio/coolify/blob/v4.x/openapi.yaml`, read on
  2026-11-25; the documentation site `https://coolify.io/docs/api-reference` presents the same file and was not
  reachable from the build environment): bearer token; `PATCH /api/v1/applications/{uuid}/envs` (or
  `/api/v1/services/{uuid}/envs`) with `{"key":"IMAGE_TAG","value":"<sha>","is_literal":true}`;
  `POST /api/v1/deploy?uuid=<uuid>&force=false`, response `deployments[].deployment_uuid`;
  `GET /api/v1/deployments/{uuid}`, field `status`.
- **Smoke check.** Up to 300 s (`SMOKE_TIMEOUT`): the SPA index through Traefik and `qopt-web`, and a guest request to
  `GET /api/v1/session`, which only `qopt-api` answers with 401 Problem Details (code `UNAUTHENTICATED`). It proves
  that the routing and the API with its database and Redis are up. ADR 0025 named `/actuator/health`; Actuator is
  served on the management port only (`qopt-api/README.md`) and is not routed publicly, so the smoke check uses the two
  public requests instead.
- **Concurrency.** `deploy.yml` and `rollback.yml` share the concurrency group `production` without cancellation: one
  change of production at a time.
- **Not configured.** When `COOLIFY_URL`, `COOLIFY_TOKEN`, `COOLIFY_RESOURCE_UUID` or `PUBLIC_HOST` is missing, the
  `deploy` job writes a notice ("Deployment skipped") and ends successfully; the images are still pushed.

### 11.1 Owner's one-time tasks

These need the owner's accounts; nothing here can be done from the repository. Generate every password and secret
with `openssl rand -hex 32` (or `-hex 16`), keep them only in Coolify (or the password manager), never in Git.

1. **GitHub Actions billing.** Make sure Actions can run for the repository (billing or spending limit, ADR 0024).
   Without it neither the gates nor the deployment run; Coolify's own Git integration could deploy on push, but
   without the gates (ADR 0025).
2. **Domain or `sslip.io` name.** Either a domain with DNS `A` records for `<domain>`, `auth.<domain>` and
   `grafana.<domain>` pointing to the VM, or a free name such as `<ip-with-dashes>.sslip.io` (sslip.io resolves every
   name that contains the IP address, so `auth.<ip-with-dashes>.sslip.io` works as well). Traefik in Coolify gets
   the TLS certificates. Routing on the one application host (ADR 0025): `/` → `qopt-web`, `/api/v1/ingest` →
   `qopt-ingest`, `/api/**`, `/oauth2/**`, `/login/**`, `/logout` → `qopt-api`.
3. **GHCR read access for the VM.** The packages are private by default. Create a GitHub personal access token
   (classic) with only the scope `read:packages` and log the VM's Docker in to `ghcr.io` with it
   (`docker login ghcr.io -u <github user> --password-stdin`, as the user Coolify uses on the server), or add it as a
   private registry if the Coolify version offers that. Alternative: make the five packages public (they contain no
   secrets), then no token is needed. Not tried against the VM yet.
4. **Telegram bot** (alerts, `docs/backend/observability.md`). Create a bot with `@BotFather` (`/newbot`), add it to
   the chat that should receive alerts, send one message there, read the chat ID from
   `https://api.telegram.org/bot<token>/getUpdates` (`chat.id`, negative for groups). On the VM write the token alone
   into a file readable by uid 65534 (`chmod 0444`) and set `TELEGRAM_BOT_TOKEN_FILE` to its path and
   `TELEGRAM_CHAT_ID` to the ID.
5. **NVD API key** (dependency scan of step B15, ADR 0024). Request it at
   `https://nvd.nist.gov/developers/request-an-api-key` and store it as a GitHub Actions secret under the name that
   B15 uses in `ci.yml` (proposed: `NVD_API_KEY`).
6. **Coolify resource.** In a Coolify project, create a Docker Compose resource from this repository (branch `main`,
   compose file `deploy/compose.prod.yml`), with its own deployment from Git turned off (deployments come from
   `deploy.yml`). Create the environment variable `IMAGE_TAG` once, with the SHA tag of an image already pushed (from
   the job summary of `deploy.yml`); the pipeline only updates it. Set the domains of 2. on `qopt-web`, `qopt-api`,
   `qopt-ingest`, Keycloak and Grafana as described in the compose file. Note the resource UUID (shown in the URL of
   the resource and in its settings) and whether Coolify created it as an application (the default for a compose file
   from Git) or as a service.
7. **Coolify API token.** In Coolify: Keys & Tokens, API tokens, create a token that can deploy and write environment
   variables. If the instance has its API turned off, turn it on in its settings (not checked against the owner's
   instance).
8. **GitHub settings** (Settings, Secrets and variables, Actions):

   | Kind | Name | Value |
   |---|---|---|
   | secret | `COOLIFY_URL` | Base URL of Coolify, e.g. `https://coolify.<domain>` (without `/api/v1`) |
   | secret | `COOLIFY_TOKEN` | Token of 7 |
   | secret | `COOLIFY_RESOURCE_UUID` | UUID of 6 |
   | variable | `PUBLIC_HOST` | Host name of the platform, e.g. `qopt.<domain>` (no scheme) |
   | variable | `COOLIFY_RESOURCE_KIND` | Optional: `applications` (default) or `services`, from 6 |
   | secret | `NVD_API_KEY` (proposed) | Key of 5, used by B15 |

9. **Secrets in Coolify** (environment variables of the resource; names without values). The authoritative list is
   every `${VAR:?}` in `deploy/compose.prod.yml`: Coolify and `docker compose config` refuse to start while one is
   missing. From the current files:

   | Group | Names |
   |---|---|
   | Database roles (`.env.example`, `docs/database/security.md`) | `QOPT_DB_SUPERUSER_PASSWORD` (only for the first initialisation of the volume), `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_REPORT_PASSWORD`, `QOPT_DB_API_PASSWORD`, `QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`, `QOPT_DB_KEYCLOAK_PASSWORD`, `POSTGRES_EXPORTER_PASSWORD` |
   | Keycloak (`docs/backend/keycloak.md` section 4) | `KC_DB_PASSWORD`, `KC_HOSTNAME`, `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD`, `QOPT_API_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET`, `QOPT_SCRIPTS_CLIENT_SECRET`, `QOPT_API_REDIRECT_URI`, `QOPT_API_POST_LOGOUT_REDIRECT_URI`, `GRAFANA_CLIENT_SECRET` / `GRAFANA_OAUTH_CLIENT_SECRET` (same value), `GRAFANA_REDIRECT_URI`, `GRAFANA_POST_LOGOUT_REDIRECT_URI` |
   | `qopt-api` | `QOPT_OIDC_ISSUER_URI` (`https://auth.<domain>/realms/qopt`), `QOPT_KEYCLOAK_URL`, `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD` (11.3), `QOPT_SCRIPTS_ACCOUNT_EMAIL` (optional), `QOPT_REDIS_PASSWORD` |
   | `qopt-web` | `QOPT_KEYCLOAK_ORIGIN` (`https://auth.<domain>`) |
   | Observability (`deploy/observability.env.example`) | `TELEGRAM_CHAT_ID`, `TELEGRAM_BOT_TOKEN_FILE`, `GRAFANA_ADMIN_PASSWORD`, `GRAFANA_ROOT_URL` |
   | Optional | `LLM_API_KEY`, `LLM_MODEL` (assistant, off by default) |
   | Pipeline | `IMAGE_TAG` (set by `deploy.yml`) |

   Mark the secrets as such in Coolify (hidden values). `QOPT_COOKIE_SECURE` stays `true`.

### 11.2 First start

1. Finish 11.1. Merge the pull request of B16 (and B13's compose files) to `main`; the `ci` run of that push starts
   `deploy.yml`. Before the Coolify secrets exist, the run only pushes images and writes the "Deployment skipped"
   notice; take the SHA tag from its summary for `IMAGE_TAG` (11.1 step 6).
2. First deployment by hand in Coolify (Deploy), to watch the logs: PostgreSQL initialises the empty volume with the
   roles (`docker/db-init/01_roles.sh`); `qopt-migrate` applies the migrations and exits with 0 (the services wait
   for it, `service_completed_successfully`); Keycloak imports the realm `qopt` once (`Strategy: IGNORE_EXISTING`);
   `qopt-api` creates the first administrator (11.3); all services report healthy.
3. Check: `https://<PUBLIC_HOST>/` shows the sign-in page; sign-in through `https://auth.<domain>` works;
   `scripts/deploy/smoke-check.sh` with `PUBLIC_HOST` set passes from any machine.
4. Ingest over the internet: run the pinned PetClinic of `bench/petclinic` with the starter pointed at
   `https://<PUBLIC_HOST>/api/v1/ingest` and the project key of the demo project (no test data in production,
   ADR 0025).
5. From then on, every push to `main` with green `ci` deploys by itself. To show that a failing gate prevents the
   deployment (acceptance of B16): a commit that fails one `ci` job leaves `deploy.yml` with the status "skipped".
6. On the first pipeline deployment, confirm the end states that `coolify-deploy.sh` waits for (`finished`, `failed`,
   `cancelled-by-user`; the OpenAPI file declares `status` without an enum) and record the result here.

### 11.3 First administrator

- **Platform administrator.** Set `QOPT_ADMIN_USER` (e-mail) and `QOPT_ADMIN_PASSWORD` (temporary, at least 12
  characters, not the user name) before the first start. At start-up, when no active account has `ADMINISTRATOR`,
  `qopt-api` creates the Keycloak user through the client `qopt-api-admin` (e-mail verified, password temporary) and
  the platform account with `ADMINISTRATOR` (`AdminBootstrap`, `qopt-api/README.md`). Sign in once: Keycloak asks for
  a new password. Then delete `QOPT_ADMIN_PASSWORD` from Coolify; it is used only while no active administrator
  exists.
- **Keycloak `master` administrator.** `KC_BOOTSTRAP_ADMIN_USERNAME` / `_PASSWORD` create a temporary administrator
  of the `master` realm. Sign in to `https://auth.<domain>/admin/` with it, create a permanent administrator in
  `master` (role `admin`, own strong password, two-factor authentication if wanted), sign in as that user, delete the
  temporary one, then remove `KC_BOOTSTRAP_ADMIN_PASSWORD` from Coolify (`docs/backend/keycloak.md` section 8).

### 11.4 Copying a snapshot

The platform never connects to a target database (ADR 0005); a DBA copies a dump file to the VM:

```bash
# on a machine with access to the target database (read-only role)
pg_dump -Fc -d "<target connection>" -f petclinic-2026-11-25.dump
scp petclinic-2026-11-25.dump <vm>:/tmp/
# on the VM: into the snapshot folder that deploy/compose.prod.yml mounts read-only into qopt-api and qopt-worker
sudo install -m 0444 /tmp/petclinic-2026-11-25.dump <snapshot folder>/
```

The containers run as uid 10001, so the file must be readable by that user (mode `0444` is enough). Then register the
file as a database copy of the project in the user interface (SCR-12, role DBA).

### 11.5 Backup with `pg_dump`

Manual for now (ADR 0025: the VM is a single point of failure). Before every deployment that adds a migration and at
regular intervals:

```bash
pg=$(docker ps --format '{{.Names}}' | grep -m1 postgres)     # Coolify adds the resource UUID to container names
stamp=$(date -u +%Y%m%dT%H%M%SZ)
docker exec "$pg" pg_dump -U app_admin -d qopt -Fc > "qopt-$stamp.dump"
docker exec "$pg" pg_dump -U keycloak -d keycloak -Fc > "keycloak-$stamp.dump"   # owner role as created by B13
```

`app_admin` owns the platform schema (`docs/database/security.md`); inside the container the socket connection
needs no password with the official image's default `pg_hba.conf`. Copy the files off the VM. Restore into an empty
database after `docs/database/sql/01_roles.sql`: `pg_restore -U app_admin -d qopt --no-owner --role=app_admin <file>`.
Not tried on the VM yet; try a restore once on a throwaway container and record it here.

### 11.6 Notes for the first runs

- The deployment status values and the shape of the deploy response come from the OpenAPI file, not from a run.
  If Coolify returns no deployment UUID (for example for a resource of kind `services`), the script writes a notice
  and relies on the smoke check.
- The smoke check needs the stack to answer within 300 s after Coolify reports `finished`; the Java services have a
  health-check start period of 90 s (section 2). Raise `SMOKE_TIMEOUT` in the workflow if the first runs need more.

### 11.7 Rollback

1. Pick the commit whose images should run (an earlier run of `deploy.yml`, its summary shows the tag).
2. GitHub: Actions, `rollback`, Run workflow, input `sha` (7-40 hex characters of a commit on `main`). The workflow
   checks that the commit is on `main` and that all five images exist in `ghcr.io`, sets `IMAGE_TAG`, deploys and runs
   the smoke check. Nothing is built.
3. The database is not rolled back: migrations only go forward. The older `qopt-migrate` meets migrations it does not
   know; Flyway's default `ignoreMigrationPatterns=*:future` (not changed in `qopt-migrate.yml`) lets it start, but
   the older services may not match the newer schema (`ddl-auto=validate` in `qopt-api` stops it). If the commits in
   between added a migration that is not backward compatible, restore the backup of 11.5 taken before that deployment
   instead.
4. Emergency without GitHub Actions: in Coolify set `IMAGE_TAG` to the earlier tag and press Deploy.
