# Measurements

Level: System. Every number in this file comes from one source:

- **[M]** `scripts/docker/measure-images.sh`, raw output in
  [`metrics/2026-12-03-2ced2dc569fe/`](metrics/2026-12-03-2ced2dc569fe/): images of commit `2ced2dc` (the Dockerfiles
  measured here), run on 2026-12-03 between 16:19 and 17:03 Europe/Belgrade (`env.txt`, `env-165851.txt`,
  `run.log`);
- **[S]** `scripts/ci/scan-images.sh` on the same images ([`trivy-summary.txt`](metrics/2026-12-03-2ced2dc569fe/trivy-summary.txt));
- **[CI]** step timings of GitHub Actions runs, cited by run id.

Anything not measured says so.

- The numbers are those of commit `2ced2dc`. Later commits on `main` (for example the query tuning assistant in
  `qopt-api`, ADR 0046) were not measured again.
- Nothing here was measured on the production VM. The only VM value is one idle `docker stats` reading of 2026-12-07
  ([`deployment.md`](../backend/deployment.md) section 11.8; summary in [`resources.md`](resources.md) section 3).
- The idle-memory table of 2026-11-25 (`deployment.md` section 10) used older limits and is not repeated here.

## 1. Set-up of the measurement [M]

| Item | Value |
|---|---|
| Host | cloud build container, 4 vCPUs (Intel Xeon @ 2.30 GHz), 15.7 GiB RAM, Linux 6.18, x86_64; **not** the Hetzner VM and not a developer laptop |
| Docker | Engine 29.9.3, Compose 5.7.1, overlayfs (containerd snapshotter), cgroup v1 |
| Network | all downloads through a TLS-intercepting HTTPS proxy (the proxy CA was passed as the BuildKit secret `extra_ca`); Docker Hub through the mirror `mirror.gcr.io` |
| Images measured | `qopt-<module>:2ced2dc569fe`, built by the script itself; working tree clean at the build (`working_tree_dirty=no`) |
| Cold start | the start phase was rerun at 16:58 against the same images after two script fixes (polling during `up`, generated Telegram chat id); `run.log` keeps the failed attempts, `env-165851.txt` describes the rerun |

What the script does is described at its top: cold build after `docker builder prune -af` and `--no-cache`, warm build
with nothing changed, "change" build after appending one comment line to one source file (`build-notes.tsv` names the
file), unoptimized variant = build stage only.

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

Reading: the cold time includes downloading every Maven and npm dependency through the proxy and, for the Java
images, importing the proxy's CA bundle into the build JDK, which a CI build without a proxy does not do; base images
were already present. A warm build with no change is about one second per image: every layer comes from the cache. After
a one-line change the Java build compiles the module and the modules it depends on again (in the Dockerfile measured
here the Maven repository was a cache mount, so nothing was downloaded); only the last Spring Boot layer (`application`) of the runtime image is
new. "Unoptimized" build times in `build-times.tsv` (`unopt`) were taken with a warm cache and only serve the size
comparison.

**Dependency layer, 2026-12-14 [M]** (after the review of the Dockerfile; developer laptop, Docker 29.5.2 in a
Colima VM with 4 CPUs and 8 GB, no proxy, base images present; one run each, `qopt-api`). The build stage now copies
the wrapper and the POMs, downloads the dependencies in its own layer and builds offline after `COPY . .`. Cold build
of the dependency layer: 143 s; offline package step after it: 8 s. After a one-line change in a `qopt-api` source
file: the dependency layer came from the cache (`CACHED`), no artifact was downloaded, whole build 12.4 s. Sizes and the
other numbers of this page were not measured again.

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

Durations are `completed_at - started_at` of the step (GitHub API, read on 2026-12-03). The 9-11 s runs built a commit
whose layers were already cached; the others followed source changes. Not measured: a cold build on the CI runner.

## 3. Image size before and after optimization [M]

"Before" is the build stage of the same Dockerfile (`--target build`), tagged `qopt-<module>:unoptimized-build-stage`:
the image a single-stage Dockerfile would ship (JDK or Node, sources, build output, `node_modules` for the web).
It is built only for this comparison and never used by compose. It still **understates** a naive single-stage image:
the Maven and npm caches are cache mounts and are not in any layer. Sizes in MB (10^6 bytes).

| Image | Before: size | After: size | Reduction | Before: compressed | After: compressed | Reduction |
|---|---|---|---|---|---|---|
| `qopt-migrate` | 656.1 | 355.8 | 46 % | 177.9 | 94.2 | 47 % |
| `qopt-api` | 1,298.1 | 549.1 | 58 % | 480.1 | 186.2 | 61 % |
| `qopt-ingest` | 893.4 | 459.5 | 49 % | 291.0 | 143.8 | 51 % |
| `qopt-worker` | 1,005.4 | 483.1 | 52 % | 341.8 | 154.6 | 55 % |
| `qopt-web` | 911.2 | 42.3 | 95 % | 150.8 | 12.1 | 92 % |
| **Total** | **4,764.2** | **1,889.8** | **60 %** | **1,441.6** | **591.0** | **59 %** |

