# Containerization

Level: System. Evidence for the EHU criterion "Containerization" (diploma application, row 4). Decisions: ADR 0017, 0023, 0024, 0025 in
[`docs/decisions/`](../decisions/).

State on 2026-12-07 (`main` at `26f8d3b`):

| | Value | Source |
|---|---|---|
| Repository | public: readable without an access grant, also for `id23cat` | `gh repo view --json visibility` |
| Deployment | https://qopt.kulebiakin.com, Hetzner VM (4 vCPU, 8 GB), Coolify | [`deployment.md`](../backend/deployment.md) section 11.8 |
| CI | workflow `ci` green on `main`: runs [47728993333](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47728993333), [47734741738](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47734741738) | GitHub Actions |
| Measured (2026-12-03, build container) | build 337 s cold, 6 s warm; sizes −60 %; cold start 61.6 s; 1,930 MiB idle | [`metrics.md`](metrics.md) |

## 1. Criterion map: what the expert asked for

| Asked | Where implemented | How to check |
|---|---|---|
| README with launch instructions and this table | this file | section 2 |
| Dockerfile for each service | [`docker/java-service.Dockerfile`](../../docker/java-service.Dockerfile) (one file for the four Java modules, build argument `MODULE`), [`qopt-web/Dockerfile`](../../qopt-web/Dockerfile) | `scripts/docker/build-images.sh` |
| `.dockerignore` | [`.dockerignore`](../../.dockerignore), [`qopt-web/.dockerignore`](../../qopt-web/.dockerignore) | read |
| `docker-compose.yml` | [`docker-compose.yml`](../../docker-compose.yml) (local); production [`deploy/compose.prod.yml`](../../deploy/compose.prod.yml) | `docker compose config -q` |
| `.env.example` | [`.env.example`](../../.env.example) (names, no values) | `scripts/docker/generate-env.sh` fills it |
| Each image: purpose, base and why, size, optimizations | [`images.md`](images.md) | `docker image inspect qopt-api:<tag>` |
| Each container: role, ports, volumes, variables, health check, limits | [`containers.md`](containers.md), [`env-vars.md`](env-vars.md) | `docker compose ps`, `docker stats` |
| List of environment variables | [`env-vars.md`](env-vars.md) | compare with `.env.example` |
| Container architecture diagram | section 3; full version and build pipeline in [`diagrams.md`](diagrams.md) | renders on GitHub |
| Minimum RAM and CPU | [`resources.md`](resources.md): 4 CPUs, 6.5 GB for Docker | read |
| Build time, sizes before and after, cold start, usage | [`metrics.md`](metrics.md) sections 2-5; raw output in [`metrics/`](metrics/) | `scripts/docker/measure-images.sh` |
| No keys or passwords in the repository | `${VAR:?}` without defaults; `.env` git-ignored | CI job `secret-scan` (gitleaks, full history, blocking), green in the runs above |

## 2. Run

Needs Docker with Compose v2. From the repository root:

```bash
scripts/docker/generate-env.sh > .env.new && mv .env.new .env   # random secrets, git-ignored
docker compose up -d --build                                    # 10 services
```

- Application: http://localhost:8088; Keycloak: http://localhost:8180.
- With observability: `docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d`.
- Smoke check with fresh secrets: `scripts/docker/build-images.sh && scripts/docker/stack-smoke.sh`.
- Details: [`run-locally.md`](../run-locally.md); production: `deployment.md` section 11.

## 3. Architecture

Simplified. Ports, volumes and the image pipeline: [`diagrams.md`](diagrams.md).

```mermaid
flowchart LR
    user["Browser, collector"] --> proxy
    user -->|"sign-in"| keycloak
    subgraph frontend["network frontend"]
        proxy["proxy (Traefik)"] --> web["qopt-web"]
        keycloak["keycloak"]
    end
    proxy --> api["qopt-api"]
    proxy --> ingest["qopt-ingest"]
    subgraph backend["network backend"]
        kafka[["kafka"]]
    end
    subgraph data["network data"]
        postgres[("postgres")]
        redis[("redis")]
        migrate["qopt-migrate (job)"]
    end
    api & ingest & worker["qopt-worker"] <--> kafka
    api & ingest & worker & keycloak & migrate --> postgres
    api & ingest --> redis
    api --> keycloak
    worker -->|"Docker socket"| replay[("replay postgres:18.0, one per job")]
    obs["network observability: prometheus, alertmanager, grafana, loki, alloy, postgres-exporter"] -.->|"metrics, logs"| api & ingest & worker & postgres
```

## 4. Detailed requirements

### Minimum

| Requirement | Evidence | State |
|---|---|---|
| No secrets in images or commits, no default passwords | section 1; run-time variables only; proxy CA as a BuildKit secret mount | yes |
| Layers ordered by change frequency | runtime: Spring Boot layers, `application` last; web: `package*.json` and `npm ci` before the sources | yes: the Java build stage copies the Maven wrapper and the POMs, downloads the dependencies, then copies the sources (section 6) |
| Settings through `ENV`, nothing hardcoded | `env-vars.md` | yes |
| Volumes for persistent data | `qopt-metadata`, `kafka-data`, five observability volumes | yes; no upload volume (no file upload exists; database copies come from a read-only host folder) |
| `EXPOSE` | 8080 and 8081 (Java), 8080 (web) | yes |
| Size below 1 GB (backend), 500 MB (frontend) | 356-549 MB; 42.3 MB | yes |
| Multi-stage, no package cache, no build tools | both Dockerfiles; `apk upgrade --no-cache`; Maven repository only in the build stage, npm cache as a BuildKit cache mount; JRE and nginx only | yes |
| Non-root (`USER`) | uid 10001 (Java), 101 (nginx) | yes for the five own images |
| Versioned images, no `latest` | version tags; own images by commit SHA | yes; bases by tag, not digest (Keycloak by digest) |
| All services start with `docker compose up`, `depends_on` | health and completion conditions | yes; CI job `system` |
| Isolated networks (maximum: network policies) | `frontend`, `backend`, `data`, `observability` | partly: `data` is `internal:` in production; locally none is, and Coolify's own network still gives egress (`containers.md` section 2) |
| `.env`, `.env.example` | section 1 | yes |

