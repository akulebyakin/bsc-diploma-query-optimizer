# Back-end architecture

Status: design accepted by the owner on 2026-11-25. Implementation follows
[`implementation-plan.md`](implementation-plan.md). Level: **System** (what is built). The research contribution
(verification gate, ADR 0001-0006) is unchanged; this document describes how the platform around it is built and
deployed so that it meets the university back-end criterion.

Numbers in this document (memory, timeouts, thresholds) are **proposals** until measured on the deployed system.

## 1. Decisions at a glance
| # | Decision | ADR |
|---|---|---|
| D1 | JPA (Hibernate) in the API service; Spring JDBC stays for bulk ingest and set-based analysis | [0016](../decisions/0016-jpa-in-the-api-service.md) |
| D2 | Three services (`qopt-api`, `qopt-ingest`, `qopt-worker`) and a one-shot migration job on one shared PostgreSQL database with one database role per service | [0017](../decisions/0017-three-services-and-a-migration-job.md) |
| D3 | Kafka for asynchronous events; the database stays the source of truth | [0018](../decisions/0018-kafka-for-asynchronous-events.md) |
| D4 | Keycloak sign-in through a backend for frontend (BFF); authorization from the platform database | [0019](../decisions/0019-keycloak-with-a-backend-for-frontend.md) |
| D5 | Java 25 and virtual threads for the services; user-facing libraries stay on Java 17 | [0020](../decisions/0020-java-25-and-virtual-threads-for-services.md) |
| D6 | REST conventions: resource URLs, Problem Details, Bean Validation, pagination, URI versioning, contract-first OpenAPI checked against springdoc output | [0021](../decisions/0021-rest-conventions-and-contract-sync.md) |
| D7 | Redis for HTTP sessions and two small caches | [0022](../decisions/0022-redis-for-sessions-and-caches.md) |
| D8 | Observability: JSON logs, trace IDs, Prometheus, Grafana, Loki, Alertmanager to Telegram | [0023](../decisions/0023-observability-stack.md) |
| D9 | Quality gates: tests, 80% line coverage, ArchUnit, static analysis, SonarQube in CI, dependency and image scans; deploy only when all pass | [0024](../decisions/0024-quality-gates-and-dependency-scanning.md) |
| D10 | Deployment: Docker images in GitHub Container Registry, Hetzner VM with Coolify, secrets in Coolify | [0025](../decisions/0025-deployment-on-hetzner-with-coolify.md) |
| D11 | Verification scenario documents (thesis feature, after the review) | [0026](../decisions/0026-verification-scenario-documents.md) |
| D12 | AI assistant behind the verification gate (thesis feature, after the review) | [0027](../decisions/0027-ai-assistant-behind-the-verification-gate.md) |

Superseded or amended: ADR 0007 (monolith, JDBC only) amended by 0016 and 0017; ADR 0009 (form sign-in) superseded
by 0019; ADR 0008 (Java versions) amended by 0020; ADR 0012 (database-polled worker) amended by 0017 and 0018.

### 1.1 In scope for the review (2026-12-02 to 2026-12-10) and out of scope
In scope: every operation of `docs/api/openapi.yaml` on the real database; the three services and Kafka; Keycloak;
Redis; observability with alerting; quality gates; automatic deployment from `main`.

Out of scope, with reasons (step 2 of the design discussion):

| Item | Reason |
|---|---|
| Kubernetes | Solves many replicas on many machines. One VM, one replica per service; Coolify with Docker Compose gives deploy, restart, secrets and TLS. |
| Separate API gateway | Traefik inside Coolify already routes by path and terminates TLS. |
| Service discovery | Docker Compose gives fixed DNS names. |
| Tracing back end (Tempo, Zipkin) | The criterion is correlation-ID tracing; trace IDs are in every log line and searchable in Loki. Tempo is a "Could" if memory allows. |
| More than one replica per service | Not graded; the design does not prevent it (no in-memory state, sessions in Redis, `SKIP LOCKED` job claims). |
| Database per service | Would split the documented 3NF schema; one database with one role per service instead (ADR 0017). |
| N+1 replay mapping, scenarios, AI assistant | Thesis work; designed here (ADR 0026, 0027), implemented after the review. |

