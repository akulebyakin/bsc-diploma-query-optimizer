# Images

Level: System. Sizes are from the measurement run of 2026-12-03 (images of commit `2ced2dc`) ([`metrics.md`](metrics.md) section 3, raw
[`sizes.tsv`](metrics/2026-12-03-2ced2dc569fe/sizes.tsv)): "size" is `docker image inspect .Size` on the build host, "compressed" is
`docker save | gzip`, close to what a pull transfers.

## 1. Platform images (built from this repository)

| Image | Dockerfile, target | Purpose | Runtime base | Size | Compressed | User | Health check |
|---|---|---|---|---|---|---|---|
| `qopt-api` | `docker/java-service.Dockerfile`, `service` | JSON API, backend for frontend | `eclipse-temurin:25.0.5.1_2-jre-alpine` | 549.1 MB | 186.2 MB | 10001 | `wget :8081/actuator/health` |
| `qopt-ingest` | same, `service` | collector endpoint | same | 459.5 MB | 143.8 MB | 10001 | same |
| `qopt-worker` | same, `service` | analysis, replay verification | same | 483.1 MB | 154.6 MB | 10001 | same |
| `qopt-migrate` | same, `job` | Flyway migrations, then exit | same | 355.8 MB | 94.2 MB | 10001 | none (`HEALTHCHECK NONE`, a job) |
| `qopt-web` | `qopt-web/Dockerfile` | SPA on nginx, CSP, `/healthz` | `nginx:1.30.8-alpine-slim` | 42.3 MB | 12.1 MB | 101 | `wget /healthz` |

Registry names: `ghcr.io/akulebyakin/qopt-<module>:<12-character commit SHA>` and `:main` (`deploy.yml`); the five
packages are public since the first deployment on 2026-12-07 (`deployment.md` section 11.8), so a pull needs no login; locally
`qopt-<module>:<SHA>` from `scripts/docker/build-images.sh`. Labels on every image: `org.opencontainers.image.title`,
`.source`, `.revision` (full commit SHA).

### Java images (`docker/java-service.Dockerfile`)

One Dockerfile for the four Spring Boot modules (build argument `MODULE`), so all four are built and hardened the same
way ([`deployment.md`](../backend/deployment.md) section 2 has the details).

- **Build stage** `eclipse-temurin:25.0.5.1_2-jdk` (Ubuntu): first the Maven wrapper and all POMs with the
  dependencies downloaded (`dependency:go-offline`, then the package lifecycle on the POMs alone), then the sources and
  `./mvnw -o -pl $MODULE -am -DskipTests package`; tests run in CI, not in the image build. The executable jar is split with
  `java -Djarmode=tools -jar app.jar extract --layers`.
- **Runtime base: Temurin 25 JRE on Alpine.** Why: Java 25 is the platform's JDK (CONTEXT.md); the JRE leaves out the
  compiler and tools, Alpine keeps the operating system small, and Eclipse Temurin is an official Docker image with
  regular updates. Distroless was not chosen because the health check uses BusyBox `wget` (a distroless JRE has no shell
  or `wget`). No custom base image: it would need its own update and scan process.
