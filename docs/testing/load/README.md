# Load test of the main read endpoints

Issue #121. **Historical:** measured on `qopt-platform`, which step B11 removed (see "Rerun"). A small, local load
test: does the platform answer its main read endpoints correctly and without errors
under a few concurrent clients, and how long do the answers take on one developer machine? It is **not** a
performance requirement and not a benchmark; the numbers below describe this machine and this data set only.

## Setup
| Item | Value |
|---|---|
| Script | `scripts/testing/load/read-endpoints.js` (k6), started by `scripts/testing/load/run.sh` |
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

## Results (run of 2026-11-24, 09:02 UTC)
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

## Interpretation and limitations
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

## Rerun
Not possible any more: the system under test, `qopt-platform`, was removed in step B11, and
`scripts/testing/load/run.sh` now stops with a message. The results above stay as a record of that run. Step B17 of
`docs/backend/implementation-plan.md` replaces this test with a load and stress test of the deployed services.