## 2. System context (C4 level 1)
```mermaid
flowchart LR
    dev["Developer, tech lead, DBA, administrator<br/>[person]"]
    app["Target Spring application<br/>with the qopt collector starter<br/>[external software system]"]
    tdb[("Target PostgreSQL<br/>[external]")]
    qopt["Query Optimizer Platform<br/>detects inefficient queries, recommends changes,<br/>verifies them by replay on a database copy<br/>[software system]"]
    kc["Keycloak<br/>[identity provider, self-hosted]"]
    tg["Telegram<br/>[external, alert channel]"]
    gh["GitHub: repository, Actions, Container Registry<br/>[external]"]

    dev -->|"uses the web interface (HTTPS)"| qopt
    app -->|"sends masked statement batches (HTTPS, project key)"| qopt
    app --> tdb
    tdb -.->|"pg_dump file copied by a DBA (scp)"| qopt
    qopt -->|"OpenID Connect sign-in"| kc
    dev -->|"signs in"| kc
    qopt -->|"alerts"| tg
    gh -->|"images and deploy trigger"| qopt
```
The platform never connects to the target database (ADR 0005); it receives a `pg_dump -Fc` file in a server folder
(ADR 0010).

## 3. Containers (C4 level 2)
```mermaid
flowchart TB
    browser["Browser: qopt-web SPA<br/>[React, TypeScript]"]
    starter["Collector starter in the target app<br/>[Java 17 library]"]

    subgraph vm["Hetzner VM, Coolify (Docker Compose)"]
        traefik["Traefik<br/>[reverse proxy, TLS]"]
        web["qopt-web<br/>[nginx, static SPA]"]
        api["qopt-api<br/>[Spring Boot 4, Java 25]<br/>JSON API, BFF sign-in, JPA"]
        ingest["qopt-ingest<br/>[Spring Boot 4, Java 25]<br/>collector endpoint, JDBC batch insert"]
        worker["qopt-worker<br/>[Spring Boot 4, Java 25]<br/>analysis and replay verification"]
        migrate["qopt-migrate<br/>[one-shot, Flyway]"]
        pg[("PostgreSQL 18<br/>databases qopt and keycloak")]
        kafka[["Kafka (KRaft, 1 broker)"]]
        redis[("Redis<br/>sessions, caches")]
        kc["Keycloak"]
        replay[("Replay containers<br/>PostgreSQL per job")]
        snaps[/"Snapshot folder<br/>(host volume)"/]
        subgraph obs["Observability"]
            prom["Prometheus"]
            am["Alertmanager"]
            graf["Grafana"]
            loki["Loki"]
            alloy["Grafana Alloy"]
        end
    end

    browser -->|"HTTPS"| traefik
    starter -->|"HTTPS POST /api/v1/ingest"| traefik
    traefik -->|"/"| web
    traefik -->|"/api/**, /oauth2/**, /login/**, /logout"| api
    traefik -->|"/api/v1/ingest"| ingest
    traefik -->|"auth.domain"| kc
    traefik -->|"grafana.domain"| graf

    api -->|"JPA, role qopt_api"| pg
    ingest -->|"JDBC, role qopt_ingest"| pg
    worker -->|"JDBC, role qopt_worker"| pg
    migrate -->|"Flyway, role app_admin"| pg
    kc --> pg

    api -->|"publish verification.requested, analysis.requested"| kafka
    ingest -->|"publish ingest.batch-received"| kafka
    kafka -->|"consume"| worker
    worker -->|"publish *.completed"| kafka
    kafka -->|"consume (cache eviction)"| api
    api -->|"publish project.key-rotated"| kafka
    kafka -->|"consume (cache eviction)"| ingest

    api --> redis
    ingest --> redis
    api -->|"OIDC, Admin API"| kc
    worker -->|"Docker socket"| replay
    api -.->|"read-only"| snaps
    worker -.->|"read-only"| snaps

    alloy -->|"container logs"| loki
    prom -->|"scrape /actuator/prometheus"| api
    prom --> ingest
    prom --> worker
    prom --> am
    graf --> prom
    graf --> loki
```