- **Optimizations.**
  1. Multi-stage: no JDK, Maven, sources or `target/` in the runtime image (section 3: before and after).
  2. Spring Boot layers copied from the least to the most frequently changed (`dependencies`, `spring-boot-loader`,
     `snapshot-dependencies`, `application`): after a code change only the last layer is new, so a push or pull moves
     only that layer.
  3. Dependency layer in the build stage: it depends only on the POMs and the wrapper, so a source change reuses it
     and downloads nothing; the build after it runs offline, so a dependency missing from the layer fails the build.
     The Maven repository stays in the build stage and never reaches the runtime image.
  4. Heap as 50 % of the container limit (`-XX:MaxRAMPercentage=50.0`), `-XX:+ExitOnOutOfMemoryError` so that compose
     restarts a broken JVM instead of keeping it alive (B17 load test, `docs/testing/load/README.md`).
  5. Non-root user `qopt` (uid/gid 10001), no login shell, no home directory.
  6. **Alpine security updates (`apk upgrade --no-cache`, since 2026-12-03).** The nightly Trivy scan (ci run
     [47006614567](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567)) failed on all
     five images: busybox CVE-2026-140044 (fixed in 1.37.0-r32) and openssl CVE-2026-107494 (3.5.10-r0) and
     CVE-2026-124709 (3.5.9-r2). The base tags (`eclipse-temurin:25.0.5.1_2-jre-alpine`, `nginx:1.30.8-alpine-slim`)
     still shipped busybox 1.37.0-r31 and openssl 3.5.9-r1 on 2026-12-03 (checked in the pulled images), while the
     Alpine 3.24 repository had the fixes, so the runtime stage upgrades the installed packages. Trade-off: the runtime
     layer depends on the day of the build; the revision label and the scan of each built image keep it traceable.
     Behind a TLS-intercepting proxy, `apk` trusts the proxy CA from the build secret `extra_ca` for that one command;
     nothing of it stays in a layer.
- **Target `job`** for `qopt-migrate`: the same runtime without a health check (it exits after the migrations).

### Web image (`qopt-web/Dockerfile`)

- **Build stage** `node:22.23.5-alpine`: `npm ci` (npm cache mount), `npm run build` with the mock API switched off;
  source maps deleted; the build fails if the mock service worker is present; the hashes of the inline script go into
  the content security policy.
- **Runtime base `nginx:1.30.8-alpine-slim`.** Why: only static files and a few headers are served; the slim Alpine
  variant has no Perl or njs modules. `nginxinc/nginx-unprivileged` was the first choice, but its newest tag had 9
  HIGH/CRITICAL findings on 2026-11-25 (`deployment.md` section 3), so the official image is made unprivileged the same
  way (no `user` directive, pid file in `/tmp`, uid 101, port 8080).
- **Optimizations.** Multi-stage (no Node, `node_modules` or sources at run time); `.dockerignore` keeps tests, reports
  and `node_modules` out of the context; gzip for text assets; immutable cache headers for hashed assets; `apk upgrade`
  as for the Java images, but with `--ignore nginx` (the nginx package comes from nginx.org; without the flag apk
  replaced it with Alpine's package of the same version, whose layout has no `/etc/nginx/conf.d`, and the build failed); logs to stdout/stderr through the base image's links (checked by the build).

## 2. Official images used by the compose files

| Image | Used for | Why this image | Size |
|---|---|---|---|
| `postgres:18.0` | platform database; the replay containers use the same version, pinned by digest in `qopt-replay` (`ContainerSettings`) | PostgreSQL 18 is the platform's and the targets' database (CONTEXT.md); Debian variant, as the replay copies | 643.0 MB |
| `apache/kafka:4.1.1` | event broker | the Apache project's own image; KRaft without ZooKeeper (ADR 0018) | 666.5 MB |
| `redis:8.2.2-alpine` | sessions, caches | official, Alpine variant | 100.1 MB |
| `keycloak/keycloak:26.8.2@sha256:7e66…` | identity provider | official; pinned by digest, the realm check script verifies against it | 750.2 MB |
| `traefik:v3.6.2` | local reverse proxy | the same proxy as Coolify; 3.5.3 could not talk to Docker 29 | 239.6 MB |
| `prom/prometheus:v3.5.0` | metrics | official | 439.8 MB |
| `prom/alertmanager:v0.28.1` | alerts to Telegram | official | 110.2 MB |
| `grafana/grafana:12.1.0` | dashboards | official | 959.9 MB |
| `grafana/loki:3.5.3` | logs | official | 165.2 MB |
| `grafana/alloy:v1.10.0` | log collection | official | 609.6 MB |
| `prometheuscommunity/postgres-exporter:v0.17.1` | PostgreSQL metrics | community standard exporter | 35.7 MB |

These images are not changed or rebuilt; they are pinned by version tag (Keycloak also by digest). The nightly Trivy
job scans only the five platform images.
