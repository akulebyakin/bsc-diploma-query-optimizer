# Testing

How to run every kind of test with one command, and where the reports are. Why the suite looks like this, what it
covers and what it does not: [`strategy.md`](strategy.md). Real defects found by the tests:
[`strategy.md` section 9](strategy.md#9-real-defects-found-by-the-tests). Map of the "Automated tests" criterion to
files: [`strategy.md` section 10](strategy.md#10-criterion-map).

## Requirements
- JDK 25 (Temurin) for the build, the Maven wrapper `./mvnw` (no local Maven needed); JDK 17 only to check the
  Java 17 libraries (README, "Build and run").
- Docker for every `*IT` class (Testcontainers starts PostgreSQL 18.0) and for the load test. With colima:
  ```bash
  export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
  export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
  ```
- Node.js 20.19 or newer for `qopt-web`; `npx playwright install chromium` once for the end-to-end tests.
- No real credentials: Testcontainers databases get random throwaway passwords at start; test users have
  test-only passwords written in the test code.

## One command per test type

| Test type | Command (from the repository root unless noted) | Reports |
|---|---|---|
| Java unit tests (`*Test`, Surefire, no Docker) | `./mvnw test` | `qopt-*/target/surefire-reports/` |
| Java unit + integration tests (`*IT`, Failsafe, Testcontainers), coverage gate, Checkstyle, SpotBugs | `./mvnw verify` | `qopt-*/target/failsafe-reports/`, coverage below |
| One module only | `./mvnw verify -pl qopt-api -am` | as above |
| Java coverage (JaCoCo, unit and integration data merged, fails below 80% of lines per module) | part of `./mvnw verify` | per module `qopt-*/target/site/jacoco/index.html`; all modules `qopt-coverage/target/site/jacoco-aggregate/index.html` |
| Property-based tests (jqwik) | part of `./mvnw test` (classes `*PropertiesTest`) | Surefire reports |
| Mutation testing (PIT) | see [`strategy.md` section 6](strategy.md#6-mutation-testing) | `qopt-*/target/pit-reports/index.html` |
| Contract test, backend | part of `./mvnw verify` (`OpenApiContractIT` in `qopt-api`, no difference allowed) | `qopt-api/target/contract/openapi-diff.md` |
| SPA lint, types, contract types | `cd qopt-web && npm run lint && npm run typecheck && npm run api:check` | console |
| SPA component tests with coverage (Vitest, V8, fails below 70% of lines) | `cd qopt-web && npm run test:coverage` | `qopt-web/coverage/index.html`, `coverage-summary.json` |
| SPA contract test against the mock API | part of `npm run test` (`src/mocks/contract.test.ts`) | console |
| SPA end-to-end tests (Playwright, page objects) | `cd qopt-web && npm run build:demo && npm run test:e2e` | `qopt-web/playwright-report/` (CI), console |
| Everything the SPA job of CI runs | `cd qopt-web && npm run verify && npm run test:coverage` | as above |
| System test: production images on the Docker Compose stack, Keycloak sign-in, real ingest, analysis and verification (Playwright) | `scripts/docker/build-images.sh && scripts/system/system-test.sh` (section "System test") | console; on failure `qopt-web/test-results/system/` (traces) and `qopt-web/test-results/system-logs/` (service logs) |
| Load and stress test of the compose stack, virtual threads on and off (k6, local only, step B17) | `scripts/testing/load/run.sh` | `docs/testing/load/` |
| Coverage summary of the whole repository | `python3 scripts/testing/coverage-summary.py` (after the two coverage runs) | console (Markdown) |
| Test counts per module | `python3 scripts/testing/test-summary.py` (after `./mvnw verify`) | console (Markdown) |
| Naming rule (`*Test` / `*IT`) | `scripts/testing/check-test-names.sh` | console |

## Continuous integration
`.github/workflows/ci.yml` runs on every pull request and on `main` (ADR 0013): job `java` runs `./mvnw verify`
(unit, integration with Testcontainers on the runner's Docker, accessibility check, coverage gate, Checkstyle,
SpotBugs); job `web` runs format, ESLint, types, contract types, component tests with the coverage gate, the demo
build and the Playwright tests; `secret-scan` and `database-scripts` as before. Each job writes test counts and
coverage to its summary and keeps the HTML reports as artifacts (`java-coverage-html`, `java-test-reports`,
`web-coverage-html`, `playwright-report`).

### CI on pull requests and on main
The jobs run on self-hosted runners (label `hetzner-ci`) on a dedicated CI server. The suite is split like a merge
train: a pull request gets a quick answer, and the full suite runs on every merge to `main`.

| Trigger | What runs |
|---|---|
| pull request (fast set) | job `changes` reads the changed files; then only the parts they touch: `java` (compile, unit tests, Checkstyle, SpotBugs of the changed Maven modules and the modules that depend on them; the whole reactor when a build file changed), `web` (format, ESLint, types, contract types, component tests), `api-docs` (Redocly, Spectral). No integration tests, no coverage gates, no Playwright. A pull request that changes only documentation runs only `changes` |
| push to `main` (every merge) or a pull request with the label `full-ci` (main set) | `java` with integration tests (Testcontainers), the accessibility check and the coverage gate; `web` with the coverage gate, the demo build and Playwright (project `chromium`); `api-docs`, `observability`, `system`, `secret-scan`, `database-scripts`; `libraries-jdk17` only when a Java 17 library (`qopt-protocol`, `qopt-collector-core`, both starters, `qopt-verdict`, `qopt-replay`, `qopt-scenario`) or a build file changed; plus the SonarQube gate on `main` only (never on a pull request): a step of `java` right after `verify` that analyses the classes and JaCoCo XML of that build instead of running the tests again |
| nightly schedule (02:30 UTC, on `main`) and manual run (full set) | the main set, `libraries-jdk17` always, and the nightly set: `mutation`, the adaptive UI on 11 emulated devices, `dependency-scan`, `image-scan`. A nightly run does not deploy (`deploy.yml` reacts to push runs only) |

A new push to a pull request cancels its older run; runs on `main` queue one after another and are never cancelled.
The heavy jobs (`libraries-jdk17`, `system`, `mutation`, `dependency-scan`, `image-scan`) wait for `java` and `web` and are
skipped when one of them fails, so a broken build stops early and the runner takes the fast jobs first.
`deploy.yml` starts only after a successful run on `main`. The label `full-ci` takes effect on the next push to the
pull request. Until a follow-up change fixes their findings, the SonarQube step, `dependency-scan`, `image-scan` and
`database-scripts` run with `continue-on-error` (marked `TODO(ci-scans)` in `ci.yml`): they report but do not block a
merge or a deployment. `secret-scan` blocks: the findings in the history that were checked and are not secrets
(expired load-test tokens, host names with a port, an image tag, a test subject) are allowlisted one by one in
`.gitleaks.toml`.

Speed on the self-hosted runner (one runner, 4 vCPU, so the jobs of a run execute one after another and the run time
is the sum of the job times): the runner keeps `~/.m2`, `~/.npm`, `~/.sonar/cache`, the NVD and Trivy databases, the
tool cache of `setup-java`/`setup-node` and the Docker image cache between jobs, so no job uploads or downloads a
cache. On a pull request Maven runs with `-T 1C` and without JaCoCo, integration tests and Spring Boot fat jars; when
only some modules changed, the modules they depend on are installed first without tests (`-Dmaven.test.skip`) and only
the changed modules and their dependants (`-pl <changed> -amd`) are tested and analysed. The full Java set runs
`verify` with `-T 2`: `qopt-ingest`, `qopt-api` and `qopt-worker` do not depend on each other, so their integration
tests (one PostgreSQL container each) overlap; this cut `verify` from 18 min 49 s to 13 min 34 s with SonarQube running
alongside. The step samples the used memory every 10 s and prints the peak in the job summary (6.4 GB of 8 GB, 1.3 GB
still available, in the first run); with more threads or a larger SonarQube heap, check that line first. Vitest uses 3 forked workers
(the thread pool does not apply the Node webstorage flag of `vite.config.ts`). Test reports are uploaded on a pull
request only when the job fails.

### Attribution check

Every pull request gets the commit status `attribution` from `.github/workflows/attribution.yml` (ADR 0039; the only
job on a GitHub-hosted runner, so the status does not wait behind CI on the self-hosted runners): it fails
when the title, description, a commit (author, committer, message), a comment or review, or an added line carries
attribution to an AI tool (AGENTS.md, "Commits and branches"). The AI-use statement in `docs/thesis/` and the files
under `docs/university/` are exempt. Branch protection of `main` requires the status, so such a pull request cannot be
merged. Locally: `GITHUB_TOKEN=$(gh auth token) python3 scripts/ci/check_attribution.py --pr <number>`; tests:
`python3 -m unittest discover -s scripts/ci -p 'test_check_attribution.py'`.

## System test
Step B12 (ADR 0011, 0019, 0025). `scripts/system/system-test.sh` runs the platform as it is deployed: the five
production images on `docker-compose.yml` (own project name, ports 28088 proxy, 28089 Keycloak, 28090 PostgreSQL,
fresh secrets from `scripts/docker/generate-env.sh`), and the Playwright scenario in `qopt-web/e2e/system/` in
Chromium against the reverse proxy. Seed data come only through the platform's own interfaces:

- the first administrator is the one `qopt-api` creates at start-up (`QOPT_ADMIN_USER`, temporary password); the test
  signs in on Keycloak's login page and sets a new password when Keycloak asks for it;
- the database copy is a `pg_dump -Fc` archive made by the script from the PetClinic tables and the seeded, downsized
  bench data (`qopt-worker/src/test/resources/petclinic/{schema,scale-data}.sql`, 20,000 owners) on `postgres:18.0`,
  placed in the stack's snapshot folder and registered through the API;
- statements arrive as collector batches shaped like the PetClinic spike (`e2e/system/support/petclinic.ts`, the
  statements of qopt-worker's `PetClinicAnalysisIT`) sent to the real ingest endpoint with the project key.

The N+1 suggestion that the worker stores for these statements is read through the API (problem, suggestion with
its change and diff, verification options) and opened in the SPA up to the Verify form (defect E2E-1, ADR 0033). The
same contract runs in every Java integration test run without the compose stack: `WorkerWrittenNPlusOneIT` in
`qopt-api` stores the suggestion with the worker's own analysis code and reads it through the API.

Options: `QOPT_IMAGE_TAG` (default: the commit, as `build-images.sh` tags), `KEEP=1` (leave the stack running),
`SYSTEM_PORT_BASE`, `QOPT_CHROMIUM_PATH` (an installed Chromium instead of Playwright's download). Arguments go to
Playwright, e.g. `scripts/system/system-test.sh --grep sign-out`. CI job `system` runs the same script after
building the images and keeps the report, traces and service logs on failure. Each runner has its own port block; a
stack of a stopped run that never reached its teardown still holds it, so the script first removes any
`qopt-system-*` stack that publishes one of its ports, and stops when another container holds one.

## Quality gates
ADR 0024, step B15. Three more CI jobs; each fails the workflow when its gate fails, and the deploy job (ADR 0025,
step B16) is meant to need all of them. Thresholds are proposals (ADR 0024).

| Gate | CI job | Fails when | Local command (repository root) | Report |
|---|---|---|---|---|
| SonarQube quality gate on overall code | `sonar` | coverage (Sonar's lines-and-branches figure) < 80%, duplicated lines > 3%, reliability rating (bugs) or security rating (vulnerabilities) worse than A | `./mvnw verify`, then `scripts/ci/sonar-gate.sh` (starts `sonarqube:26.10.0.133078-community` in Docker when nothing answers on port 9000) | `target/sonar-gate/summary.md`, CI artifact `sonar-gate` |
| OWASP Dependency-Check | `dependency-scan` | a Maven dependency has a vulnerability with CVSS >= 7.0 | `./mvnw -DskipTests install`, then `NVD_API_KEY=... ./mvnw org.owasp:dependency-check-maven:aggregate` | `target/dependency-check-report.html` |
| Licence report | `dependency-scan` | a dependency has a licence outside the open-source allow list in the root `pom.xml` | `./mvnw -DskipTests install`, then `./mvnw org.codehaus.mojo:license-maven-plugin:aggregate-add-third-party` | `target/generated-sources/license/THIRD-PARTY.txt` |
| npm audit | `dependency-scan` | a production dependency of `qopt-web` has a high or critical advisory | `cd qopt-web && npm audit --audit-level=high --omit=dev` | console |
| Image scan (Trivy) | `image-scan` | an image built by `scripts/docker/build-images.sh` has a HIGH or CRITICAL vulnerability with a fixed version | `scripts/ci/scan-images.sh` (or with image names as arguments, without building) | `target/image-scan/<image>.txt`, CI artifact `image-scan` |
| Version updates | Dependabot (`.github/dependabot.yml`) | - (weekly pull requests for Maven, npm, GitHub Actions and Docker base images) | - | pull requests |

Notes:
- **SonarQube** runs as a throwaway server (service container in CI). `sonar-gate.sh` replaces the default admin
  password by a random one, switches the server to the Standard Experience mode (bugs, vulnerabilities, code smells),
  creates an analysis token and the gate `qopt-overall` with exactly the four conditions above, makes it the default,
  analyses with the Maven Sonar plugin and reads the gate status from `api/qualitygates/project_status`. A fresh
  server has no history, so the conditions are on overall code, not on new code. Findings accepted after review are
  listed in the root `pom.xml` (`sonar.issue.ignore.multicriteria`, one entry per rule and file with its reason) and
  in [`strategy.md` section 13](strategy.md#13-quality-gates); every other bug or vulnerability fails the gate. The
  Boot 3 starter is left out of duplicate detection only (ADR 0008: it is a deliberate per-Boot-line copy of the
  Boot 4 starter).
- **Dependency-Check** needs the NVD database. In CI it is cached in `~/.cache/dependency-check` between runs and
  the NVD API key comes from the repository secret `NVD_API_KEY` (free key from NVD; without one the first download
  is much slower). Without any data the plugin fails, so the job never passes silently. Suppressions, each with a
  reason: `config/dependency-check/suppressions.xml` (empty).
- **npm audit**: the gate covers the production dependencies, which are the only ones in the `qopt-web` image. The
  full audit (development tooling included) runs in the next step and is reported without failing the job: on
  2026-11-25 it found 10 high and 2 critical advisories, all in development tools (Vitest 3.2.7, Lighthouse 12.8.2,
  Puppeteer 24.43.1 and their dependencies), fixed only in new major versions. Upgrading the test toolchain is a
  separate change.
- **Licence report**: the modules of this repository are named in `config/license/own-modules.properties` because
  the plugin keeps reactor modules in the aggregate report; update the version there together with the project
  version.
- Behind a TLS-intercepting proxy, `scripts/ci/scan-images.sh` takes `TRIVY_DOCKER_ARGS` (for example
  `--network host -e HTTPS_PROXY=... -e SSL_CERT_FILE=/ca.crt -v /path/to/ca.crt:/ca.crt:ro`) and passes
  `DOCKER_BUILD_ARGS` to `build-images.sh` (`docs/backend/deployment.md`, section 4).