| Container | One job | Owns (writes) | Reads |
|---|---|---|---|
| `qopt-api` | JSON API of the SPA and of experiment scripts | projects, snapshots, users and roles, decisions (recommendation status), verification requests | everything through JPA entities and the UI views; users only masked unless needed for the own account |
| `qopt-ingest` | Accept collector batches quickly and store them | `ingest_batch`, `statement_event`, `statement_text`, `query_fingerprint`, `endpoint`, `code_location` | `project` (token digest) |
| `qopt-worker` | Heavy work on isolated database copies: analysis (detection, recommendations) and replay verification | `analysis_run`, `problem*`, evidence tables, `recommendation*` (creation), `verification_run` (status), `verification_measurement`, `verification_verdict` | workload tables, snapshots |
| `qopt-migrate` | Bring the schema to the latest version, then exit | schema | - |

## 4. Module and package structure
```mermaid
flowchart LR
    subgraph libs["Libraries, Java 17 (used by target apps or by services)"]
        protocol["qopt-protocol"]
        core["qopt-collector-core"]
        s3["qopt-spring-boot3-starter"]
        s4["qopt-spring-boot4-starter"]
        verdict["qopt-verdict"]
        replayLib["qopt-replay"]
    end
    subgraph internal["Service side, Java 25"]
        commons["qopt-service-commons<br/>events, error codes, reference enums,<br/>logging and tracing setup"]
        migrateM["qopt-migrate"]
        apiM["qopt-api"]
        ingestM["qopt-ingest"]
        workerM["qopt-worker"]
    end
    s3 --> core --> protocol
    s4 --> core
    ingestM --> protocol
    ingestM --> commons
    workerM --> commons
    workerM --> replayLib --> verdict
    apiM --> commons
    apiM -.->|"test scope: migrations"| migrateM
    ingestM -.->|"test scope"| migrateM
    workerM -.->|"test scope"| migrateM
    apiM -.->|"test scope: statement counting"| s4
```
`qopt-service-commons` holds contracts and cross-cutting configuration only, no business logic. A shared domain
library would couple the services; shared message contracts are like a shared OpenAPI file. The one function it
holds, the statement fingerprint, is part of the data contract between ingest and the analysis (ADR 0029).

Packages inside a service are by feature, layered inside (example `qopt-api`):
```
io.github.akulebyakin.qopt.api
├─ project/        web/ (ProjectController, dto/, ProjectMapper) · service/ (ProjectService) · persistence/ (ProjectEntity, ProjectRepository)
├─ snapshot/  problem/  suggestion/  verification/  user/  session/  analysis/
├─ security/       SecurityConfig, PlatformOidcUserService, CurrentUser, Roles
├─ config/         JpaConfig (CurrentUserJpaTransactionManager), KafkaConfig, CacheConfig, OpenApiConfig
└─ error/          ApiExceptionHandler, ApiException, ErrorCode mapping
```
ArchUnit rules (test, fail the build): `web` depends only on `service` and `dto`; `service` may use `persistence`;
`persistence` depends on nothing above it; entity classes never appear in controller signatures; a feature never uses
another feature's `persistence` package; no class outside `config` and `security` reads `Environment` directly.

## 5. Persistence (ADR 0016)
- Flyway owns the schema; `spring.jpa.hibernate.ddl-auto=validate` makes `qopt-api` refuse to start when a mapped
  column differs. Chain of checks: `docs/database` ↔ database (`SchemaMatchesDocumentationIT`) ↔ entities (validate).
- Entities: `ProjectEntity`, `SnapshotEntity`, `UserAccountEntity` (roles as element collection of `Role`),
  `ProblemEntity`, `ProblemDetectionEntity` (`@EmbeddedId`), `RecommendationEntity` with `@Inheritance(JOINED)` and
  discriminator `kind` (`IndexRecommendation`, `OrmFixRecommendation`, `RewriteRecommendation`),
  `StatusHistoryEntity` (`@Immutable`), `VerificationRunEntity`, `VerificationVerdictEntity` (`@Immutable`, `@MapsId`),
  `RoleEntity` (`@Immutable`); step B10 added the read-only `VerificationMeasurementEntity` and `AnalysisRunEntity`
  (`@Immutable`), step B8 the read-only `EndpointEntity` (names for the endpoint filter), ADR 0034 the read-only
  `RecommendationProblemEntity` (further problems of an index suggestion, `@EmbeddedId`). JSONB columns through
  `@JdbcTypeCode(SqlTypes.JSON)`.
