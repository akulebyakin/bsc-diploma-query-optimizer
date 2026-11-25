# Deployment (step B13, image part)

Level: System. Decisions: [ADR 0025](../decisions/0025-deployment-on-hetzner-with-coolify.md) (images, registry,
Coolify), [ADR 0017](../decisions/0017-three-services-and-a-migration-job.md) (services and the migration job).
Architecture: `architecture.md` section 12. Plan: `implementation-plan.md`, step B13.

Step B13 is done in parts. This document covers the **image part**: how the images are built and what was checked.
The compose stack (`docker-compose.yml` with PostgreSQL, Kafka, Redis, Keycloak and the services;
`deploy/compose.prod.yml`; `.env.example`) and the idle memory per container follow when `qopt-api`, `qopt-ingest`
and `qopt-worker` exist. Later steps extend this file (B14 observability screenshots, B16 the deployment pipeline).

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
  login, no home; `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"`, so the heap follows the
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
Tag: the 12-character commit SHA, with `-dirty` when the working tree has uncommitted changes. `qopt-platform` is not
built (it is removed in B11). Single images by hand:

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

- Images of `qopt-api`, `qopt-ingest` and `qopt-worker` (the script picks them up once their modules are in the
  root `pom.xml`); each service must set `management.server.port=8081` and expose health on it, or override
  `MANAGEMENT_PORT`/`HEALTHCHECK_PATH`.
- `qopt-worker` needs the Docker socket (ADR 0017); running as uid 10001, it needs the socket's group added in the
  compose file (`group_add`).
- `spring-boot-jarmode-tools` stays in the image's `lib/` (Spring Boot adds it by default); removing it would need a
  `pom.xml` change.
- No push to a registry, no multi-architecture build, base images pinned by tag, not by digest (B16).
- The compose stack, the production compose file, `.env.example` and the idle memory of the Java services (rest of
  B13).
