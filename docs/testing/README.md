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
| One module only | `./mvnw verify -pl qopt-platform -am` | as above |
| Java coverage (JaCoCo, unit and integration data merged, fails below 70% of lines per module) | part of `./mvnw verify` | per module `qopt-*/target/site/jacoco/index.html`; all modules `qopt-coverage/target/site/jacoco-aggregate/index.html` |
| Property-based tests (jqwik) | part of `./mvnw test` (classes `*PropertiesTest`) | Surefire reports |
| Mutation testing (PIT) | see [`strategy.md` section 6](strategy.md#6-mutation-testing) | `qopt-*/target/pit-reports/index.html` |
| Contract test, backend | part of `./mvnw test` (`OpenApiContractTest`) | `qopt-platform/target/contract/backend-contract.md` |
| SPA lint, types, contract types | `cd qopt-web && npm run lint && npm run typecheck && npm run api:check` | console |
| SPA component tests with coverage (Vitest, V8, fails below 70% of lines) | `cd qopt-web && npm run test:coverage` | `qopt-web/coverage/index.html`, `coverage-summary.json` |
| SPA contract test against the mock API | part of `npm run test` (`src/mocks/contract.test.ts`) | console |
| SPA end-to-end tests (Playwright, page objects) | `cd qopt-web && npm run build:demo && npm run test:e2e` | `qopt-web/playwright-report/` (CI), console |
| Everything the SPA job of CI runs | `cd qopt-web && npm run verify && npm run test:coverage` | as above |
| Load test of the main read endpoints (k6, local only) | `scripts/testing/load/run.sh` | `docs/testing/load/` |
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