- Reference codes are Java enums in `qopt-service-commons`; `ReferenceDataIT` checks that each enum equals its table.
- Lists read the existing views (`v_problem_list`, `v_recommendation_overview`, `v_verification_summary`,
  `v_user_account_masked`) as immutable entities: one query per page, masking done in the database.
- Fetching: every `@ManyToOne(fetch = LAZY)`; no `@OneToMany` except role codes; detail reads use `@EntityGraph` or
  `JOIN FETCH`; `spring.jpa.open-in-view=false`; `hibernate.default_batch_fetch_size=50` as a safety net;
  statement-count tests per endpoint (same count for 1 and 50 rows).
- Audit: `CurrentUserJpaTransactionManager` runs `set_config('qopt.current_user_id', …, true)` at the start of each
  transaction, so the existing audit and history triggers keep working.
- Concurrency: decisions lock the recommendation (`PESSIMISTIC_WRITE`) and compare `expectedStatus`; the partial
  unique index `verification_run_one_active_uq` guards one active verification per suggestion and is translated to 409.
- New migrations (details in the implementation plan): service roles and grants (V14), `SECURITY DEFINER` refresh
  function for the materialized view (V15), `user_account.idp_subject` and nullable `password_hash` (V16),
  `CANCELLED` verification status and index `verification_run (project_id, requested_at DESC)` (V17).

## 6. API layer (ADR 0021)
- Contract-first: `docs/api/openapi.yaml` stays the source. springdoc generates `/v3/api-docs` from the code; a test
  compares it with the file (openapi-diff) and fails on any difference in paths, operations, parameters, schemas or
  response codes. The SPA side already checks the file with `npm run api:check`, and its mock contract test checks MSW.
- Base path `/api/v1`; a breaking change creates `/api/v2`. Additive changes stay in v1.
- Resource URLs and HTTP methods only; the two action URLs of the draft become `PATCH /verifications/{id}`
  (`{"status":"CANCELLED"}`) and `PATCH /users/{id}` (`{"active":false}`). `POST /suggestions/{id}/decision` creates
  a decision. Experiment endpoints: `POST /projects/{id}/analyses` (202) and `GET /projects/{id}/analyses/latest`.
- DTOs are Java records in `web/dto`, mapped by hand-written mappers (unit tested); entities never leave the service
  layer.
- Bean Validation on bodies (`@Valid`) and on path and query parameters (`@Validated`); violations become
  `fieldErrors` with the contract codes (`REQUIRED`, `FORMAT`, `TOO_LONG`, `TOO_SHORT`, `OUT_OF_RANGE`).
- Errors: one `@RestControllerAdvice` (extends `ResponseEntityExceptionHandler`) returns `application/problem+json`
  (RFC 9457) with `code`, optional `fieldErrors`, and `reference` = short trace ID; 500 never carries a stack trace or
  exception message. Domain exceptions carry an `ErrorCode` enum that knows its HTTP status
  (422 `VALIDATION_FAILED` as in the contract, 400 `MALFORMED_REQUEST` for a body that is not JSON, 401
  `UNAUTHENTICATED`, 403 `FORBIDDEN`, 404 `NOT_FOUND`, 405/406/415 with their own codes, 409 conflicts, 500 `INTERNAL`).
- Pagination for growing lists (problems, suggestions, verifications, users): `page` (from 0) and `size`
  (default 50, maximum 200), stable sort with the ID as tie breaker; the list envelope gains a `page` object
  (`number`, `size`, `totalElements`, `totalPages`). Additive, so the SPA keeps working.

