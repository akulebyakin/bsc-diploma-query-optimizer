# Containerization

Level: System. Evidence for the EHU criterion "Containerization" (diploma application, row 4: Docker Compose for the
platform; isolated database copies in containers for verification). This folder describes and measures what exists;
the decisions are ADR [0017](../decisions/0017-three-services-and-a-migration-job.md) (services and the migration
job), [0023](../decisions/0023-observability-stack.md) (observability),
[0024](../decisions/0024-quality-gates-and-dependency-scanning.md) (image scan) and
[0025](../decisions/0025-deployment-on-hetzner-with-coolify.md) (images, registry, Coolify).

| File | Contents |
|---|---|
| [`images.md`](images.md) | the five platform images and the official images: purpose, base and why, size, optimizations |
| [`containers.md`](containers.md) | every service of the local, production and observability files: role, ports, volumes, health check, limits, networks; debugging |
| [`env-vars.md`](env-vars.md) | environment variables grouped by container (from `.env.example` and the compose files) |
| [`diagrams.md`](diagrams.md) | containers, networks and ports; build, push and deployment pipeline |
| [`resources.md`](resources.md) | minimum RAM and CPU for a developer machine and the 8 GB VM budget |
| [`metrics.md`](metrics.md) | measured build times, sizes before and after optimization, cold start, `docker stats`; raw output in [`metrics/`](metrics/) |

## Launch

The instructions are not repeated here:

- developer machine, step by step: [`docs/run-locally.md`](../run-locally.md);
- full stack, images, production file and runbook: [`docs/backend/deployment.md`](../backend/deployment.md)
  (sections 4, 7, 8 and 11).

Short form, from the repository root (Docker with Compose v2):

```bash
scripts/docker/generate-env.sh > .env.new && mv .env.new .env
```

```bash
docker compose up -d --build
```

Then open http://localhost:8088 (SPA and API on one origin) and http://localhost:8180 (Keycloak). Observability:
`docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d`. Check everything at once with fresh
secrets and tear it down afterwards: `scripts/docker/stack-smoke.sh` (needs the images of
`scripts/docker/build-images.sh`).

## Criterion map

"How to verify" gives a command or a file to read; "State" is honest about what is missing. The list of items comes
from the criterion as the owner received it (minimum, maximum for a high grade, restrictions); the university folder
holds no separate text for this criterion.

### Minimum

| Item | Where implemented | How to verify | State |
|---|---|---|---|
| Private repository, read access for the expert (`id23cat`) | GitHub settings | GitHub: Settings → Collaborators | **owner task**: on 2026-12-03 the repository is **public** (`gh api repos/akulebyakin/bsc-diploma-query-optimizer` → `"private": false`); collaborator access could not be read from here |
| README with launch instructions and this table | this file; root [`README.md`](../../README.md) links here | read this file | done |
| Dockerfiles | [`docker/java-service.Dockerfile`](../../docker/java-service.Dockerfile) (four Java modules), [`qopt-web/Dockerfile`](../../qopt-web/Dockerfile) | `scripts/docker/build-images.sh` | done |
| `.dockerignore` | [`.dockerignore`](../../.dockerignore) (context = repository root, only Maven inputs), [`qopt-web/.dockerignore`](../../qopt-web/.dockerignore) | read; `docker build` sends a context without `docs/`, `.git`, `node_modules`, `.env` | done |
| `docker-compose.yml` | [`docker-compose.yml`](../../docker-compose.yml) (local), [`docker-compose.observability.yml`](../../docker-compose.observability.yml), [`deploy/compose.prod.yml`](../../deploy/compose.prod.yml), [`deploy/compose.observability.yml`](../../deploy/compose.observability.yml), [`docker-compose.debug.yml`](../../docker-compose.debug.yml) | `docker compose config -q`; `scripts/docker/stack-smoke.sh` | done |
| `.env.example` | [`.env.example`](../../.env.example) (names only) | read; `scripts/docker/generate-env.sh` fills every secret | done |
| Image descriptions | [`images.md`](images.md) | read; `docker image inspect qopt-api:<tag>` (labels, user, health check) | done |
| Container descriptions | [`containers.md`](containers.md) | read; `docker compose config` | done |
| List of environment variables | [`env-vars.md`](env-vars.md) | compare with `.env.example` | done |
| Architecture diagram | [`diagrams.md`](diagrams.md); C4 view in [`architecture.md`](../backend/architecture.md) section 3 | read (Mermaid renders on GitHub) | done |
| Minimum RAM and CPU | [`resources.md`](resources.md) | read; numbers from [`metrics.md`](metrics.md) | done |
| No secrets in the repository or images | `${VAR:?}` for every secret (no defaults); `.env` git-ignored and in `.dockerignore`; proxy CA only as a BuildKit secret mount; gitleaks config [`.gitleaks.toml`](../../.gitleaks.toml) | `gitleaks detect --config .gitleaks.toml`; `docker history --no-trunc qopt-api:<tag>` shows no secret | done for this branch (gitleaks run before push, see `LOG.md`); the CI job `secret-scan` is still non-blocking (`criterion-status.md`) |

### Maximum (high grade)

