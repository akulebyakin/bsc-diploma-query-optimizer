# Load tests

1. Step B17: load and stress test of the service stack (2026-11-25), below.
2. Historical: the load test of the removed `qopt-platform` (2026-11-24), at the end.

Neither is a performance requirement or a benchmark. The numbers describe one machine, one data set and one run
per configuration (AGENTS.md: targets stay proposals until measured).

## 1. Step B17: load and stress test of the service stack

ADR 0020, 0023; `docs/backend/implementation-plan.md` step B17. No production deployment exists yet, so the stack
ran locally from `docker-compose.yml` with the production images.

**Questions.** (1) Do ingest and the API read endpoints answer correctly and without errors through the reverse
proxy under a moderate constant load, and how long do the answers take? (2) Under rising load, at which point does a
guard break (error rate or p95), and what breaks? (3) Does turning virtual threads off (ADR 0020) change (1) or (2)?

### 1.1 Setup

| Item | Value |
|---|---|
| Command | `QOPT_IMAGE_TAG=ec681497cf89 VIRTUAL_THREADS=on OBSERVABILITY=1 scripts/testing/load/run.sh`, then the same with `VIRTUAL_THREADS=off` |
| Scripts | `scripts/testing/load/`: `run.sh` (stack, seed, phases, results), `api-reads.js`, `ingest.js`, `seed.js`, `lib.js` (token, batches, guards), `profiles.js`, `analyze-stress.py` (break point from the time series), `summarize.py` (tables), `grafana-screenshot.cjs` |
| Commit | scripts `d65d461`; images built from `ec68149` (`docker/java-service.Dockerfile`, `qopt-*`, `pom.xml` are identical in both). The run with virtual threads off reports "working tree with changes": the only change was the untracked results folder of the first run |
| Images | `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate`, `qopt-web` tag `ec681497cf89` (image IDs in `setup.txt`); Java heap 50 % of the container limit; limits of `docker-compose.yml` at that commit (qopt-api 768 MB, qopt-ingest and qopt-worker 512 MB, proxy 256 MB) |
| Other images | `postgres:18.0`, `apache/kafka:4.1.1`, `redis:8.2.2-alpine`, Keycloak 26.8.2 (digest pinned), `traefik:v3.6.2`, observability of `deploy/compose.observability.yml` (Prometheus 3.5.0, Grafana 12.1.0, Loki 3.5.3, Alloy 1.10.0, postgres-exporter 0.17.1) |
| Tool | k6 1.0.0 in Docker (`grafana/k6:1.0.0`), host network, through the local Traefik (`/api/v1/ingest` to qopt-ingest, `/api/` to qopt-api), as in production |
| Date | 2026-11-25; virtual threads on 10:43-11:03 UTC (folder `results/2026-11-25T1042Z-vt-on/`), off 11:06-11:21 UTC (`results/2026-11-25T1104Z-vt-off/`) |
| Machine | cloud build container: 4 vCPU Intel Xeon @ 2.30 GHz, 15 GiB, Linux 6.18.44, Docker 29.9.3 (cgroup v1); k6, all 15 containers and the observability stack on the same host. Not the Hetzner VM |
| Data | fresh stack per run (volumes removed): project `load-read` with the PetClinic batches of the system test (4 batches, 117 statements), the 20,000-owner database copy, the analysis (3 problems, 3 suggestions) and one verification run to `DONE`; project `load-ingest` with its own key for the ingest phases. Both keys created through SQL as `qopt_api` |
| Authentication | ingest: `Authorization: Bearer <project key>`; reads: client-credentials token of `qopt-scripts` from Keycloak, acting as the account `QOPT_SCRIPTS_ACCOUNT_EMAIL` (roles DEVELOPER, DBA, inserted through SQL); token requests are tagged and not counted in the endpoint rows |
| Load profile | 0 to 20 virtual users in 30 s, 20 for 120 s, down in 10 s; closed model without think time. Reads: each iteration `GET /projects/1/problems`, `/suggestions`, `/verifications`. Ingest: each iteration the four batches (`POST /api/v1/ingest/batches`) |
| Stress profile | +20 virtual users every 20 s up to 400; aborted 20 s after a cumulative guard breaks. The break point is the first 20-s window in which the error rate is >= 1 % or p95 >= 1000 ms (`analyze-stress.py` on the k6 time series) |
| Guards | failed requests < 1 %, p95 < 1000 ms per endpoint (guards for this setup, not requirements) |
| Between phases | `run.sh` waits until qopt-api, qopt-ingest, qopt-worker and PostgreSQL use < 5 % CPU each (at most 120 s) |