## 7. Request flow: start a verification
```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (SPA)
    participant T as Traefik
    participant A as qopt-api
    participant R as Redis
    participant P as PostgreSQL
    participant K as Kafka
    participant W as qopt-worker
    participant C as Replay container

    B->>T: POST /api/v1/suggestions/42/verifications<br/>Cookie SESSION, X-XSRF-TOKEN, traceparent
    T->>A: forward
    A->>R: load session (user, roles)
    A->>A: CSRF check, @PreAuthorize(DEVELOPER, TECH_LEAD or DBA), Bean Validation
    A->>P: BEGIN, set_config(current_user_id), load suggestion and snapshot
    A->>P: INSERT verification_run (QUEUED)
    alt another verification active (unique index)
        P-->>A: unique violation
        A-->>B: 409 problem+json VERIFICATION_RUNNING, runningVerificationId
    end
    A->>P: COMMIT
    A-)K: after commit: verification.requested {verificationId}<br/>headers: traceparent
    A-->>B: 201 Verification (QUEUED), traceId in response header
    K-)W: verification.requested
    W->>P: claim job (UPDATE … WHERE status = 'QUEUED' … SKIP LOCKED) → RUNNING
    W->>C: start PostgreSQL (pinned digest, CPU and memory limits), restore snapshot, clone before/after
    loop warm-up 3, then n ≥ 10 interleaved runs
        W->>C: BEGIN, focused workload, ROLLBACK (timed)
    end
    W->>P: INSERT measurements, verdict (trigger sets DONE)
    W-)K: verification.completed {verificationId, verdict}
    K-)A: verification.completed → evict cached options
    B->>A: GET /api/v1/verifications/77 (polling)
    A-->>B: 200 DONE with verdict, ratio and 95% CI
```
If the Kafka message is lost, a sweep in the worker re-reads QUEUED jobs older than the sweep interval, so the
job is delayed, not lost. A duplicate message finds the job no longer QUEUED and does nothing.
An `Error` during one job (for example `NoClassDefFoundError`, `StackOverflowError`) ends that job as FAILED and
leaves the listener running; only errors that make the JVM unusable (`OutOfMemoryError`, other `VirtualMachineError`s
except `StackOverflowError`) are thrown on (ADR 0030).

## 8. Security (ADR 0019)
- Keycloak realm `qopt` (export in `deploy/keycloak/realm-qopt.json`, no secrets): confidential client `qopt-api`
  (authorization code with PKCE, BFF), client `qopt-scripts` (client credentials, experiment scripts), client
  `qopt-api-admin` (client credentials, `manage-users` only, for the Admin API), client `grafana`. Password policy
  (length, not the user name, history) and hash algorithm Argon2 set explicitly in the realm; brute-force
  detection on (closes the "no lockout" limitation of ADR 0009).
- Authentication in Keycloak, authorization in the platform: after sign-in, `PlatformOidcUserService` finds
  `user_account` by `idp_subject` (or links a verified e-mail once), rejects inactive or unknown accounts, loads the
  roles from `user_role` and updates `last_login_at`.