| Item | Where implemented | How to verify | State |
|---|---|---|---|
| Measured build time | [`scripts/docker/measure-images.sh`](../../scripts/docker/measure-images.sh), [`metrics.md`](metrics.md) section 2 | rerun the script; raw `metrics/<date>-<sha>/build-times.tsv` | done (cloud build container; see limitations in `metrics.md`) |
| Image sizes before and after optimization | `metrics.md` section 3; unoptimized variant = build stage only (`--target build`), never used by compose | raw `sizes.tsv` | done |
| Cold start of the whole stack | `metrics.md` section 4 | raw `cold-start-*.tsv` | done (app stack, and app plus observability) |
| Runtime usage | `metrics.md` section 5 (`docker stats` idle, during and after a short load) | raw `stats-*.tsv` | done; not measured on the Hetzner VM (nothing deployed) |
| Multi-stage builds, small runtime bases | both Dockerfiles: JDK → JRE on Alpine; Node → nginx Alpine slim; Spring Boot layers | `images.md` | done |
| Non-root containers | uid 10001 (Java), uid 101 (nginx) | `docker image inspect -f '{{.Config.User}}' qopt-api:<tag>` | done for the five own images |
| Health checks | Dockerfiles (`HEALTHCHECK`) and compose; Alloy added 2026-12-03; `qopt-migrate` is a job without one (justified in `containers.md` section 4) | `docker compose ps` | done |
| Memory and CPU limits | `deploy.resources.limits` in all three compose files (CPU limits added 2026-12-03); replay containers `QOPT_REPLAY_MEMORY`/`QOPT_REPLAY_CPUS` | `docker stats` (limit column); `metrics.md` | done |
| Log rotation | `json-file`, 10 MB × 3, every service | `docker inspect -f '{{.HostConfig.LogConfig}}' <container>` | done |
| Graceful stop | `stop_grace_period` 30 s Java, 60 s postgres, kafka, keycloak; exec-form entry points | `containers.md` section 4 | done |
| Named networks | `frontend`, `backend`, `data`, `observability` | `docker network ls`; `containers.md` section 2 | done; none `internal:` (reason in `containers.md`) |
| Image vulnerability scan | [`scripts/ci/scan-images.sh`](../../scripts/ci/scan-images.sh) (Trivy, HIGH/CRITICAL with a fix), nightly job `image-scan`, [`.trivyignore.yaml`](../../.trivyignore.yaml) with reason and expiry | `scripts/ci/scan-images.sh` | local run passed on 2026-12-03 after the Alpine upgrade (`metrics.md` section 6); nightly still red until this branch is on `main` |
| Registry, tags, rollback | `deploy.yml` pushes `:SHA` and `:main` to GHCR (no `latest`); `rollback.yml` | `diagrams.md` section 2 | done (push); Coolify deployment is an owner task (`deployment.md` 11.1) |
| Registry clean-up | [`scripts/docker/cleanup-ghcr.sh`](../../scripts/docker/cleanup-ghcr.sh): dry run by default, keeps `:main` and the newest N SHA tags | `GITHUB_TOKEN=... scripts/docker/cleanup-ghcr.sh` | done; manual only, not in CI; checked against a local API stub, not against GHCR |
| Debug set-up | [`docker-compose.debug.yml`](../../docker-compose.debug.yml), JDWP of `qopt-api` on `127.0.0.1:5005` | `containers.md` section 5 | done |

### Restrictions

| Restriction | How it is met | Leftover |
|---|---|---|
| No secrets in images, layers or the repository | secrets only at run time from `.env` / Coolify; build-time CA as `--mount=type=secret` | none known |
| No `latest`, reproducible versions | every image pinned by version tag; Keycloak also by digest; own images by commit SHA | base images are pinned by tag, not digest; `apk upgrade` (Trivy fix) makes the runtime layer depend on the build date (`images.md` section 1) |
| Least privilege | non-root own images; no published ports in production; loopback-only ports locally; read-only mounts for configuration, snapshots and Alloy's socket | `qopt-worker` mounts the Docker socket read-write (root-equivalent on the host; stated limitation of ADR 0025, needed to start replay containers); no `read_only` root file system or `cap_drop` yet |
| Isolated database copies for verification | one `postgres:18.0` container per job with memory and CPU limits, removed afterwards (ADR 0005) | the replay runs on Docker's default bridge, not on a named network |

## Registry clean-up

`deploy.yml` pushes two tags per green commit of `main`, so GHCR keeps growing. `scripts/docker/cleanup-ghcr.sh`
lists every version of the five packages and what it would do; only `--apply` deletes:

```bash
GITHUB_TOKEN="$(gh auth token)" scripts/docker/cleanup-ghcr.sh            # dry run, keep main + 10 newest SHA tags
KEEP=20 GITHUB_TOKEN=... scripts/docker/cleanup-ghcr.sh --apply qopt-api  # delete, one package
```

It keeps the version tagged `main`, the newest `KEEP` SHA-tagged versions (the rollback window of `rollback.yml`),
every version with another tag, and untagged versions (they can be the platform manifests or attestations of a kept
image) unless `--include-untagged`. The token needs `read:packages`, and `delete:packages` for `--apply`. CI does not
run it.

## Layer cache note

`docker/java-service.Dockerfile` copies the whole context before `./mvnw package` and keeps the Maven repository in a
BuildKit cache mount (`/root/.m2`), so dependencies are not downloaded again after a source change, but the reactor is
compiled again. Copying the Maven wrapper and the `pom.xml` files first (with `dependency:go-offline` in its own
layer) was not done: it would save only the dependency resolution, which the cache mount already avoids, while it
needs every module's `pom.xml` listed in the Dockerfile. The measured "change" builds (`metrics.md` section 2) show where
the time goes. Distroless was not chosen: the `service` target's health check runs `wget` from Alpine's BusyBox, and a
distroless JRE has no shell or `wget` (a Java health-check client would add code to every service).
