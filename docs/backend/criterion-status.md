# Back-end criterion: status and evidence

State on 2026-12-07 (CI and deployment as recorded in [`docs/cicd/README.md`](../cicd/README.md)). Design:
[`architecture.md`](architecture.md) · Steps: [`implementation-plan.md`](implementation-plan.md) · Runbook:
[`deployment.md`](deployment.md) · ADR 0016-0037.

## 1. Minimum
| Requirement | Implementation | Evidence | State |
|---|---|---|---|
| Modern framework | Spring Boot 4 in `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate` (Java 25) | root `pom.xml` | done |
| Database and ORM | PostgreSQL 18, Flyway in `qopt-migrate`; Hibernate/JPA in `qopt-api` (`ddl-auto=validate`); JDBC for bulk ingest and analysis (ADR 0016) | `SchemaMatchesDocumentationIT`, context start with `validate`; job `database-scripts` | done, CI |
| Layers, SOLID | feature packages with `web`/`service`/`persistence` | `ArchitectureTest` (ArchUnit) | done, CI |
| API documented in OpenAPI | `docs/api/openapi.yaml` (36 of 36 operations); springdoc and Swagger UI | `OpenApiContractIT` (no difference allowed), `npm run api:check`; job `api-docs` | done, CI |
| Global error handling | `ApiExceptionHandler`, RFC 9457 Problem Details with `ErrorCode` and `reference` | `ApiExceptionHandlerTest`, `ProblemFactoryTest` | done, CI |
| Structured logging | ECS JSON logs with trace IDs (`ObservabilityAutoConfiguration`) | `*ObservabilityIT`; job `observability` | done, CI |
| Production deployment reachable externally | `deploy/compose.prod.yml` (Traefik, Coolify); runbook `deployment.md` §11 | https://qopt.kulebiakin.com since 2026-12-07 (`deployment.md` §11.8) | done |
| Unit tests, coverage proven by a tool | JaCoCo per module, gate 80 % of lines (`coverage.line.minimum`) | CI: gate met; SonarQube measures 93.3 % overall (line 95.7 %, branch 88.0 %) | done, CI |
| No paid libraries | licence report in job `dependency-scan`, allow list in the root `pom.xml` | B15 run: 404 artifacts, all open source | done |
| Dependency vulnerability scan | OWASP Dependency-Check, `npm audit --omit=dev`, Trivy, Dependabot; blocking | Trivy green; Dependency-Check runs with `NVD_API_KEY` and reports CVSS ≥ 7.0 findings ([cicd](../cicd/README.md)) | running; **findings not triaged** |
| JSON | `application/json` and `application/problem+json` only | contract test | done, CI |
| No secrets in the repository | environment variables, `.env.example` without values | `secret-scan` (gitleaks, full history), blocking; checked findings allowlisted with reasons in `.gitleaks.toml` | done, CI |
| Automatic deployment from the latest commit | `deploy.yml` after a green `ci` on `main`; `rollback.yml` | deploy 77 (47778424212): images, Coolify, smoke check green | done, CI; rollback never run |
| No hand-rolled crypto or JWT | Keycloak (Argon2, brute-force detection), Spring Security OAuth2; project keys: `SecureRandom` + SHA-256 | `BrowserSignInIT`, `BearerTokenIT`, realm check script | done, CI |
| No stubs, every endpoint on the real database | 36 of 36 operations (`setUserRoles`: ADR 0038; scenarios: ADR 0042; live telemetry: `docs/realtime/`), integration tests on Testcontainers PostgreSQL | `OpenApiContractIT` (missing-operations list empty); job `system` (7 of 7 Playwright tests on the compose stack) | done, CI |
| Modular code | 9 libraries (Java 17, `qopt-scenario` and `qopt-compare` included) and 5 service-side modules (Java 25) | `check-class-versions.py` in job `java`; job `libraries-jdk17` | done, CI |

## 2. Maximum
| Requirement | Implementation | Evidence | State |
|---|---|---|---|
| CI/CD: image, registry, deploy with secrets | images pushed to GHCR, deployed through the Coolify API | deploy 77 | done, CI |
| Several independently deployable services | `qopt-api`, `qopt-ingest`, `qopt-worker` + `qopt-migrate` job (ADR 0017), one database role each | `DatabasePrivilegesIT`, separate images | done, CI |
| Message queue | Kafka (ADR 0018): batch, analysis, verification, key-rotation topics and dead-letter topics | `IngestIT`, `WorkerEventsIT`, verification ITs | done, CI |
| Caching (Redis) | sessions, ingest key cache, role and verification-option caches (ADR 0022) | `IngestIT` (rotated key refused at once), cache tests | done, CI |
| Prometheus + Grafana | meters in every service; four dashboards in `deploy/grafana/dashboards` | `*ObservabilityIT`, job `observability` | done, CI; live dashboards after deployment |
| Centralised logs | Loki + Alloy (`deploy/loki`, `deploy/alloy`) | job `observability` | done, CI |
| Correlation-ID tracing | Micrometer Tracing (OpenTelemetry bridge), `traceparent` over HTTP and Kafka, `X-Trace-Id`, `reference` in errors | worker observability IT, API Kafka header IT | done, CI |
| Alerting | `deploy/prometheus/alerts.yml`, Alertmanager to Telegram | `promtool test rules`, `amtool check-config` | rules: done, CI; **Telegram token still a placeholder** |
| Quality gates, coverage ≥ 80 %, deploy only if all pass | JaCoCo 80 %, Checkstyle, SpotBugs, SonarQube gate, scans; `deploy.yml` only after a green `ci` | Sonar gate OK (ratings A) and blocking since PR #252 ([cicd](../cicd/README.md)) | done, CI |

## 3. Open
| Item | Owner |
|---|---|
| Triage Dependency-Check findings (CVSS ≥ 7.0) | coding role |
| Run `rollback.yml` once | owner |
| Telegram bot token for alerts; rotate the Coolify API token | owner |
