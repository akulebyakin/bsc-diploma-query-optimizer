# Back-end criterion: status and evidence

State of `main` on 2026-11-25 after steps B1-B17 (the deployment itself waits for the owner, section 3). Each row names where the
requirement is implemented and how it was checked. "Local" means `./mvnw -B -ntp verify` on JDK 25 with Docker in a
development container (Testcontainers), with one excluded test method (`ReplayIT#indexVariantPrefixLikeWithTextPatternOps`,
which needs cgroup v2 limits that nested Docker does not expose). GitHub Actions has not run any job yet (billing,
owner task), so no row is marked as checked in CI.

Design: [`architecture.md`](architecture.md) · Plan: [`implementation-plan.md`](implementation-plan.md) ·
Deployment and runbook: [`deployment.md`](deployment.md) · Decisions: ADR 0016-0029 in `docs/decisions/`.

## 1. Minimum
| Requirement | Implementation | Evidence | State |
|---|---|---|---|
| Modern framework | Spring Boot 4 in `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate` (Java 25) | root `pom.xml` | done |
| Database and ORM | PostgreSQL 18, Flyway in `qopt-migrate`; Hibernate/JPA entities in `qopt-api` (`ddl-auto=validate`); JDBC kept for bulk ingest and analysis (ADR 0016) | `SchemaMatchesDocumentationIT`, context start with `validate` | done, local |
| Layers, SOLID | feature packages with `web`/`service`/`persistence` | `qopt-api/.../architecture/ArchitectureTest.java` (ArchUnit) | done, local |
| API documented in OpenAPI | `docs/api/openapi.yaml` (all 27 operations implemented); springdoc and Swagger UI in `qopt-api` | `qopt-api/.../contract/OpenApiContractIT.java` requires no difference; `npm run api:check` in `qopt-web` | done, local |
| Global error handling | `qopt-api/.../error/ApiExceptionHandler.java`, RFC 9457 Problem Details with `ErrorCode` and `reference` | `ApiExceptionHandlerTest`, `ProblemFactoryTest` | done, local |
| Structured logging | ECS JSON logs with trace IDs: `qopt-service-commons/.../observability/ObservabilityAutoConfiguration.java` | `ObservabilityAutoConfigurationTest`, per-service `*ObservabilityIT` | done, local |
| Production deployment reachable externally | `deploy/compose.prod.yml` (Traefik routes, Coolify), runbook in `deployment.md` section 11 | stack smoke test (`scripts/docker/stack-smoke.sh`) passed in the producing session; no public deployment yet | **owner task** (Coolify resource, domain, secrets) |
| Unit tests, coverage proven by a tool | JaCoCo per module, gate 80% of lines (`coverage.line.minimum` in the root `pom.xml`) | full local verify after B11: gate met in all 11 modules | done, local |
| No paid libraries | licence report (`dependency-scan` job, allow list in the root `pom.xml`) | producing session of B15: 404 third-party artifacts, all open source | done, local |
| Dependency vulnerability scan | OWASP Dependency-Check, `npm audit --omit=dev`, Trivy (`scripts/ci/scan-images.sh`), Dependabot | Trivy and npm audit passed locally; Dependency-Check needs `NVD_API_KEY` (fails closed without it) | done; Dependency-Check **needs the owner's NVD key** |
| JSON | `application/json` and `application/problem+json` only | contract test | done |
| No secrets in the repository | environment variables, `.env.example` without values, gitleaks job | `secret-scan` job (gitleaks) | done |
| Automatic deployment from the latest commit | `.github/workflows/deploy.yml` (after a green `ci` run on `main`), `rollback.yml` | actionlint, scripts tested against a mock Coolify API | done; **needs Actions billing and Coolify secrets** |
| No hand-rolled crypto or JWT | Keycloak (Argon2, brute-force detection), Spring Security OAuth2 client and resource server; project keys: `SecureRandom` + JDK SHA-256 | `BrowserSignInIT`, `BearerTokenIT`, realm check script | done, local |
| No stubs, every endpoint on the real database | 27 of 27 operations in `qopt-api` (B6-B10; `setUserRoles` ADR 0038), integration tests on Testcontainers PostgreSQL | `OpenApiContractIT` (missing-operations list empty) | done, local |
| Modular code | Maven modules: 6 libraries (Java 17) and 5 service-side modules (Java 25) | `scripts/checks/check-class-versions.py` | done |

