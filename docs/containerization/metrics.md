# Measurements

Level: System. Sources of every number:

| Tag | Source |
|---|---|
| [M] | `scripts/docker/measure-images.sh`, raw output in [`metrics/2026-12-03-2ced2dc569fe/`](metrics/2026-12-03-2ced2dc569fe/): images of commit `2ced2dc`, 2026-12-03 16:19-17:03 Europe/Belgrade |
| [S] | `scripts/ci/scan-images.sh` on the same images ([`trivy-summary.txt`](metrics/2026-12-03-2ced2dc569fe/trivy-summary.txt)) |
| [CI] | step timings of GitHub Actions runs, cited by run id |

Not re-measured after `2ced2dc` (e.g. the assistant in `qopt-api`). Not measured on the production VM except one idle
`docker stats` reading of 2026-12-07 ([`resources.md`](resources.md) section 3).

## 1. Set-up of the measurement [M]

| Item | Value |
|---|---|
| Host | cloud build container, 4 vCPUs (Intel Xeon @ 2.30 GHz), 15.7 GiB RAM, Linux 6.18, x86_64; **not** the Hetzner VM and not a developer laptop |
| Docker | Engine 29.9.3, Compose 5.7.1, overlayfs (containerd snapshotter), cgroup v1 |
| Network | all downloads through a TLS-intercepting HTTPS proxy (the proxy CA was passed as the BuildKit secret `extra_ca`); Docker Hub through the mirror `mirror.gcr.io` |
| Images measured | `qopt-<module>:2ced2dc569fe`, built by the script itself; working tree clean at the build (`working_tree_dirty=no`) |
| Cold start | the start phase was rerun at 16:58 against the same images after two script fixes (polling during `up`, generated Telegram chat id); `run.log` keeps the failed attempts, `env-165851.txt` describes the rerun |

Phases (script header): cold build after `docker builder prune -af` + `--no-cache`; warm build; "change" build after one
comment line in one source file (`build-notes.tsv`); unoptimized = build stage only.

## 2. Build time [M]

Seconds, one run each (no repetitions, so no spread can be given).

| Image | Cold (`--no-cache`, empty BuildKit cache) | Warm, nothing changed | One source line changed |
|---|---|---|---|
| `qopt-migrate` | 64.7 | 1.3 | 37.6 |
| `qopt-api` | 87.1 | 1.3 | 45.7 |
| `qopt-ingest` | 75.8 | 1.3 | 39.0 |
| `qopt-worker` | 72.6 | 1.2 | 42.8 |
| `qopt-web` | 37.0 | 1.0 | 17.2 |
| **All five, sum** | **337.2** | **6.1** | **182.3** |

| Reading | |
|---|---|
| Cold | includes all Maven/npm downloads through the proxy and the CA import (a CI build without a proxy skips it) |
| Warm | about 1 s per image: every layer cached |
| One line changed | the module and its dependencies recompile (Maven repo in the cache mount); only the `application` layer is new |

**CI, for comparison [CI]** (self-hosted `hetzner-ci` runner with its own BuildKit cache; all five images in one step
of the `system` job, `build-images.sh`):

| Run | Step "Build the images" |
|---|---|
| [46486622580](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46486622580) (2026-11-30) | 201 s |
| [46502191748](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46502191748) (2026-11-30) | 126 s |
| [46678024443](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46678024443) (2026-12-01) | 194 s |
| [46687486514](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46687486514) (2026-12-01) | 160 s |
| [46729334968](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46729334968) (2026-12-02) | 11 s |
| [47006614567](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567) (nightly 2026-12-03) | 9 s |

`completed_at - started_at` of the step. 9-11 s = layers already cached. Not measured: a cold build on the runner.

## 3. Image size before and after optimization [M]

"Before" = the build stage (`--target build`): what a single-stage Dockerfile would ship (JDK or Node, sources,
`node_modules`). It still **understates** a naive image (Maven and npm caches are mounts). MB = 10^6 bytes.

```mermaid
xychart-beta
    title "Image size, MB (before → after)"
    x-axis [migrate, api, ingest, worker, web]
    y-axis "MB" 0 --> 1400
    bar [656.1, 1298.1, 893.4, 1005.4, 911.2]
    bar [355.8, 549.1, 459.5, 483.1, 42.3]
```

| Image | Before: size | After: size | Reduction | Before: compressed | After: compressed | Reduction |
|---|---|---|---|---|---|---|
| `qopt-migrate` | 656.1 | 355.8 | 46 % | 177.9 | 94.2 | 47 % |
| `qopt-api` | 1,298.1 | 549.1 | 58 % | 480.1 | 186.2 | 61 % |
| `qopt-ingest` | 893.4 | 459.5 | 49 % | 291.0 | 143.8 | 51 % |
| `qopt-worker` | 1,005.4 | 483.1 | 52 % | 341.8 | 154.6 | 55 % |
| `qopt-web` | 911.2 | 42.3 | 95 % | 150.8 | 12.1 | 92 % |
| **Total** | **4,764.2** | **1,889.8** | **60 %** | **1,441.6** | **591.0** | **59 %** |

"Size" = `docker image inspect .Size`; "compressed" = `docker save | gzip`. Shared base
`eclipse-temurin:25.0.5.1_2-jre-alpine` is 314.1 MB (76.9 compressed), stored once per host; `nginx:1.30.8-alpine-slim`
29.1 MB. Earlier figures (2026-11-25, other Docker set-up): `qopt-migrate` 343 MB, `qopt-web` 31.3 MB.

## 4. Cold start of the whole stack [M]

Seconds from `docker compose up -d --no-build` on fresh volumes until `qopt-migrate` exited 0 and all others are
`healthy`; images local; 1 s polling; one run.