"Size" is `docker image inspect .Size`, "compressed" is `docker save | gzip` (close to a registry transfer). Of the Java
images, 314.1 MB (76.9 MB compressed) is the shared base `eclipse-temurin:25.0.5.1_2-jre-alpine`, stored once on a
host; the rest is the application with its dependencies. Of `qopt-web`, 29.1 MB is `nginx:1.30.8-alpine-slim`.
Bases and the official images of the compose files: `sizes.tsv` and [`images.md`](images.md).

Comparison with the earlier figure: `qopt-migrate` was 343 MB on 2026-11-25 (`b28bb8c`, `deployment.md` section 5) and
is 355.8 MB now; the two runs used different Docker set-ups and migrations were added since, so the difference is not
attributed to any one change. `qopt-web` was 31.3 MB then and is 42.3 MB now (the SPA grew; `apk upgrade` adds the
upgraded packages as a layer).

## 4. Cold start of the whole stack [M]

From `docker compose up -d --no-build` on fresh volumes (new project name, new database, new Kafka log) until
`qopt-migrate` has exited 0 and every other container reports `healthy`; images present locally; polling once per
second, so the times have about one second of resolution. One run each.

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

`qopt-api` is last because it waits for Keycloak to be healthy (`depends_on`), and Keycloak needs about 45 s to start
and import the realm. Source: `cold-start-app.tsv`, `cold-start-observability.tsv`. Not measured: a cold start that
includes pulling the images (depends on the network), and a timed start on the Hetzner VM (`deployment.md` section
11.8 only notes that a deployment recreates every container and takes about 3 minutes).

## 5. Runtime usage [M]

`docker stats --no-stream`. "Idle" = 60 s after the stack became ready. "After load" = right after a short load
through the reverse proxy: 500 ingest batches (`POST /api/v1/ingest/batches`, all 202), 500 SPA pages (all 200) and 500
`GET /api/v1/session` without a session (all 204), 8 in parallel, 8.2 s in total (`load-app.tsv`). Memory in MiB;
limits from the compose files.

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

Peak CPU in the samples during the load (`stats-load-samples-app.tsv`): `qopt-ingest` 164.9 % (of its 2.0 CPU limit),
`kafka` 98.6 %, `qopt-api` 44.3 %, `qopt-worker` 41.0 %, `proxy` 36.6 %, `postgres` 22.5 %. The sampler took only three
samples in 8.2 s (one `docker stats` call takes about 2 s), so short peaks can be missed.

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

Reading: idle, the platform uses 45 % of the sum of its memory limits; Keycloak is closest to its limit (78 %) and
did not grow under this load; Kafka took the most CPU right after the ingest burst. The load is short and light: it
shows that the limits hold for a burst of ingest and page traffic, not the behaviour under sustained load (that is the
B17 load test, `docs/testing/load/README.md`). Not measured here: a replay container during a verification
(its limits, 1 GB and 2 CPUs, are set by `qopt-worker`; the system test ran one verification to `DONE`, without
`docker stats`), and a load on the Hetzner VM (one idle reading exists: `resources.md` section 3).

## 6. Image scan [S]

`scripts/ci/scan-images.sh` on the five images: **all passed** (Trivy 0.76.1, database updated 2026-12-03 13:06 UTC;
gate: HIGH and CRITICAL findings with a fixed version). Before the change, the nightly run
[47006614567](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47006614567) failed on all five
images with busybox CVE-2026-140044 and openssl CVE-2026-107494, CVE-2026-124709 (Alpine 3.24.4 packages of the base
images); `apk upgrade` in the runtime stages removes them ([`images.md`](images.md) section 1). `qopt-worker` also had
CVE-2026-54428 in `httpcore5-h2` shaded inside docker-java 3.7.1, the latest release; it is accepted in
`.trivyignore.yaml` with a reason and the expiry 2027-02-28, like CVE-2026-54399 from the same jar.

Nightly job `image-scan (Trivy)` of the workflow `ci` after the change reached `main` (PR 261, merged 2026-12-04; read
from the GitHub API on 2026-12-07):

| Scheduled run | Commit | Job `image-scan (Trivy)` | Whole run |
|---|---|---|---|
| [47512163347](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47512163347) (2026-12-05) | `75feba2` | failed: Trivy could not acquire its cache or database lock (job log); not a finding | failed |
| [47639759288](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/47639759288) (2026-12-06) | `a974747` | **success** (step "Build and scan every image", 10:49-10:55 UTC) | failed, because of the jobs `java` and `dependency-scan`, not the scan |

No later scheduled run existed on 2026-12-07 when this was read; the `ci` runs on pushes to `main` do not include the
nightly jobs.

## 7. Rerun

```bash
scripts/docker/measure-images.sh
```

Behind a TLS-intercepting proxy, pass the proxy like `build-images.sh` (`DOCKER_BUILD_ARGS`, `BUILD_MAVEN_OPTS`).
`PHASES`, `STACKS`, `QOPT_IMAGE_TAG`, `IDLE_SECONDS`, `LOAD_REQUESTS` select parts; see the script header. Warning: the
build phase runs `docker builder prune -af`, which empties the BuildKit cache of the whole Docker host.