## 2. Maximum
| Requirement | Implementation | Evidence | State |
|---|---|---|---|
| CI/CD: image, registry, deploy with secrets | images from `docker/java-service.Dockerfile` and `qopt-web/Dockerfile`, pushed to GHCR, deployed through the Coolify API with secrets in Coolify | `deploy.yml`, `deployment.md` section 11 | written; **not run** (billing, Coolify) |
| Several independently deployable services | `qopt-api`, `qopt-ingest`, `qopt-worker` + `qopt-migrate` job (ADR 0017), one database role each | `DatabasePrivilegesIT`, separate images | done, local |
| Message queue | Kafka (ADR 0018): `ingest.batch-received`, `analysis.requested/completed`, `verification.requested/completed`, `project.key-rotated`, dead-letter topics | `IngestIT`, `WorkerEventsIT`, verification ITs in `qopt-api` | done, local |
| Caching (Redis) | sessions of `qopt-api`, key cache of `qopt-ingest`, role and verification-option caches (ADR 0022) | `IngestIT` (rotated key refused at once), cache tests | done, local |
| Prometheus + Grafana | meters in every service; `deploy/prometheus`, four dashboards in `deploy/grafana/dashboards` | `*ObservabilityIT`, `scripts/ci/check-observability.sh` | done; live dashboards after deployment |
| Centralised logs | Loki + Alloy (`deploy/loki`, `deploy/alloy`) | check script, local run with test doubles (B14a) | done |
| Correlation-ID tracing | Micrometer Tracing (OpenTelemetry bridge), `traceparent` over HTTP and Kafka headers, `X-Trace-Id` response header, `reference` in errors | worker observability IT (trace ID from `traceparent`), API Kafka header IT | done, local |
| Alerting | `deploy/prometheus/alerts.yml` (rule tests), Alertmanager to Telegram | `promtool test rules`, `amtool check-config` | done; **needs the owner's Telegram bot** |
| Quality gates, coverage ≥ 80%, deploy only if all pass | JaCoCo 80%, Checkstyle, SpotBugs, SonarQube Community in CI (`scripts/ci/sonar-gate.sh`), scans; `deploy.yml` runs only after a fully green `ci` | Sonar gate OK in the producing session of B15 (coverage 90.1%, duplication 0.3%, 0 bugs, 0 vulnerabilities) | done; CI needs billing |

## 3. Open at the time of writing
- **Done since the first version of this file:** B12 (#191) SPA on the real API and system test (6 of 6 on the compose
  stack, producing session); B17 (#194) load and stress test on the local stack (`docs/testing/load/README.md`
  section 1; one run per mode, so no claim about virtual threads beyond those runs); worker listeners survive an
  `Error` and the `LIKE ? ESCAPE` statement keeps one parameter shape per placeholder (#193, ADR 0030).
- **Thesis-level limit found on the way:** the PetClinic owner list is still refused by the replay because the
  collector records parameter shapes, not values, and the worker has no page size for `FETCH FIRST ?` (#193).
- **Not run anywhere yet:** any GitHub Actions job (billing); the deployment to the Hetzner VM; Dependency-Check with
  an NVD key; the load test on the VM.
- **Owner tasks** (`deployment.md` section 11.1): GitHub Actions billing; Coolify resource from `deploy/compose.prod.yml`;
  domain or `sslip.io` name; secrets in Coolify (including `POSTGRES_EXPORTER_PASSWORD`); GHCR read token; Telegram bot
  and chat; `NVD_API_KEY`; review the ADRs accepted under delegation (0028, 0029, 0030, amendments of 0024 and 0025);
  decide on the open Dependabot pull requests (close #182 and #184).
