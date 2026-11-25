# ADR 0024: Quality gates and dependency scanning; deploy only when all pass

- Status: accepted (owner, 2026-11-25); amended 2026-11-25 (step B16)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Amends ADR 0013 (one CI workflow for all test types): adds gates and the deploy job.

## Context
The criterion asks for unit tests with at least 70% coverage proven by a tool (minimum), a dependency vulnerability
scan (minimum) and, for the maximum, quality gates (SonarQube or similar, tests, coverage of at least 80%) with
deployment only when all pass. CI exists (`.github/workflows/ci.yml`, ADR 0013) with JaCoCo at 70% per module,
Checkstyle, SpotBugs, PIT and gitleaks. The repository is private and GitHub Actions currently does not start jobs
(billing; the owner fixes it). SonarCloud is free for public repositories only.

## Options for the code-quality server
| Criterion | A. SonarQube Community started inside the CI job | B. SonarCloud | C. Self-hosted SonarQube on the VM | D. Existing tools only |
|---|---|---|---|---|
| Cost for a private repository | Free | Paid | Free | Free |
| Memory on the VM | None | None | About 2 GB (estimate) | None |
| History between runs | None | Yes | Yes | - |
| "SonarQube or similar" | Yes | Yes | Yes | "Similar" |

## Decision
Option A, plus the existing tools.
- **Tests:** unit, web slice, JPA, integration (Testcontainers PostgreSQL, Kafka, Redis, Keycloak), contract
  (openapi-diff, mock contract test), ArchUnit, statement counts, system test of the compose stack with Playwright
  against the real API, PIT on core logic.
- **Coverage:** JaCoCo line coverage of at least 80% per module (raised from 70%), aggregate report and badge.
- **Static analysis:** Checkstyle and SpotBugs (existing); SonarQube Community as a CI service container, analysed with
  the Maven Sonar plugin, then the job reads the quality gate result from the SonarQube API and fails on `ERROR`.
  Because a fresh server has no history, the default "new code" conditions would pass trivially; the job creates a
  custom gate on **overall code**: coverage ≥ 80%, duplicated lines ≤ 3%, no new bugs or vulnerabilities rated worse
  than A (thresholds are proposals, recorded in the workflow).
- **Dependency scan:** OWASP Dependency-Check (Maven plugin, fails on CVSS ≥ 7, NVD API key as a CI secret, data cached
  between runs); `npm audit --audit-level=high` for `qopt-web`; Trivy on every image (fails on HIGH and CRITICAL with
  a fix available); Dependabot for version updates; a licence report of the dependencies to show that none is paid.
- **Secrets:** gitleaks (existing).
- **Deploy:** the deploy job (ADR 0025) runs on `main` only and `needs` every job above.

## Consequences
- No SonarQube history or dashboard between runs; the report is kept as a CI artifact.
- CI time grows (SonarQube start, Dependency-Check database); caching keeps it bounded.
- All gates depend on GitHub Actions running; until billing is fixed, the same commands run locally
  (`./mvnw verify`, scripts in `scripts/testing/`) and results are recorded in the pull requests.

## Amendment 2026-11-25 (step B16)
"The deploy job needs every gate" is implemented with a separate workflow `deploy.yml` triggered by `workflow_run` of
`ci` on `main`, which runs only when the `ci` run's conclusion is `success`, i.e. no gate job failed or was cancelled.
Gate jobs must therefore never be skipped on a push to `main` (a skipped job does not fail the conclusion); the header
of `deploy.yml` lists them.
