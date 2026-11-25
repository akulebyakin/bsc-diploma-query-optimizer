# ADR 0013: CI runs every test type, including the integration tests

- Status: accepted; amended by ADR 0024 (quality gates, dependency scans, deploy job)
- Date: 2026-11-24
- Deciders: owner (request for the "Automated tests" criterion: "One GitHub Actions workflow that runs unit,
  integration (with Testcontainers), component and e2e tests on a clean runner"); recorded by the coding role
- Supersedes: the owner decision of 2026-11-01 "compile and unit tests only" (header of `.github/workflows/ci.yml`,
  LOG.md 2026-11-01)

## Context
Since 2026-11-01 CI compiled the Java modules and ran only the unit tests; the integration tests (`*IT`, Docker
through Testcontainers) ran locally with `./mvnw verify`. The reason was build time while the modules changed daily.
The university criterion for automated tests asks for one workflow that runs all test types on a clean runner,
publishes coverage and fails below 70 percent of lines.

## Decision
One workflow `ci` with the jobs `java` (`./mvnw -B -ntp verify`: unit and integration tests on the runner's Docker,
the accessibility check, JaCoCo gate, Checkstyle, SpotBugs), `web` (format, ESLint, types, contract types, component
tests with the V8 coverage gate, demo build, Playwright end-to-end tests), `secret-scan` and `database-scripts`.
Coverage and test counts go to the job summary; HTML reports are artifacts. Mutation testing (PIT) runs in the job
`mutation` on `main` and on manual start, not on every pull request, because of its run time. The load test runs
locally only (docs/testing/load/), because it measures the machine it runs on.

## Consequences
- The `java` job takes longer (Testcontainers start PostgreSQL and the replay containers); its timeout is 45 minutes.
- A broken integration test now blocks a pull request instead of being found locally later.
- GitHub Actions did not start jobs on this repository on 2026-11-24 (billing message on every run); until the owner
  resolves it, the workflow has been checked by running its commands locally (LOG.md).
