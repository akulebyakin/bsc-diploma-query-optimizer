# Back-end criterion: status and evidence

State on 2026-11-30, checked against GitHub Actions on the self-hosted runner. "CI" means the full set on `main`
(last green run: [ci 46374980318](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46374980318),
commit `0a59c6f`); "nightly" means the scheduled run
([ci 46254041138](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46254041138), 2026-11-29).
"Local" means `./mvnw -B -ntp verify` on JDK 25 with Docker. CI triggers and job sets:
[`docs/testing/README.md`](../testing/README.md#continuous-integration).

Design: [`architecture.md`](architecture.md) · Plan: [`implementation-plan.md`](implementation-plan.md) ·
Runbook: [`deployment.md`](deployment.md) · Decisions: ADR 0016-0037.

## 1. Minimum
| Requirement | Implementation | Evidence | State |
|---|---|---|---|
| Modern framework | Spring Boot 4 in `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate` (Java 25) | root `pom.xml` | done |
| Database and ORM | PostgreSQL 18, Flyway in `qopt-migrate`; Hibernate/JPA in `qopt-api` (`ddl-auto=validate`); JDBC for bulk ingest and analysis (ADR 0016) | `SchemaMatchesDocumentationIT`, context start with `validate`; job `database-scripts` | done, CI |
| Layers, SOLID | feature packages with `web`/`service`/`persistence` | `ArchitectureTest` (ArchUnit) | done, CI |
| API documented in OpenAPI | `docs/api/openapi.yaml` (36 of 36 operations); springdoc and Swagger UI | `OpenApiContractIT` (no difference allowed), `npm run api:check`; job `api-docs` | done, CI |
| Global error handling | `ApiExceptionHandler`, RFC 9457 Problem Details with `ErrorCode` and `reference` | `ApiExceptionHandlerTest`, `ProblemFactoryTest` | done, CI |
| Structured logging | ECS JSON logs with trace IDs (`ObservabilityAutoConfiguration`) | `*ObservabilityIT`; job `observability` | done, CI |
| Production deployment reachable externally | `deploy/compose.prod.yml` (Traefik, Coolify); runbook `deployment.md` section 11 | `deploy` job builds and pushes the images, then skips the Coolify step: `COOLIFY_*` secrets and `PUBLIC_HOST` are not set | **owner task** (Coolify resource, domain, secrets) |
| Unit tests, coverage proven by a tool | JaCoCo per module, gate 80 % of lines (`coverage.line.minimum`) | CI: gate met; SonarQube measures 93.3 % overall (line 95.7 %, branch 88.0 %) | done, CI |
| No paid libraries | licence report in job `dependency-scan`, allow list in the root `pom.xml` | B15 local run: 404 third-party artifacts, all open source. Nightly: step skipped because Dependency-Check before it fails | done, local; **not checked in CI** |
| Dependency vulnerability scan | OWASP Dependency-Check, `npm audit --omit=dev`, Trivy, Dependabot | nightly: Dependency-Check fails (NVD download without `NVD_API_KEY`), so npm audit is skipped; Trivy finds 2 HIGH (CVE-2026-54399, CVE-2026-54428) in a Java jar. Both jobs are non-blocking (`continue-on-error`) | running; **findings open**, **NVD key needed** |
| JSON | `application/json` and `application/problem+json` only | contract test | done, CI |
| No secrets in the repository | environment variables, `.env.example` without values | job `secret-scan` (gitleaks, full history) reports 26 findings and fails on every run; non-blocking. Review and blocking mode: pull request #235 | **findings open** |
| Automatic deployment from the latest commit | `.github/workflows/deploy.yml` after a green `ci` on `main`; `rollback.yml` | `deploy` succeeded 4 times (last: 2026-11-30, `622baa2`): images pushed to GHCR; Coolify step skipped (see above) | images: done, CI; deploy: **owner task** |
| No hand-rolled crypto or JWT | Keycloak (Argon2, brute-force detection), Spring Security OAuth2; project keys: `SecureRandom` + SHA-256 | `BrowserSignInIT`, `BearerTokenIT`, realm check script | done, CI |
| No stubs, every endpoint on the real database | 36 of 36 operations (`setUserRoles`: ADR 0038; scenarios: ADR 0042; live telemetry: `docs/realtime/`), integration tests on Testcontainers PostgreSQL | `OpenApiContractIT` (missing-operations list empty); job `system` (7 of 7 Playwright tests on the compose stack) | done, CI |
| Modular code | 7 libraries (Java 17, `qopt-scenario` included) and 5 service-side modules (Java 25) | `check-class-versions.py` in job `java`; job `libraries-jdk17` | done, CI |

## 2. Maximum
| Requirement | Implementation | Evidence | State |
|---|---|---|---|
| CI/CD: image, registry, deploy with secrets | images from `docker/java-service.Dockerfile` and `qopt-web/Dockerfile`, pushed to GHCR, deployed through the Coolify API | `deploy` job: build and push succeed; Coolify step not configured | registry: done, CI; deploy: **owner task** |
| Several independently deployable services | `qopt-api`, `qopt-ingest`, `qopt-worker` + `qopt-migrate` job (ADR 0017), one database role each | `DatabasePrivilegesIT`, separate images | done, CI |
| Message queue | Kafka (ADR 0018): batch, analysis, verification, key-rotation topics and dead-letter topics | `IngestIT`, `WorkerEventsIT`, verification ITs | done, CI |
| Caching (Redis) | sessions, ingest key cache, role and verification-option caches (ADR 0022) | `IngestIT` (rotated key refused at once), cache tests | done, CI (`IngestIT` has a timing-dependent row count, section 3) |
| Prometheus + Grafana | meters in every service; four dashboards in `deploy/grafana/dashboards` | `*ObservabilityIT`, job `observability` | done, CI; live dashboards after deployment |
| Centralised logs | Loki + Alloy (`deploy/loki`, `deploy/alloy`) | job `observability` | done, CI |
| Correlation-ID tracing | Micrometer Tracing (OpenTelemetry bridge), `traceparent` over HTTP and Kafka, `X-Trace-Id`, `reference` in errors | worker observability IT, API Kafka header IT | done, CI |
| Alerting | `deploy/prometheus/alerts.yml`, Alertmanager to Telegram | `promtool test rules`, `amtool check-config` in job `observability` | rules: done, CI; **needs the owner's Telegram bot** |
| Quality gates, coverage ≥ 80 %, deploy only if all pass | JaCoCo 80 %, Checkstyle, SpotBugs, SonarQube Community (`sonar-gate.sh`) on `main`, scans; `deploy.yml` only after a green `ci` | SonarQube gate in CI: **ERROR**: coverage 93.3 % and duplication 0.5 % pass, reliability E (13 bugs) and security D (11 vulnerabilities) fail. The B15 local run had passed (0 bugs, 0 vulnerabilities); the findings are newer or differ on the runner. The SonarQube step and the scans run with `continue-on-error` (`TODO(ci-scans)` in `ci.yml`), so `deploy` is not blocked by them | JaCoCo, Checkstyle, SpotBugs: done, CI; **SonarQube and scans not yet blocking** |

## 3. Open
- **Done since the first version:** CI runs on the self-hosted runner (the billing block is gone); B12 system test
  in CI; B17 load and stress test (`docs/testing/load/README.md` section 1, one run per mode); ADR 0030, 0035, 0037.
- **The last three finished `ci` runs on `main` failed (2026-11-30); analysed, neither cause is in the product code:**
  - `system` (`622baa2`, `afa52aa`): every `system` job on the second runner `hetzner-ci-2` has failed since its
    first run on 2026-11-29 with `Bind for 127.0.0.1:28190 failed: port is already allocated`. The runner uses port
    base 28188 (`ci.yml`, step "Start the stack"), and the PostgreSQL port 28190 is held by something else on the
    shared host; on `hetzner-ci` the same job passes. Fix: free the port on the host, or let the script pick free
    ports (the system test does not need the PostgreSQL port on the host).
  - `java` (`610c9b5`): `IngestIT.rotatedKeyIsRefusedRightAfterTheEvent` expects exactly 3 `ingest_batch` rows, but
    its `await()` polls with the old key, and every poll that comes before the key-rotation event is consumed is
    accepted (202) and writes one more row ([run 46386449398](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/runs/46386449398):
    4 rows). A timing-dependent test, not a defect in the cache eviction; fix: compare the row count before and
    after the last ingest instead of the absolute number.
- **Findings to fix before the gates can block (`TODO(ci-scans)`):** SonarQube bugs and vulnerabilities, 26 gitleaks
  findings (#235), 2 Trivy HIGH, Dependency-Check without an NVD key.
- **Thesis-level limit:** the PetClinic owner list is still refused by the replay: the collector records parameter
  shapes, not values, and the worker has no page size for `FETCH FIRST ?` (#193).
- **Owner tasks** (`deployment.md` section 11.1): Coolify resource from `deploy/compose.prod.yml`; domain or
  `sslip.io` name; `COOLIFY_URL`, `COOLIFY_TOKEN`, `COOLIFY_RESOURCE_UUID` secrets and `PUBLIC_HOST` variable; secrets
  in Coolify (incl. `POSTGRES_EXPORTER_PASSWORD`); GHCR read token; Telegram bot; `NVD_API_KEY`; review the ADRs
  accepted under delegation (0028, 0029, 0030, amendments of 0024 and 0025).