Raw files per run: `setup.txt` (commit, image IDs, machine, phase times), `seed.txt`, `<phase>-summary.json` (k6
summary without `setup_data`, which holds the access token of the run), `<phase>-k6-output.txt` (k6 output, warnings counted by kind), `<phase>-breakpoint.md`,
`<phase>-docker-stats.txt` and `<phase>-containers.txt` (memory after the phase, restarts), `container-events.txt`
(exits and out-of-memory kills), `prometheus-targets.txt`, `<phase>-grafana.png` (dashboard "QOPT service overview"
for the phase, scaled to half size). The k6 time series (`*-series.csv.gz`, 8-23 MB) are not in Git.

### 1.2 Results: load profile (20 virtual users)

Times in ms; error rate = share of `http_req_failed` (status not 2xx/3xx or no answer).

| Mode | Endpoint | Requests | Median | p90 | p95 | p99 | Max | Error rate |
|---|---|---|---|---|---|---|---|---|
| VT on | problems | 55,994 | 15.04 | 29.21 | 35.23 | 50.27 | 291.86 | 0.00 % |
| VT on | suggestions | 55,994 | 15.14 | 29.40 | 35.62 | 51.55 | 273.82 | 0.00 % |
| VT on | verifications | 55,994 | 12.94 | 26.03 | 31.59 | 46.13 | 276.60 | 0.00 % |
| VT on | reads together (1,049.6 req/s) | 167,983 | 14.37 | 28.30 | 34.25 | 49.60 | 291.86 | 0.00 % |
| VT on | ingest (445.7 req/s) | 71,312 | 35.48 | 60.44 | 70.98 | 98.85 | 279.17 | 0.00 % |
| VT off | problems | 53,835 | 15.34 | 31.80 | 38.47 | 54.54 | 258.30 | 0.00 % |
| VT off | suggestions | 53,835 | 15.82 | 32.82 | 39.67 | 56.16 | 256.44 | 0.00 % |
| VT off | verifications | 53,835 | 13.06 | 29.01 | 35.68 | 51.47 | 255.05 | 0.00 % |
| VT off | reads together (1,009.2 req/s) | 161,506 | 14.72 | 31.31 | 38.03 | 54.28 | 258.30 | 0.00 % |
| VT off | ingest (507.8 req/s) | 81,256 | 30.31 | 56.38 | 67.73 | 98.29 | 319.51 | 0.00 % |

"Reads together" includes the one token request of `setup()`. All checks passed (status 200 with `items`, ingest
202); no container restarted in these phases; every guard passed (k6 exit 0).

### 1.3 Results: stress profile

| Mode | Phase | Break point (first window over a guard) | What broke | Throughput before | p95 in the last window before |
|---|---|---|---|---|---|
| VT on | reads | 360-380 s, 380 users: p95 1002.5 ms, 0 errors | latency only; no error, no restart up to 400 users | 862-1,251 req/s from 20 to 360 users | 949.0 ms (360 users) |
| VT on | ingest | 300-320 s, 320 users: 1.96 % errors, then 86.96 % | the local Traefik was killed by the kernel at its 256 MB limit (11:03:27, exit 137); k6 errors `EOF`, `connection refused` | 501-558 req/s from 20 to 320 users | 655.4 ms (300 users) |
| VT off | reads | 300-320 s, 320 users: 8.89 % errors, then 100 % | **qopt-api** was killed by the kernel at its 768 MB limit (11:17:38, exit 137) | 814-1,172 req/s from 20 to 320 users | 575.2 ms (300 users) |
| VT off | ingest | 160-180 s, 180 users: 17.18 % errors | **qopt-ingest** was killed by the kernel at its 512 MB limit (11:21:17, exit 137) | 546-602 req/s from 20 to 160 users | 488.3 ms (160 users) |

Window tables: `results/*/stress-*-breakpoint.md`. With virtual threads on, the ingest phase also had single requests
of 11-21 s from 220 users on (max per window, `stress-ingest-breakpoint.md`), while p95 stayed below 720 ms up to 300 users; with
virtual threads off the maximum stayed below 1.3 s up to the break. Memory after the stress phases with virtual
threads on: qopt-api 738 MiB of 768 (96 %), qopt-ingest 490 MiB of 512 (96 %), neither killed.

### 1.4 Findings and changes on the way (exploratory runs)