### Maximum

| Requirement | Evidence | State |
|---|---|---|
| Custom base image | reason in `images.md` | no |
| No rebuild when code is unchanged | warm build 1.0-1.3 s per image (`metrics.md` section 2) | yes |
| Clean-up of old images | [`scripts/docker/cleanup-ghcr.sh`](../../scripts/docker/cleanup-ghcr.sh) (section 6) | yes: weekly workflow [`cleanup-images.yml`](../../.github/workflows/cleanup-images.yml), keeps `main` and 20 SHA tags; deletes only after the owner sets `GHCR_CLEANUP_APPLY=true`, dry run before; not yet run in Actions |
| Distroless or Alpine; caching strategy documented | Alpine JRE, nginx Alpine slim; `images.md`, section 6 | yes |
| Health check for each container | Dockerfiles and compose | yes; `qopt-migrate` is a job without one |
| Memory and CPU limits | `deploy.resources.limits` in every file; replay 1 GB, 2 CPUs | yes |
| Graceful shutdown, restart policy | `stop_grace_period`, exec-form entry point; `unless-stopped` (`containers.md` section 4) | yes |
| JSON logs | Spring Boot services: ECS JSON on stdout; rotation 10 MB × 3 | partly: Spring Boot services and the nginx access log in ECS JSON; nginx error log and the official images in plain text |
| Compose files for dev, test, prod | local and production files | partly: no test file; CI runs the local file with the production images |
| Override files | [`docker-compose.debug.yml`](../../docker-compose.debug.yml), [`docker-compose.observability.yml`](../../docker-compose.observability.yml), [`deploy/compose.observability.prod.yml`](../../deploy/compose.observability.prod.yml) | yes |
| Secrets management | Docker secret for the Telegram token; all others are variables from `.env` or Coolify | partly: no vault |
| Prometheus, centralized logs | Prometheus, Alertmanager, Grafana; Alloy to Loki ([`observability.md`](../backend/observability.md)) | yes |
| Debug mode | JDWP of `qopt-api` on `127.0.0.1:5005` (section 6) | yes |
| Container performance metrics | `docker stats` runs in `metrics.md` section 5; one reading on the VM | partly: no container exporter in Prometheus |
| Image vulnerability scan | Trivy, nightly job `image-scan`, [`.trivyignore.yaml`](../../.trivyignore.yaml) | job green in the nightly run of 2026-12-06 (`metrics.md` section 6); own images only |
| Registry, tags, rollback | `deploy.yml` pushes `:SHA` and `:main` to GHCR; `rollback.yml` | yes |

### Restrictions

| Restriction | How it is met | Leftover |
|---|---|---|
| No `--privileged`, no root | not used; no published ports in production, loopback only locally | `qopt-worker` mounts the Docker socket read-write (root-equivalent on the host, ADR 0025); `cap_drop: [ALL]`, `no-new-privileges` and `read_only` only for the own images, Redis and the local Traefik (`containers.md` section 6) |
| No private images in public registries | the repository and the five GHCR packages are public; the images hold no secret | none |
| No `COPY . .` without filtering | both contexts filtered by `.dockerignore` | `COPY . .` is used in both build stages, after the dependency layer |
| No images with known CVEs | Trivy gate on HIGH and CRITICAL with a fix | two accepted CVEs with expiry; official images not scanned |
| Isolated database copies (diploma application) | one limited `postgres:18.0` container per job, removed afterwards (ADR 0005) | on Docker's default bridge |

## 5. Open points

- Measurements: one run each in a cloud build container; on the VM only one idle memory reading (`resources.md`
  section 3).
- Replay container memory during a verification: not measured.

## 6. Notes

### Registry clean-up

The workflow [`cleanup-images.yml`](../../.github/workflows/cleanup-images.yml) runs the script every Monday with
`KEEP=20` and the `GITHUB_TOKEN` (`packages: write`). Scheduled runs delete only when the repository variable
`GHCR_CLEANUP_APPLY` is `true`; until then they list what they would delete. A manual run deletes with the input
`apply`. By hand, dry run unless `--apply` is given:

```bash
GITHUB_TOKEN="$(gh auth token)" scripts/docker/cleanup-ghcr.sh            # dry run, keep main + 10 newest SHA tags
KEEP=20 GITHUB_TOKEN=... scripts/docker/cleanup-ghcr.sh --apply qopt-api  # delete, one package
```

It keeps `main`, the newest `KEEP` SHA tags (the rollback window) and, unless `--include-untagged`, untagged
versions. The token needs `read:packages`, and `delete:packages` for `--apply`.

### Debugging qopt-api

`docker compose -f docker-compose.yml -f docker-compose.debug.yml up -d qopt-api`, then attach to `localhost:5005`
(`containers.md` section 5).

### Layer cache

The Java build stage has a dependency layer: it copies the Maven wrapper and the POM of every reactor module, runs
`dependency:go-offline` and the package lifecycle on the POMs alone, and only then copies the sources and builds the
module offline (`-o`). A source change reuses the dependency layer from the layer cache, also on a runner without a
BuildKit cache mount, and downloads nothing; the reactor is still compiled again (`metrics.md` section 2). A POM
change rebuilds the dependency layer for all four Java images, which share it. Distroless was not chosen: the health check uses BusyBox
`wget`.
