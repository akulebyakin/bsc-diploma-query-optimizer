# 08. Tools

Purpose, version and reason per tool (versions as pinned or as in [05](05-execution-report.md) §2). The criterion's professional API tool is Postman/Newman (section 2).

## 1. Tools of the automated suites

| Tool | Version | Purpose | Configuration | Why this one |
|---|---|---|---|---|
| JUnit Jupiter, AssertJ, Mockito | 6.0.3, 3.27.7, 5.23.0 | Java unit and web-layer tests | root `pom.xml` (`junit.version`, …), Surefire `*Test` | standard of the Spring Boot stack (ADR 0007) |
| jqwik | 1.9.3 | property-based tests with fixed seeds | `pom.xml` (`jqwik.version`; pinned below 1.10, reason in the POM) | runs on the JUnit Platform in the same Surefire run |
| Testcontainers, PostgreSQL | 2.0.5, `postgres:18.0` | integration tests against the production database setup | `AbstractPostgresIT`, `AbstractMigratedDatabaseIT`; Failsafe `*IT` | the triggers, roles and masking under test do not exist in an in-memory database |
| JaCoCo | 0.8.14 | line and branch coverage, gate 80 % of lines per module | root `pom.xml` (`jacoco-check`), aggregate in `qopt-coverage` | fails the build below the gate |
| PIT (pitest-maven, junit5 plugin) | 1.30.2, 1.2.3 | mutation testing of the core logic | root `pom.xml`, `strategy.md` section 6; CI job `mutation` (nightly) | measures test strength, which coverage does not |
| Checkstyle, SpotBugs | 12.3.1, 4.9.8 | static analysis in `verify` | `config/checkstyle/`, `config/spotbugs/` | defect patterns without reformatting |
| SonarQube | server 26.10 (CI), `sonar-maven-plugin` 5.8.0.7211 | quality gate `qopt-overall` on `main` | `scripts/ci/sonar-gate.sh`, `pom.xml` (accepted findings) | combines reliability, security, coverage and duplication in one gate (ADR 0024) |
| Vitest, Testing Library, MSW | 3.2.7, 16.3.3, 2.15.0 | SPA component tests against a mocked network | `qopt-web/vite.config.ts` (V8 coverage, gate 70 % of lines) | shares the Vite configuration; MSW mocks at the network level |
| Playwright (+ axe-core) | 1.65.1 (+ 4.14.1) | SPA end-to-end, accessibility, adaptive layout, visual snapshots, system test | `qopt-web/playwright.config.ts`, `e2e/system/playwright.config.ts`, page objects `e2e/pages/` | one tool for browser automation and accessibility checks |
| k6 | `grafana/k6:1.0.0` | load and stress test of ingest and API reads | `scripts/testing/load/` | scripts as code; JSON summaries are committed |
| Trivy, OWASP Dependency-Check, npm audit, gitleaks | 0.76.1, 13.0.0, npm 11, 8.30.1 | image, dependency and secret scans | `scripts/ci/scan-images.sh`, `.trivyignore.yaml`, `config/dependency-check/`, `.gitleaks.toml` | quality gates of ADR 0024 |
| GitHub Actions | `ci.yml` | runs every type on a self-hosted runner | ADR 0013, [`../README.md`](../README.md) "Continuous integration" | one workflow for all test types |

## 2. Postman and Newman (API test)

| | |
|---|---|
| Purpose | black-box test of `qopt-api` and `qopt-ingest` on the real stack (proxy, Keycloak token, async worker), which `*ApiIT` (MockMvc) does not pass through; API part of the E2E-1/3/6 retest |
| Version | Newman 6.2.1 (`npx`, pinned in `run-newman.sh`); Postman v2.1 format |

**Files.**

| File | Content |
|---|---|
| [`docs/testing/api/qopt-api.postman_collection.json`](../api/qopt-api.postman_collection.json) | 58 requests in 9 folders (Auth, Projects, Snapshots, Ingest, Analysis, Problems, Suggestions, Verification, Errors); assertions per request; a collection-level check that no body leaks a stack trace or SQL error text |
| [`docs/testing/api/qopt-compose.postman_environment.json`](../api/qopt-compose.postman_environment.json) | URLs of the stack; `scriptsClientSecret` and `ingestKey` are empty and are passed by the runner with `--env-var` |
| [`scripts/testing/api/build-collection.py`](../../../scripts/testing/api/build-collection.py) | the source of both JSON files: requests, expected results and the batches as reviewable code |
| [`scripts/testing/api/run-newman.sh`](../../../scripts/testing/api/run-newman.sh) | starts the stack with fresh secrets, seeds the scripts account and one project, runs Newman, writes the summary, tears down |
| [`scripts/testing/api/newman-summary.py`](../../../scripts/testing/api/newman-summary.py) | reduces the Newman report to counts and assertion results; no headers, bodies or tokens |
| `metrics/newman-cycle-<N>.json` | the summaries of the runs ([metrics/](metrics/)) |

| | |
|---|---|
| Authentication | client-credentials token of `qopt-scripts` (DEVELOPER + DBA, ADR 0037), renewed after 240 s; project key for ingest; secrets generated per run |
| Checks (from `openapi.yaml` and ADRs) | status, `application/problem+json`, `code`, required fields; 401/403 table ([04](04-test-design.md) 3.1); 404, 422; paging boundaries; ingest refusals; worker-written N+1 suggestion (E2E-1); one index for both owner scans (E2E-6); DONE despite another last shape (E2E-3); verdict recomputed (ADR 0006); 409 on second start and cancelling a finished job; 400, 405, 406, 415 |

**Run.**
```bash
scripts/docker/build-images.sh
CYCLE=2 scripts/testing/api/run-newman.sh
```
Needs Docker, `jq`, `curl`, Node.js. `KEEP=1` leaves the stack running (UI retest). On colima the copy is written
on the Docker host (DEF-25). Limits: one data set; behaviour, not performance; browser session flows stay with the
Playwright system test.

## 3. Tools added for the evidence

| Tool | Purpose | Tests |
|---|---|---|
| [`scripts/testing/check-test-cases.py`](../../../scripts/testing/check-test-cases.py) | checks the case catalogue (fields, ids, paths that must exist, size limits) and writes its index | `scripts/testing/test_check_test_cases.py` |
| [`scripts/testing/qa-metrics.py`](../../../scripts/testing/qa-metrics.py) | collects the cycle data (Surefire, Failsafe, JaCoCo, Vitest, Playwright, Newman, PIT), the CI history (`gh`), the defect log, the catalogue and the traceability matrix; computes the metrics of [07](07-metrics.md) and draws the SVG charts and the dashboard; standard library only | `scripts/testing/test_qa_metrics.py` |
| [`evidence/cycle-2/retest/retest-ui.mjs`](evidence/cycle-2/retest/retest-ui.mjs) | Playwright script of the UI retest of E2E-1, E2E-4 to E2E-7 on the compose stack | its `results.json` |