- Browser chain: `oauth2Login`, session in Redis (`SESSION`, HttpOnly, Secure, SameSite=Lax), CSRF token in the
  `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header, `401 problem+json` instead of redirects for `/api/**`, logout with
  OIDC RP-initiated logout. Tokens never reach JavaScript.
- Script chain: requests with `Authorization: Bearer` are checked as JWT resource-server requests (issuer
  `auth.domain/realms/qopt`); the service-account subject maps to a platform user with its roles.
- Ingest: project key (random 32 bytes, SHA-256 digest stored, ADR 0007) in `qopt-ingest`; unchanged.
- Roles: enum `Role` (`DEVELOPER`, `TECH_LEAD`, `DBA`, `ADMINISTRATOR`), authority constants in `Roles`; method
  security (`@PreAuthorize`) with the rules of the UX specification section 3.3; the role-matrix test covers every
  operation.
- Actuator only on the management port (not routed by Traefik): `health`, `info`, `prometheus`.
- Secrets only in environment variables injected by Coolify; none in the repository (gitleaks in CI).

## 9. Asynchronous messaging, caching, correlation (ADR 0018, 0022, 0023)
| Topic | Producer | Consumer | Key | Purpose |
|---|---|---|---|---|
| `qopt.ingest.batch-received` | ingest | worker | projectId | trigger automatic analysis (at most once per `qopt.analysis.min-interval` per project) |
| `qopt.analysis.requested` | api | worker | projectId | analysis on demand (experiment scripts) |
| `qopt.analysis.completed` | worker | api | projectId | cache eviction |
| `qopt.verification.requested` | api | worker | projectId | run a queued verification |
| `qopt.verification.completed` | worker | api | projectId | cache eviction |
| `qopt.project.key-rotated` | api | ingest | projectId | evict the key cache at once |
| `*.DLT` | Spring Kafka | operators | - | messages that failed after retries, unreadable ones and those whose handling threw an `Error` (ADR 0030) |

Events are Java records in `qopt-service-commons` with `eventId`, `schemaVersion`, `occurredAt`. Publishing happens
after commit; consumers are idempotent. Redis: sessions (api), key digest → project cache (ingest, evicted by
`project.key-rotated`, TTL as a fallback), reference data cache (`roles`). Correlation: Micrometer Tracing with the
OpenTelemetry bridge propagates W3C `traceparent` over HTTP and Kafka headers and writes `traceId` and `spanId` into
every JSON log line; the API returns the trace ID in a response header and as `reference` in errors.

## 10. Observability (ADR 0023)
- Logs: Spring Boot structured logging (ECS JSON on the console); Grafana Alloy collects container logs into Loki
  (retention 7 days, proposal); no personal data, keys or bind values in logs (NFR4 scan extended to all services).
- Metrics: Actuator and Micrometer; custom `qopt_ingest_batches_total{result}`, `qopt_ingest_statements_total`,
  `qopt_analysis_duration_seconds`, `qopt_verification_duration_seconds`, `qopt_verification_total{status,verdict}`,
  `qopt_verification_queue_depth`, `qopt_events_publish_failures_total`; `postgres_exporter` for the database.
- Grafana (sign-in through Keycloak), provisioned from `deploy/grafana/`: service overview (rate, errors, duration per
  endpoint), JVM, pipeline (ingest → analysis → verification), logs with trace-ID search.
- Alerts (`deploy/prometheus/alerts.yml`, tested with `promtool test rules`): service down, 5xx rate, API p95,
  verification backlog, failed verifications, event publish failures; Alertmanager sends to Telegram.

## 11. Testing and quality gates (ADR 0024)
Unit tests (JUnit 5, Mockito, AssertJ, jqwik), web slice tests with security, JPA tests on Testcontainers
PostgreSQL with Flyway, integration tests with Testcontainers Kafka, Redis and Keycloak, contract tests (openapi-diff,
existing mock contract test), ArchUnit, statement-count tests, a system test of the Docker Compose stack with Playwright
against the real API, PIT on core logic. Gates on every pull request and on `main`: all tests, JaCoCo 80% lines per
module, Checkstyle, SpotBugs, SonarQube Community (started inside the CI job, custom gate on overall code),
OWASP Dependency-Check, `npm audit`, Trivy image scan, gitleaks. The deploy job runs on `main` only and needs every
gate.

## 12. Deployment (ADR 0025)
Images `ghcr.io/akulebyakin/qopt-{api,ingest,worker,migrate,web}` tagged with the commit SHA, built by CI. Coolify on
the Hetzner VM (8 GB) runs `deploy/compose.prod.yml`; CI sets the image tag and triggers the deployment through the
Coolify API after all gates pass. Secrets live in Coolify's environment variables. `qopt-migrate` runs first
(`depends_on: service_completed_successfully`). The SPA is built with `VITE_API_MOCK=false` and served on the same
origin as the API; the mock build stays for the Cloudflare demo and the tests.

Memory budget (estimates, to be measured after the first deployment): Coolify 0.5-1 GB, PostgreSQL 0.5 GB,
Keycloak 0.7 GB, Kafka 0.8 GB, three services 1.5 GB, Redis and observability 1 GB, one replay container 1 GB.
Container memory limits are set in the compose file; one verification at a time; replay containers limited to 1 GB
(recorded with every result, ADR 0005).

Measured since (step B17, local compose stack, `docs/testing/load/README.md` and `deployment.md` section 10): idle,
PostgreSQL, Kafka, Redis, Keycloak and the three services together used about 1.8 GB; under load `qopt-api` needed more
than 512 MB, so its limit is 768 MB and every Java image sizes its heap at 50% of the container limit. The budget above
stays an estimate for the VM until it is measured there.

## 13. Thesis features after the review
- Verification scenario documents (ADR 0026): versioned, schema-validated description of what to replay and how;
  defaults generated; stored with each run; runnable headless.
- AI assistant (ADR 0027): explains and proposes candidates; every candidate passes the same verification gate;
  rewrites must return the same rows.
- N+1 replay mapping (PLAN.md step 9) and the loop-closing re-analysis after a user applies a change.

## 14. Criterion map
The current state of each row, with the tests and checks that show it, is in
[`criterion-status.md`](criterion-status.md).

Where each requirement of the back-end criterion is (or will be) implemented. "Plan" refers to steps in
[`implementation-plan.md`](implementation-plan.md).

### Minimum
| Criterion | Where | Plan |
|---|---|---|
| Modern framework | Spring Boot 4 in all services | B2 |
| Database and ORM | PostgreSQL, Flyway; Hibernate/JPA in `qopt-api` (section 5) | B3, B6, B8-B10 |
| Layered architecture, SOLID | feature packages with `web`/`service`/`persistence`, ArchUnit rules (section 4) | B6 |
| API in OpenAPI/Swagger | `docs/api/openapi.yaml`, springdoc, Swagger UI, openapi-diff test (section 6) | B1, B6 |
| Global error handling | `ApiExceptionHandler`, Problem Details (section 6) | B6 |
| Structured logging | ECS JSON logs in every service (section 10) | B6, B14 |
| Production deployment reachable externally | Hetzner + Coolify, HTTPS (section 12) | B13, B16 |
| Unit tests ≥ 70% coverage proven by a tool | JaCoCo gate (80%) and aggregate report | B15 |
| No paid libraries | all dependencies open source; license check in the dependency scan step | B15 |
| Dependency vulnerability scan | OWASP Dependency-Check, `npm audit`, Trivy, Dependabot | B15 |
| JSON | all API responses `application/json` or `application/problem+json` | B6-B10 |
| No secrets in the repository | env variables, Coolify secrets, gitleaks | B16 |
| Automatic deployment from the latest commit | CI deploy job on `main` | B16 |
| No hand-rolled crypto or JWT | Keycloak, Spring Security OAuth2 client and resource server, `SecureRandom` + JDK SHA-256 for project keys | B7 |
| No stubs; every endpoint on the real database | all operations implemented; system test against the deployed stack | B8-B12 |
| Modular code | Maven modules (section 4) | B2 |

### Maximum
| Criterion | Where | Plan |
|---|---|---|
| CI/CD: image, registry, deploy with secrets | GHCR, Coolify API, Coolify secrets | B13, B16 |
| Several independently deployable microservices | `qopt-api`, `qopt-ingest`, `qopt-worker` (+ migration job) | B4, B5, B6 |
| Message queue | Kafka topics (section 9) | B4, B5, B10 |
| Caching (Redis) | sessions, key cache, reference cache | B4, B7, B8 |
| Prometheus + Grafana | section 10 | B14 |
| Centralized logs | Loki + Alloy | B14 |
| Correlation-ID tracing | Micrometer Tracing, `traceparent` over HTTP and Kafka | B6, B10 |
| Alerting | Alertmanager → Telegram | B14 |
| Quality gates, coverage ≥ 80%, deploy only if all pass | section 11 | B15, B16 |

### Deductions to avoid
| Deduction | Countermeasure |
|---|---|
| Weak hashing | Keycloak with Argon2 set in the realm; existing bcrypt/Argon2 `CHECK` stays for legacy hashes |
| Plain-text secrets | env variables only; gitleaks; no default passwords |
| Missing input validation | Bean Validation on every body and parameter; `BatchValidator` in ingest |
| Unhandled exceptions | global handler; 500 with reference only; test that an unexpected exception gives problem+json |
| Wrong HTTP status codes | status per `ErrorCode`; role-matrix and contract tests check codes |
| DB fields not matching the docs | `ddl-auto=validate` + `SchemaMatchesDocumentationIT` |
| Missing API docs | contract file + Swagger UI + diff test |
| Unreadable code | Javadoc on public types, Checkstyle, SonarQube |
| Inefficient queries | lazy fetching, views for lists, indexes, statement-count tests |
| Hardcoded config | `@ConfigurationProperties` with validation, env variables |
| No layering | ArchUnit |
| Magic strings | enums for reference codes, roles, error codes, topic names in constants |
| Duplicated code | SonarQube duplication condition in the gate |
| Coverage < 70% | JaCoCo gate at 80% |
| Non-REST URLs | action URLs removed (section 6) |
