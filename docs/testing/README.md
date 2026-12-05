# Testing

How to run each kind of test and where the reports are. Why the suite looks like this and what it does not cover:
[`strategy.md`](strategy.md) (defects found: [section 9](strategy.md#9-real-defects-found-by-the-tests); criterion
map: [section 10](strategy.md#10-criterion-map)).

Evidence for the criterion "Qualitative or Quantitative Testing" (test plan, cases, cycles, defects, metrics, API
collection, technical report): [`qa/README.md`](qa/README.md).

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
`.github/workflows/ci.yml` (ADR 0013) runs on a self-hosted runner (label `hetzner-ci`, 4 vCPU). Pull requests get a
fast answer; the full suite runs on every merge to `main`.

| Trigger | What runs |
|---|---|
| Pull request | `changes` detects touched parts; then only those: `java` (compile, unit tests, Checkstyle, SpotBugs of changed modules and dependants), `web` (format, lint, types, component tests), `api-docs`. No integration tests, coverage gates or Playwright. Docs-only PRs run only `changes` |
| Push to `main`, or PR with label `full-ci` | `java` with integration tests, accessibility check, coverage gate and SonarQube (on `main` only); `web` with coverage gate and Playwright; `api-docs`, `observability`, `system`, `secret-scan`, `database-scripts`; `libraries-jdk17` when a Java 17 library or build file changed |
| Nightly (02:30 UTC) and manual | all of the above plus `libraries-jdk17`, `mutation`, adaptive UI on 11 devices, `dependency-scan`, `image-scan` |

- A new push cancels the older PR run; runs on `main` queue and are never cancelled.
- Every job needs only `changes`: with two runners (`hetzner-ci`, `hetzner-ci-2`) the heavy jobs run alongside `java`;
  a red `java` still fails the run. `deploy.yml` runs only after a green run on `main`.
- SonarQube, `dependency-scan`, `image-scan`, `database-scripts` and `secret-scan` block. The Sonar summary lists every
  open bug and vulnerability (rule, file, line); accepted findings are in `pom.xml` (strategy.md 13.3) and
  `.trivyignore.yaml` (with reason and expiry). History findings of `secret-scan` that were checked and are not secrets
  (expired load-test tokens, host names with a port, an image tag, a test subject) are allowlisted one by one in
  `.gitleaks.toml`. Without the secret `NVD_API_KEY` Dependency-Check downloads the NVD data without a key (slower the
  first time per runner).
- Speed: each runner keeps Maven, npm, Sonar, NVD, Trivy and Docker caches between jobs. PRs build with `-T 1C`
  without JaCoCo and integration tests; the full Java set runs with `-T 2` (18 min 49 s → 13 min 34 s, peak memory
  6.4 of 8 GB, printed in the job summary).
- Each job writes test counts and coverage to its summary; HTML reports are kept as artifacts (on a PR only on failure).

### Attribution check

Every pull request gets the commit status `attribution` from `.github/workflows/attribution.yml` (ADR 0039; the only
job on a GitHub-hosted runner, so the status does not wait behind CI on the self-hosted runners): it fails
when the title, description, a commit (author, committer, message), a comment or review, or an added line carries
attribution to an AI tool (AGENTS.md, "Commits and branches"). The AI-use statement in `docs/thesis/` and the files
under `docs/university/` are exempt. Branch protection of `main` requires the status, so such a pull request cannot be
merged. Locally: `GITHUB_TOKEN=$(gh auth token) python3 scripts/ci/check_attribution.py --pr <number>`; tests:
`python3 -m unittest discover -s scripts/ci -p 'test_check_attribution.py'`.

## System test
Step B12 (ADR 0011, 0019, 0025). `scripts/system/system-test.sh` starts the five production images with
`docker-compose.yml` (ports 28088 proxy, 28089 Keycloak, 28090 PostgreSQL, fresh secrets) and runs the Playwright
scenario in `qopt-web/e2e/system/` against the proxy. All seed data go through the platform's own interfaces:
- the first administrator created by `qopt-api` at start-up signs in on Keycloak and sets a new password;
- a `pg_dump` of the PetClinic data (20,000 owners) is registered as the database copy through the API;
- statements shaped like the PetClinic spike are sent to the real ingest endpoint.

The test reads the resulting N+1 suggestion through the API and opens it in the SPA up to the Verify form (ADR 0033).
`WorkerWrittenNPlusOneIT` checks the same contract in every Java integration run without the compose stack.

Options: `QOPT_IMAGE_TAG`, `KEEP=1` (leave the stack running), `SYSTEM_PORT_BASE`, `QOPT_CHROMIUM_PATH`; other
arguments go to Playwright (e.g. `--grep sign-out`).
Before starting, the script removes any stale `qopt-system-*` stack that still holds one of its ports (a stopped run
that never reached teardown) and stops if another container holds one.

## Quality gates
ADR 0024, step B15. Thresholds are proposals. See the note on `continue-on-error` above.

| Gate | CI job | Fails when | Local command |
|---|---|---|---|
| SonarQube | `java` (on `main`) | coverage < 80 %, duplication > 3 %, reliability or security rating worse than A | `./mvnw verify && scripts/ci/sonar-gate.sh` |
| OWASP Dependency-Check | `dependency-scan` | Maven dependency with CVSS ≥ 7.0 | `./mvnw -DskipTests install && NVD_API_KEY=... ./mvnw org.owasp:dependency-check-maven:aggregate` |
| Licences | `dependency-scan` | licence outside the allow list in `pom.xml` | `./mvnw org.codehaus.mojo:license-maven-plugin:aggregate-add-third-party` (after install) |
| npm audit | `dependency-scan` | high or critical advisory in a production dependency | `cd qopt-web && npm audit --audit-level=high --omit=dev` |
| Trivy | `image-scan` | HIGH or CRITICAL vulnerability with a fix in a built image | `scripts/ci/scan-images.sh` |
| Updates | Dependabot | - (weekly PRs) | - |

Notes:
- `sonar-gate.sh` starts a throwaway SonarQube in Docker, creates the gate `qopt-overall` and checks overall code
  (a fresh server has no history). Accepted findings are listed with reasons in `pom.xml`
  (`sonar.issue.ignore.multicriteria`) and [`strategy.md` section 13](strategy.md#13-quality-gates).
- Dependency-Check needs the NVD database (cached in CI; key from the secret `NVD_API_KEY`). Suppressions:
  `config/dependency-check/suppressions.xml` (empty).
- The full npm audit, including development tools, is reported but does not fail: on 2026-11-25 it found 10 high and
  2 critical advisories, all in test tooling (Vitest, Lighthouse, Puppeteer), fixed only in new major versions.
- Licence report: own modules are listed in `config/license/own-modules.properties`; update the version there with
  the project version.
- Behind a TLS-intercepting proxy, pass `TRIVY_DOCKER_ARGS` and `DOCKER_BUILD_ARGS` to `scan-images.sh`
  (`docs/backend/deployment.md`, section 4).
