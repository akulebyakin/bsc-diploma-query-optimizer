# Load tests

Step B17 (2026-11-25) below; the historical test of the removed `qopt-platform` at the end. One machine, one data
set, one run per configuration: not a performance requirement or benchmark.

## 1. Step B17: load and stress test of the service stack

ADR 0020, 0023. Local stack from `docker-compose.yml` with production images.

| Question | Answer (section 1.5) |
|---|---|
| Q1 Do ingest and API reads answer correctly at a moderate constant load, how fast? | yes; p95 reads 32-40 ms, ingest 68-71 ms |
| Q2 Under rising load, which guard breaks first and why? | latency (reads, VT on) or a container killed at its memory limit |
| Q3 Do virtual threads (ADR 0020) change Q1 or Q2? | Q1 within noise; Q2: without VT, services were OOM-killed earlier |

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

Raw files per run: `setup.txt`, `seed.txt`, `<phase>-summary.json`, `<phase>-k6-output.txt`, `<phase>-breakpoint.md`,
`<phase>-docker-stats.txt`, `container-events.txt`, `<phase>-grafana.png`. Time series (`*-series.csv.gz`) are not in Git.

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

All checks and guards passed; no restart.

### 1.3 Results: stress profile

| Mode | Phase | Break point (first window over a guard) | What broke | Throughput before | p95 in the last window before |
|---|---|---|---|---|---|
| VT on | reads | 360-380 s, 380 users: p95 1002.5 ms, 0 errors | latency only; no error, no restart up to 400 users | 862-1,251 req/s from 20 to 360 users | 949.0 ms (360 users) |
| VT on | ingest | 300-320 s, 320 users: 1.96 % errors, then 86.96 % | the local Traefik was killed by the kernel at its 256 MB limit (11:03:27, exit 137); k6 errors `EOF`, `connection refused` | 501-558 req/s from 20 to 320 users | 655.4 ms (300 users) |
| VT off | reads | 300-320 s, 320 users: 8.89 % errors, then 100 % | **qopt-api** was killed by the kernel at its 768 MB limit (11:17:38, exit 137) | 814-1,172 req/s from 20 to 320 users | 575.2 ms (300 users) |
| VT off | ingest | 160-180 s, 180 users: 17.18 % errors | **qopt-ingest** was killed by the kernel at its 512 MB limit (11:21:17, exit 137) | 546-602 req/s from 20 to 160 users | 488.3 ms (160 users) |

Window tables: `results/*/stress-*-breakpoint.md`. VT on, ingest: single requests of 11-21 s from 220 users while
p95 stayed < 720 ms.

### 1.4 Findings and changes on the way (exploratory runs)

Two exploratory runs (`results/exploratory/`) showed the stack could not hold even the load profile:

| Run | Configuration | What happened |
|---|---|---|
| `1016Z-api-512m-heap75` | qopt-api 512 MB, heap 75 % | qopt-api OOM-killed 3 times in 2.5 min at 20 users; 90.65 % failed. Non-heap + native ≈ 300 MiB |
| `1028Z-api-768m-heap50-proxy64m` | qopt-api 768 MB, heap 50 % | load OK; local Traefik killed at 64 MB at 100 users |

Changes (`ec68149`): heap 50 % for all Java services, qopt-api 768 MB, local proxy 256 MB
(`docs/backend/deployment.md` sections 2, 7). The three services now take 1.75 GiB of the 8 GB VM.

### 1.5 Interpretation

- **Throughput saturates at 20 users** (reads ~1,100 req/s, ingest ~550 req/s); beyond that only latency grows. The
  4 shared CPUs are the likely limit (CPU per container not recorded).
- **Failures were memory kills, not request handling:** failed requests were Traefik 502/404 and connection errors
  while a container was down. VT on, reads: 457,619 answers, all 200.
- **Virtual threads:** load profile within a few percent (one run, noise). Stress: without VT, qopt-api (320 users)
  and qopt-ingest (180) were killed; with VT neither. Hypothesis: stack memory of 200 Tomcat threads (not measured).
  ADR 0020 keeps VT on.

### 1.6 Limitations

One run per configuration on one 4-CPU host with k6 and observability; local Traefik stands in for Coolify's; one
small project; no think time, Bearer tokens only (no SPA sessions); memory from one `docker stats` reading.

### 1.7 Rerun

```
scripts/docker/build-images.sh                      # or build the five images and set QOPT_IMAGE_TAG
QOPT_IMAGE_TAG=<tag> VIRTUAL_THREADS=on OBSERVABILITY=1 scripts/testing/load/run.sh
QOPT_IMAGE_TAG=<tag> VIRTUAL_THREADS=off OBSERVABILITY=1 scripts/testing/load/run.sh
python3 scripts/testing/load/summarize.py docs/testing/load/results/<run>   # tables again
```
Needs Docker, curl, jq, Python 3 (Node + Playwright for screenshots). ~20-25 min per run.

## Historical: load test of the main read endpoints of `qopt-platform` (2026-11-24)

Issue #121. Measured on `qopt-platform`, removed in step B11; cannot be rerun. Kept as a record.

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

### Results (run of 2026-11-24, 09:02 UTC)
Raw output: [`k6-output-2026-11-24T0902Z.txt`](k6-output-2026-11-24T0902Z.txt); k6 summary:
[`summary-2026-11-24T0902Z.json`](summary-2026-11-24T0902Z.json).

| Endpoint | Requests | Median | p90 | p95 | p99 | Max |
|---|---|---|---|---|---|---|
| problems | 2500 | 78.75 ms | 105.12 ms | 117.36 ms | 139.98 ms | 222.27 ms |
| recommendations | 2500 | 78.81 ms | 106.47 ms | 117.71 ms | 136.00 ms | 176.55 ms |
| analysis | 2500 | 79.33 ms | 105.82 ms | 115.79 ms | 140.36 ms | 218.14 ms |
| all | 7500 (88.2 per s) | 78.92 ms | 105.67 ms | 117.01 ms | 139.37 ms | 222.27 ms |

2 of 7,500 failed (0.03 %): `dial: i/o timeout` through colima's gateway, not platform errors. All guards passed.

### Interpretation and limitations
All three endpoints had a ~61 ms minimum regardless of query: likely the bcrypt check of HTTP Basic on every request
(not measured). Small demo data; one run on one host.