| Service | App stack (10 services) | App + observability (16 services) |
|---|---|---|
| `postgres` | 5.7 | 4.9 |
| `redis` | 9.1 | 7.2 |
| `qopt-web` | 7.2 | 11.1 |
| `qopt-migrate` (exited 0) | 11.8 | 12.1 |
| `kafka` | 12.1 | 11.8 |
| `alertmanager` | - | 15.2 |
| `prometheus` | - | 15.4 |
| `proxy` | 19.4 | 19.4 |
| `postgres-exporter` | - | 19.9 |
| `qopt-worker` | 28.4 | 28.9 |
| `qopt-ingest` | 30.0 | 31.0 |
| `loki` | - | 32.2 |
| `alloy` | - | 38.5 |
| `grafana` | - | 42.3 |
| `keycloak` | 45.1 | 51.0 |
| `qopt-api` | 60.6 | 66.7 |
| **Whole stack ready** | **61.6 s** | **67.7 s** |

`qopt-api` is last: it waits for Keycloak (about 45 s incl. realm import). Not measured: start with image pulls; a
timed start on the VM (a deployment takes about 3 min, `deployment.md` 11.8).

## 5. Runtime usage [M]

`docker stats --no-stream`, MiB. Idle = 60 s after ready. After load = after 500 ingest batches (202), 500 SPA pages
(200), 500 `GET /session` (204), 8 parallel, 8.2 s (`load-app.tsv`).

| Container | Limit | Idle | After load | Peak during load (3 samples) | CPU idle | CPU after load |
|---|---|---|---|---|---|---|
| `keycloak` | 768 | 598.0 | 598.3 | 598.4 | 0.34 % | 0.43 % |
| `qopt-api` | 768 | 406.1 | 415.6 | 415.6 | 1.40 % | 2.03 % |
| `kafka` | 768 | 339.1 | 390.4 | 390.4 | 3.03 % | 98.60 % |
| `qopt-ingest` | 512 | 233.1 | 259.4 | 259.4 | 0.57 % | 2.36 % |
| `qopt-worker` | 512 | 197.3 | 208.9 | 208.9 | 0.82 % | 0.89 % |
| `postgres` | 512 | 130.0 | 143.6 | 143.6 | 0.02 % | 0.66 % |
| `proxy` | 256 | 17.7 | 24.6 | 25.0 | 0.00 % | 0.00 % |
| `qopt-web` | 64 | 4.6 | 4.7 | 5.0 | 0.00 % | 0.00 % |
| `redis` | 128 | 4.1 | 4.1 | 4.1 | 2.56 % | 2.60 % |
| **Total** | 4,288 | **1,930.1** | **2,049.5** | | | |

Peak CPU in 3 samples during load (short peaks can be missed): `qopt-ingest` 164.9 % (limit 2.0 CPU), `kafka` 98.6 %,
`qopt-api` 44.3 %, `qopt-worker` 41.0 %, `proxy` 36.6 %, `postgres` 22.5 %.

**Observability, idle** (`stats-idle-observability.tsv`, stack with the observability include, 60 s after ready):

| Container | Limit | Idle |
|---|---|---|
| `grafana` | 192 | 86.6 |
| `alloy` | 128 | 53.6 |
| `loki` | 256 | 47.2 |
| `prometheus` | 256 | 28.8 |
| `alertmanager` | 64 | 15.2 |
| `postgres-exporter` | 32 | 7.7 |
| **Observability only** | 928 | **239.0** |
| **Whole stack (16 containers)** | 5,216 | **2,182.9** |

Reading: idle the platform uses 45 % of its limits; Keycloak is closest (78 %) and did not grow; Kafka took the most
CPU after the burst. A short burst, not sustained load (that is B17, `docs/testing/load/README.md`). Not measured: a
replay container during a verification (1 GB, 2 CPUs), load on the VM.

## 6. Image scan [S]

**All five passed** (Trivy 0.76.1, DB 2026-12-03; gate: HIGH/CRITICAL with a fix).

| Finding | Handling |
|---|---|
| busybox CVE-2026-140044, openssl CVE-2026-107494, CVE-2026-124709 (Alpine 3.24.4 bases; nightly [47006614567](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567) failed on all five) | `apk upgrade` in the runtime stages ([`images.md`](images.md) section 1) |
| CVE-2026-54428, CVE-2026-54399 in `httpcore5-h2` shaded in docker-java 3.7.1 (latest), `qopt-worker` | accepted in `.trivyignore.yaml` with a reason, expiry 2027-02-28 |

Nightly job `image-scan (Trivy)` of the workflow `ci` after the change reached `main` (PR 261, merged 2026-12-04; read
from the GitHub API on 2026-12-07):

| Scheduled run | Commit | Job `image-scan (Trivy)` | Whole run |
|---|---|---|---|
| [47512163347](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47512163347) (2026-12-05) | `75feba2` | failed: Trivy could not acquire its cache or database lock (job log); not a finding | failed |
| [47639759288](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47639759288) (2026-12-06) | `a974747` | **success** (step "Build and scan every image", 10:49-10:55 UTC) | failed, because of the jobs `java` and `dependency-scan`, not the scan |



## 7. Rerun

```bash
scripts/docker/measure-images.sh
```

Behind a TLS-intercepting proxy, pass the proxy like `build-images.sh` (`DOCKER_BUILD_ARGS`, `BUILD_MAVEN_OPTS`).
`PHASES`, `STACKS`, `QOPT_IMAGE_TAG`, `IDLE_SECONDS`, `LOAD_REQUESTS` select parts; see the script header. Warning: the
build phase runs `docker builder prune -af`, which empties the BuildKit cache of the whole Docker host.
