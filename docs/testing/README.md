# Testing

How to run each kind of test and where the reports are.

| Read | For |
|---|---|
| [`strategy.md`](strategy.md) | why the suite looks like this, gaps, [defects found](strategy.md#9-real-defects-found-by-the-tests), [criterion map](strategy.md#10-criterion-map) |
| [`qa/README.md`](qa/README.md) | criterion "Qualitative or Quantitative Testing": plan, cases, cycles, defects, metrics |
| [`report/technical-report.md`](report/technical-report.md) | the summary report |

## Requirements
- JDK 25 (Temurin) and the Maven wrapper `./mvnw`; JDK 17 only for the Java 17 libraries.
- Docker for every `*IT` class (Testcontainers, PostgreSQL 18.0) and the load test. With colima:
  ```bash
  export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
  export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
  ```
- Node.js 20.19+ for `qopt-web`; once: `npx playwright install chromium`.
- No real credentials: test databases get random passwords, test users have test-only passwords.

## Commands
From the repository root unless noted.

| Test type | Command | Reports |
|---|---|---|
| Java unit tests (`*Test`, incl. jqwik `*PropertiesTest`) | `./mvnw test` | `qopt-*/target/surefire-reports/` |
| Java unit + integration (`*IT`), coverage gate 80 %, Checkstyle, SpotBugs, contract test `OpenApiContractIT` | `./mvnw verify` (one module: `-pl qopt-api -am`) | `failsafe-reports/`; coverage `qopt-coverage/target/site/jacoco-aggregate/index.html`; contract diff `qopt-api/target/contract/openapi-diff.md` |
| Mutation testing (PIT) | see [`strategy.md` section 6](strategy.md#6-mutation-testing) | `qopt-*/target/pit-reports/` |
| SPA lint, types, contract types | `cd qopt-web && npm run lint && npm run typecheck && npm run api:check` | console |
| SPA component tests, coverage gate 70 %, mock API contract | `cd qopt-web && npm run test:coverage` | `qopt-web/coverage/index.html` |
| SPA end-to-end (Playwright) | `cd qopt-web && npm run build:demo && npm run test:e2e` | `qopt-web/playwright-report/` |
| Everything the CI `web` job runs | `cd qopt-web && npm run verify && npm run test:coverage` | as above |
| System test (compose stack, Keycloak, Playwright) | `scripts/docker/build-images.sh && scripts/system/system-test.sh` | on failure `qopt-web/test-results/system*/` |
| Load and stress test (k6, local only) | `scripts/testing/load/run.sh` | `docs/testing/load/` |
| Coverage summary / test counts | `python3 scripts/testing/coverage-summary.py`, `test-summary.py` | console (Markdown) |
| API collection (Postman, Newman) on the compose stack | `scripts/testing/api/run-newman.sh` | `docs/testing/qa/metrics/newman-cycle-<N>.json` |
| Test case catalogue check and index | `python3 scripts/testing/check-test-cases.py --write-index` | `docs/testing/qa/03-test-cases/index.md` |
| Process metrics, charts, dashboard | `python3 scripts/testing/qa-metrics.py report` (after `collect` per cycle and `ci`) | `docs/testing/qa/metrics/` |
| Tests of these scripts | `python3 -m unittest discover -s scripts/testing -p 'test_*.py'` | console |
| Naming rule (`*Test` / `*IT`) | `scripts/testing/check-test-names.sh` | console |

## Continuous integration
`.github/workflows/ci.yml` (ADR 0013); jobs, triggers and timings: [`docs/cicd/README.md`](../cicd/README.md).

| Trigger | Runs |
|---|---|
| Pull request | only touched parts: `java` (unit tests, Checkstyle, SpotBugs), `web` (lint, types, component tests), `api-docs` |
| Push to `main` (gates the deployment, ~7 min) | the same fast checks of what the push changed + `secret-scan` |
| Nightly 02:30 UTC, manual, label `full-ci` | + integration tests, coverage gates, Sonar (not on PRs), Playwright, `system`, `database-scripts`, `observability`, `libraries-jdk17`, `mutation`, adaptive UI, scans |

## System test
`scripts/system/system-test.sh` (step B12) starts the five production images (ports 28088-28090, fresh secrets) and
runs `qopt-web/e2e/system/` against them. Seed data go only through the platform's own interfaces:

```mermaid
flowchart LR
  A[First admin signs in<br/>on Keycloak] --> B[pg_dump of PetClinic<br/>registered as DB copy] --> C[PetClinic-shaped statements<br/>sent to ingest] --> D[N+1 suggestion read via API,<br/>opened in SPA up to Verify]
```

Options: `QOPT_IMAGE_TAG`, `KEEP=1`, `SYSTEM_PORT_BASE`, `QOPT_CHROMIUM_PATH`; other arguments go to Playwright.
`WorkerWrittenNPlusOneIT` checks the same contract without the stack.

## Quality gates
ADR 0024, step B15. Thresholds are proposals.

| Gate | CI job | Fails when | Local command |
|---|---|---|---|
| SonarQube | `java` (on `main`) | coverage < 80 %, duplication > 3 %, a blocker bug, a critical or blocker vulnerability (other findings only listed) | `./mvnw verify && scripts/ci/sonar-gate.sh` |
| OWASP Dependency-Check | `dependency-scan` | Maven dependency with CVSS ≥ 7.0 | `./mvnw -DskipTests install && NVD_API_KEY=... ./mvnw org.owasp:dependency-check-maven:aggregate` |
| Licences | `dependency-scan` | licence outside the allow list in `pom.xml` | `./mvnw org.codehaus.mojo:license-maven-plugin:aggregate-add-third-party` (after install) |
| npm audit | `dependency-scan` | high or critical advisory in a production dependency | `cd qopt-web && npm audit --audit-level=high --omit=dev` |
| Trivy | `image-scan` | HIGH or CRITICAL vulnerability with a fix in a built image | `scripts/ci/scan-images.sh` |
| Updates | Dependabot | - (weekly PRs) | - |

Accepted findings: `pom.xml` (`sonar.issue.ignore.multicriteria`, reasons in
[`strategy.md` section 13](strategy.md#13-quality-gates)), `.trivyignore.yaml` (reason and expiry), `.gitleaks.toml`.
The full npm audit (dev tools included) is reported but does not fail.