Two exploratory runs before the measured ones found that the stack did not hold the load profile at all; they are
kept in `results/exploratory/` (same scripts, debugging profiles, images from `2bd4780`):

1. `2026-11-25T1016Z-api-512m-heap75`: with the limits of step B13 (qopt-api 512 MB, heap 75 % = 384 MiB, Serial GC
   chosen by the JVM for this limit) the kernel killed **qopt-api three times in 2.5 minutes** at 20 users
   (`container-events.txt`: `oom`, exit 137), and 90.65 % of the requests failed (Traefik answered 404 while no
   healthy container existed). A following run with the heap at 50 % and still 512 MB (not kept) was killed as
   well; its Actuator metrics: about 29,500 loaded classes, stable (no class leak), metaspace about 162 MiB, non-heap
   committed 183-226 MiB, heap committed 122-183 MiB, resident memory up to 510 MiB, so non-heap and native memory
   together took about 300 MiB or more.
2. `2026-11-25T1028Z-api-768m-heap50-proxy64m`: qopt-api with 768 MB and heap 50 % (via `override.yml`): no kill in
   the load profiles (resident 503-530 MiB); in the stress profile the **local Traefik was killed at its 64 MB
   limit** at 100 users.

Changes made from these measurements (commit `ec68149`): heap 50 % of the limit in `docker/java-service.Dockerfile`
(all Java services), qopt-api 768 MB in both compose files, local proxy 256 MB (`docker-compose.yml`; production
uses Coolify's Traefik). `docs/backend/deployment.md` sections 2 and 7 list the new values. In the memory budget of
`architecture.md` section 12 (8 GB VM) the three services now take 1.75 GiB (768 + 512 + 512 MiB) instead of 1.5 GB.

### 1.5 Interpretation

- **Question 1.** With 20 concurrent clients both paths answered every request correctly: reads with p95 32-40 ms,
  ingest with p95 68-71 ms. That holds for this data set (one small project) on this machine only.
- **Throughput saturates early.** From 20 users on, the request rate stayed flat (reads about 1,100 req/s, ingest
  about 550 req/s) and only latency grew with the number of users, roughly in proportion. The four shared CPUs (k6,
  15 containers, observability) were the likely limit; CPU per container was not recorded during the phases, so this
  is not shown here.
- **Question 2.** The first guard to break was latency (reads, 380 users) or a container killed at its memory limit
  (all other cases). The failed requests (status counts from the k6 time series) were 502 and 404 answers of Traefik
  and connection errors while the killed container was down; with virtual threads off, qopt-ingest also answered 401
  454 times around its restart (cause not examined). Reads with virtual threads on: 457,619 answers, all 200. The
  memory limits, not errors in the request handling, decided where the stack failed.
- **Question 3 (virtual threads).** Under the load profile the two modes differed by a few percent (reads 4 % more
  throughput with virtual threads, ingest 12 % less); with one run per mode this difference is not shown to be more
  than noise. Under the stress profile, with virtual threads off qopt-api (at 320 users) and qopt-ingest (at 180
  users) were killed at their memory limits, with virtual threads on neither was killed up to 400 and 320 users.
  A plausible cause is the stack memory of up to 200 Tomcat platform threads; it was not measured (no native memory
  tracking), so this is a hypothesis. On the other hand, with virtual threads on, ingest showed single requests of
  11-21 s above 220 users, which may be connected with `QOPT_INGEST_MAX_CONNECTIONS=200` (connections beyond the
  limit wait); also not measured.
- ADR 0020 keeps virtual threads on; these results give no reason to turn them off.

### 1.6 Limitations

- One run per configuration, all components and the load generator on one 4-CPU host; no repetition, no confidence
  interval. Do not compare with other machines or present as capacity of the Hetzner VM.
- The local Traefik is a stand-in for Coolify's proxy; its limit decided the ingest break point with virtual
  threads on.
- One small project (3 problems, 3 suggestions, 1 verification): list queries on large projects are not covered.
- The observability stack ran on the same host in both modes (same conditions, but extra load).
- Requests per iteration are fixed; no think time, no mix of browser sessions (cookie sessions of the SPA were not
  tested; reads used Bearer tokens).
- Memory after a phase is a single `docker stats` reading.

### 1.7 Rerun

```
scripts/docker/build-images.sh                      # or build the five images and set QOPT_IMAGE_TAG
QOPT_IMAGE_TAG=<tag> VIRTUAL_THREADS=on OBSERVABILITY=1 scripts/testing/load/run.sh
QOPT_IMAGE_TAG=<tag> VIRTUAL_THREADS=off OBSERVABILITY=1 scripts/testing/load/run.sh
python3 scripts/testing/load/summarize.py docs/testing/load/results/<run>   # tables again
```
Needs Docker, curl, jq, Python 3 and, for the screenshots, Node with the `playwright` package. About 20-25 minutes
per run on the machine above.

## Historical: load test of the main read endpoints of `qopt-platform` (2026-11-24)

Issue #121. **Historical:** measured on `qopt-platform`, which step B11 removed (see "Rerun"). A small, local load
test: does the platform answer its main read endpoints correctly and without errors
under a few concurrent clients, and how long do the answers take on one developer machine? It is **not** a
performance requirement and not a benchmark; the numbers below describe this machine and this data set only.

### Setup
| Item | Value |
|---|---|
| Script | `scripts/testing/load/read-endpoints.js` (k6), started by the old `scripts/testing/load/run.sh` (both replaced in step B17; in Git at commit `cc05f6b`) |
| Tool | k6 1.0.0 in Docker (`grafana/k6:1.0.0`) |
| System under test | `qopt-platform` jar from this branch, profile `demo`, verification job off, port 18080 |
| Data | demo data `docs/database/sql/20_test_data.sql`: 3 projects, 5 problems, 5 recommendations, 1406 statements |
| Database | throwaway `postgres:18.0` container, roles of `docs/database/sql/01_roles.sql`, generated passwords |
| Endpoints | `GET /api/v1/projects/{id}/problems`, `/recommendations`, `/analysis` (HTTP Basic, administrator) |
| Load | ramp 0 to 10 virtual users in 15 s, 10 users for 60 s, ramp down in 10 s; each iteration calls the three endpoints for a random project, no think time |
| Pass criteria (guards, not requirements) | failed requests < 1%, checks > 99%, p95 < 1000 ms per endpoint |
| Machine | Apple M4 (10 cores, 32 GiB), macOS; Docker in colima (4 CPUs, 8 GiB); k6, platform and database on the same machine; Temurin 21.0.5 |

A demo project without an analysis answers `GET /analysis` with the documented 404 "no analysis yet"; for that
endpoint 404 counts as a correct answer, for the others only 200 does.

### Results (run of 2026-11-24, 09:02 UTC)
Raw output: [`k6-output-2026-11-24T0902Z.txt`](k6-output-2026-11-24T0902Z.txt); k6 summary:
[`summary-2026-11-24T0902Z.json`](summary-2026-11-24T0902Z.json).

| Endpoint | Requests | Median | p90 | p95 | p99 | Max |
|---|---|---|---|---|---|---|
| problems | 2500 | 78.75 ms | 105.12 ms | 117.36 ms | 139.98 ms | 222.27 ms |
| recommendations | 2500 | 78.81 ms | 106.47 ms | 117.71 ms | 136.00 ms | 176.55 ms |
| analysis | 2500 | 79.33 ms | 105.82 ms | 115.79 ms | 140.36 ms | 218.14 ms |
| all | 7500 (88.2 per s) | 78.92 ms | 105.67 ms | 117.01 ms | 139.37 ms | 222.27 ms |

- Failed requests: 2 of 7500 (0.03%). Both were `dial: i/o timeout` from the k6 container to the host through
  colima's host gateway at 09:03:17-18: the TCP connection was not established, so the platform did not answer
  with an error. All guards passed; k6 exit status 0.
- Checks: 7498 of 7500 (99.97%); the two misses are the same two requests.

### Interpretation and limitations
- The three endpoints behave alike although they run different queries; their minimum is about 61 ms even for the
  smallest answer. A likely cause is the password check of HTTP Basic, which runs the bcrypt hash on every request,
  not the queries. This was not measured separately; a test with a session cookie or a profiler would show it. The
  SPA will use a session (`POST /session`, contract), so its read requests would not pay this cost.
- One run, one machine, all components on one host: the client competes with the server for CPU, and colima adds a
  network hop. Do not compare these numbers with other machines or present them as capacity.
- The demo data are small (1406 statements). Larger projects need a data set of their own before conclusions about
  the list queries.
- The endpoints are the administrator script API; the SPA endpoints of `docs/api/openapi.yaml` are not implemented
  yet (ADR 0011). When they are, the script should target them.

### Rerun
Not possible any more: the system under test, `qopt-platform`, was removed in step B11. The results above stay as a
record of that run; section 1 replaces this test.
