# Back-end architecture

Status: accepted by the owner on 2026-11-25; implemented along [`implementation-plan.md`](implementation-plan.md).
Level: **System**. The research contribution (verification gate, ADR 0001-0006) is unchanged; this document covers
the platform around it. Numbers (memory, timeouts, thresholds) are **proposals** until measured on the deployed system.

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

Amended or superseded: 0007 (by 0016, 0017), 0008 (by 0020), 0009 (superseded by 0019), 0012 (by 0017, 0018).

### 1.1 In scope for the review (2026-12-02 to 2026-12-10) and out of scope
In scope: every operation of `docs/api/openapi.yaml` on the real database, the three services, Kafka, Keycloak,
Redis, observability with alerting, quality gates, automatic deployment from `main`. Out of scope:

| Item | Reason |
|---|---|
| Kubernetes | One VM, one replica per service; Coolify with Docker Compose gives deploy, restart, secrets, TLS |
| API gateway, service discovery | Traefik routes by path and terminates TLS; Compose gives fixed DNS names |
| Tracing back end (Tempo, Zipkin) | Criterion is correlation-ID tracing: trace IDs in every log line, searchable in Loki; Tempo is a "Could" |
| Several replicas per service | Not graded; not prevented (no in-memory state, sessions in Redis, `SKIP LOCKED` claims) |
| Database per service | Would split the 3NF schema; one database, one role per service (ADR 0017) |
| N+1 replay mapping, scenarios, AI assistant | Thesis work, designed here (ADR 0026, 0027), built after the review |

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
The platform never connects to the target database (ADR 0005); it receives a `pg_dump -Fc` file (ADR 0010).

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
    kafka -->|"consume (cache eviction; live telemetry, group qopt-api-live)"| api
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
| `qopt-api` | JSON API for the SPA and experiment scripts | projects, snapshots, users and roles, decisions, verification requests | everything via JPA and the UI views; users masked except the own account |
| `qopt-ingest` | Store collector batches quickly | `ingest_batch`, `statement_event`, `statement_text`, `query_fingerprint`, `endpoint`, `code_location` | `project` (token digest) |
| `qopt-worker` | Analysis and replay verification on isolated database copies | `analysis_run`, `problem*`, evidence tables, `recommendation*` (creation), `verification_run` (status), `verification_measurement`, `verification_verdict` | workload tables, snapshots |
| `qopt-migrate` | Migrate the schema, then exit | schema | - |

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
`qopt-service-commons` holds contracts and cross-cutting configuration only, no business logic (a shared domain
library would couple the services). Its one function, the statement fingerprint, is part of the data contract between
ingest and analysis (ADR 0029).

Packages are by feature, layered inside (example `qopt-api`):
```
io.github.akulebyakin.qopt.api
├─ project/        web/ (ProjectController, dto/, ProjectMapper) · service/ (ProjectService) · persistence/ (ProjectEntity, ProjectRepository)
├─ snapshot/  problem/  suggestion/  verification/  user/  session/  analysis/
├─ security/       SecurityConfig, PlatformOidcUserService, CurrentUser, Roles
├─ config/         JpaConfig (CurrentUserJpaTransactionManager), KafkaConfig, CacheConfig, OpenApiConfig
└─ error/          ApiExceptionHandler, ApiException, ErrorCode mapping
```
ArchUnit rules (fail the build):
- `web` → `service` and `dto` only; `service` may use `persistence`; `persistence` depends on nothing above it;
- no entity in controller signatures; no feature uses another feature's `persistence`;
- only `config` and `security` read `Environment`.

## 5. Persistence (ADR 0016)
- **Schema:** Flyway owns it; `ddl-auto=validate` stops `qopt-api` on any mapping difference. Chain of checks:
  `docs/database` ↔ database (`SchemaMatchesDocumentationIT`) ↔ entities.
- **Entities:** project, snapshot, user account (roles as element collection), problem, problem detection
  (`@EmbeddedId`), recommendation (`@Inheritance(JOINED)`, discriminator `kind`: index, ORM fix, rewrite), and
  immutable status history, verdict (`@MapsId`), role; read-only measurement and analysis run (B10), endpoint (B8),
  recommendation-problem link (ADR 0034). JSONB via `@JdbcTypeCode(SqlTypes.JSON)`.
- **Reference codes** are enums in `qopt-service-commons`; `ReferenceDataIT` compares them with their tables.
- **Lists** read the views `v_problem_list`, `v_recommendation_overview`, `v_verification_summary`,
  `v_user_account_masked` as immutable entities: one query per page, masking in the database.
- **Fetching:** all `@ManyToOne` lazy, no `@OneToMany` except role codes, `@EntityGraph`/`JOIN FETCH` for details,
  `open-in-view=false`, `default_batch_fetch_size=50`; statement-count tests (same count for 1 and 50 rows).
- **Audit:** `CurrentUserJpaTransactionManager` sets `qopt.current_user_id` per transaction for the audit triggers.
- **Concurrency:** decisions lock the recommendation (`PESSIMISTIC_WRITE`) and compare `expectedStatus`; the unique
  index `verification_run_one_active_uq` allows one active verification per suggestion (409 otherwise).
- **Migrations for this design:** service roles (V14), `SECURITY DEFINER` view refresh (V15), `idp_subject` and
  nullable `password_hash` (V16), `CANCELLED` status and verification index (V17).

## 6. API layer (ADR 0021)
- **Contract-first:** `docs/api/openapi.yaml` is the source; a test compares springdoc's `/v3/api-docs` with it
  (openapi-diff) and fails on any difference. The SPA checks the same file (`npm run api:check`, mock contract test).
- **Versioning:** base path `/api/v1`; breaking changes go to `/api/v2`.
- **REST URLs only:** cancel is `PATCH /verifications/{id}` (`{"status":"CANCELLED"}`), deactivate is
  `PATCH /users/{id}` (`{"active":false}`), `POST /suggestions/{id}/decision` creates a decision; experiments use
  `POST /projects/{id}/analyses` (202) and `GET /projects/{id}/analyses/latest`.
- **DTOs:** records in `web/dto`, hand-written unit-tested mappers; entities never leave the service layer.
- **Validation:** `@Valid` bodies and `@Validated` parameters; violations become `fieldErrors` with the contract
  codes (`REQUIRED`, `FORMAT`, `TOO_LONG`, `TOO_SHORT`, `OUT_OF_RANGE`).
- **Errors:** one `@RestControllerAdvice` returns `application/problem+json` (RFC 9457) with `code`, optional
  `fieldErrors` and `reference` (short trace ID); a 500 never shows a stack trace. Each `ErrorCode` knows its status:
  422 `VALIDATION_FAILED`, 400 `MALFORMED_REQUEST`, 401, 403, 404, 405/406/415, 409 conflicts, 500 `INTERNAL`.
- **Pagination** (problems, suggestions, verifications, users): `page` from 0, `size` default 50, max 200, ID as tie
  breaker; the envelope adds `page` (`number`, `size`, `totalElements`, `totalPages`).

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
- A lost Kafka message only delays the job: a worker sweep picks up old QUEUED jobs. A duplicate finds the job no
  longer QUEUED and does nothing.
- An `Error` in one job (e.g. `NoClassDefFoundError`, `StackOverflowError`) fails that job and keeps the listener;
  only `OutOfMemoryError` and other `VirtualMachineError`s are rethrown (ADR 0030).

## 8. Security (ADR 0019)
- **Keycloak realm `qopt`** (`deploy/keycloak/realm-qopt.json`, no secrets). Clients: `qopt-api` (authorization
  code with PKCE, BFF), `qopt-scripts` (client credentials, experiment scripts), `qopt-api-admin` (`manage-users`
  only), `grafana`. Password policy and Argon2 set in the realm; brute-force detection on (closes ADR 0009's "no lockout").
- **Authentication in Keycloak, authorization in the platform:** `PlatformOidcUserService` finds `user_account` by
  `idp_subject` (or links a verified e-mail once), rejects inactive or unknown accounts, loads roles, sets `last_login_at`.
- **Browser:** `oauth2Login`, session in Redis (`SESSION`: HttpOnly, Secure, SameSite=Lax), CSRF via `XSRF-TOKEN`
  cookie and header, `401 problem+json` instead of redirects on `/api/**`, OIDC RP-initiated logout. Tokens never
  reach JavaScript.
- **Scripts:** `Authorization: Bearer` JWTs (issuer `auth.domain/realms/qopt`); the service account maps to a
  platform user with its roles (ADR 0037).
- **Ingest:** project key (32 random bytes, SHA-256 digest stored, ADR 0007).
- **Roles:** `DEVELOPER`, `TECH_LEAD`, `DBA`, `ADMINISTRATOR`; `@PreAuthorize` per UX specification 3.3; a
  role-matrix test covers every operation.
- Actuator (`health`, `info`, `prometheus`) only on the management port, not routed by Traefik. Secrets only in
  environment variables from Coolify (gitleaks in CI).

## 9. Asynchronous messaging, caching, correlation (ADR 0018, 0022, 0023)
| Topic | Producer | Consumer | Key | Purpose |
|---|---|---|---|---|
| `qopt.ingest.batch-received` | ingest | worker; api (group `qopt-api-live`) | projectId | worker: trigger automatic analysis (at most once per `qopt.analysis.min-interval` per project); api: live ingest telemetry over Server-Sent Events (ADR 0047, `docs/realtime/README.md`) |
| `qopt.analysis.requested` | api | worker | projectId | analysis on demand (experiment scripts) |
| `qopt.analysis.completed` | worker | api | projectId | cache eviction |
| `qopt.verification.requested` | api | worker | projectId | run a queued verification |
| `qopt.verification.completed` | worker | api | projectId | cache eviction |
| `qopt.project.key-rotated` | api | ingest | projectId | evict the key cache at once |
| `*.DLT` | Spring Kafka | operators | - | messages that failed after retries, unreadable ones and those whose handling threw an `Error` (ADR 0030) |

- **Events:** records in `qopt-service-commons` (`eventId`, `schemaVersion`, `occurredAt`), published after commit;
  consumers are idempotent.
- **Redis:** sessions (api), key digest → project cache (ingest; evicted by `project.key-rotated`, TTL as fallback),
  `roles` reference cache; live telemetry (ADR 0047): sliding window per project (`qopt:api:live:window:<id>`, derived
  from `ingest_batch`) and publish/subscribe fan-out of snapshots to every `qopt-api` replica
  (`qopt:api:live:events:<id>`). Kafka stays the ingest broker; Redis is serving, not a second source of truth.
- **Correlation:** Micrometer Tracing (OpenTelemetry bridge) carries W3C `traceparent` over HTTP and Kafka and writes
  `traceId`/`spanId` to every log line; the API returns the trace ID in a header and as `reference` in errors.

## 10. Observability (ADR 0023)
- **Logs:** ECS JSON on the console; Alloy ships them to Loki (7 days, proposal); no personal data, keys or bind values
  (NFR4 scan on all services).
- **Metrics:** Actuator and Micrometer; custom `qopt_ingest_batches_total{result}`, `qopt_ingest_statements_total`,
  `qopt_analysis_duration_seconds`, `qopt_verification_duration_seconds`, `qopt_verification_total{status,verdict}`,
  `qopt_verification_queue_depth`, `qopt_events_publish_failures_total`; `postgres_exporter` for the database.
- **Grafana** (Keycloak sign-in, `deploy/grafana/`): service overview, JVM, pipeline, logs with trace-ID search.
- **Alerts** (`deploy/prometheus/alerts.yml`, `promtool test rules`): service down, 5xx rate, API p95, verification
  backlog, failed verifications, publish failures → Alertmanager → Telegram.

## 11. Testing and quality gates (ADR 0024)
- **Tests:** JUnit 5, Mockito, AssertJ, jqwik; web slices with security; Testcontainers (PostgreSQL with Flyway,
  Kafka, Redis, Keycloak); contract tests; ArchUnit; statement counts; system test of the Compose stack with
  Playwright; PIT on core logic.
- **Gates:** JaCoCo 80 % lines per module, Checkstyle, SpotBugs, SonarQube (custom gate on overall code),
  Dependency-Check, `npm audit`, Trivy, gitleaks. Which set runs on a pull request, on `main` and nightly, and which
  scans currently only report (`continue-on-error`): [`docs/testing/README.md`](../testing/README.md#continuous-integration).
- **Deploy** runs only after a successful CI run on `main`.

## 12. Deployment (ADR 0025)
- CI builds `ghcr.io/akulebyakin/qopt-{api,ingest,worker,migrate,web}` tagged with the commit SHA, sets the tag in
  Coolify and starts the deployment through the Coolify API. Coolify on the Hetzner VM (8 GB) runs
  `deploy/compose.prod.yml`; secrets live in Coolify. `qopt-migrate` runs first (`service_completed_successfully`).
- The SPA is built with `VITE_API_MOCK=false` and served on the API's origin; the mock build stays for the Cloudflare
  demo and tests.
- **Memory budget (estimate):** Coolify 0.5-1 GB, PostgreSQL 0.5, Keycloak 0.7, Kafka 0.8, services 1.5, Redis and
  observability 1, one replay container 1 GB. One verification at a time; replay limited to 1 GB (recorded with each
  result, ADR 0005).
- **Measured (B17, local stack, `docs/testing/load/README.md`, `deployment.md` section 10):** about 1.8 GB idle for
  PostgreSQL, Kafka, Redis, Keycloak and the three services; `qopt-api` needed more than 512 MB under load, so its
  limit is 768 MB, and Java heaps are 50 % of the container limit. Not yet measured on the VM.

## 13. Thesis features after the review
- Verification scenario documents (ADR 0026): versioned, validated description of what to replay; stored per run.
- AI assistant (ADR 0027): explains and proposes candidates, each through the same gate; rewrites must return the same rows.
- N+1 replay mapping (PLAN.md step 9) and re-analysis after a change is applied.

## 14. Criterion map
Where each requirement is implemented; "Plan" = step in [`implementation-plan.md`](implementation-plan.md). Current
state with evidence: [`criterion-status.md`](criterion-status.md).

### Minimum
| Criterion | Where | Plan |
|---|---|---|
| Modern framework, modular code | Spring Boot 4, Maven modules (section 4) | B2 |
| Database and ORM | PostgreSQL, Flyway, JPA in `qopt-api` (section 5) | B3, B6, B8-B10 |
| Layers, SOLID | feature packages, ArchUnit (section 4) | B6 |
| OpenAPI, error handling, JSON | contract, springdoc, Swagger UI, diff test, Problem Details (section 6) | B1, B6-B10 |
| Structured logging | ECS JSON in every service (section 10) | B6, B14 |
| Coverage ≥ 70 % by a tool | JaCoCo gate at 80 % | B15 |
| No paid libraries; dependency scan | licence check; Dependency-Check, `npm audit`, Trivy, Dependabot | B15 |
| No secrets in the repository | env variables, Coolify secrets, gitleaks | B16 |
| Public deployment from the latest commit | Hetzner + Coolify, HTTPS, deploy job on `main` (section 12) | B13, B16 |
| No hand-rolled crypto or JWT | Keycloak, Spring Security, `SecureRandom` + JDK SHA-256 | B7 |
| No stubs | every operation on the real database; system test | B8-B12 |

### Maximum
| Criterion | Where | Plan |
|---|---|---|
| CI/CD with registry and secrets | GHCR, Coolify API and secrets | B13, B16 |
| Microservices | `qopt-api`, `qopt-ingest`, `qopt-worker` + migration job | B4-B6 |
| Message queue, Redis cache | Kafka (section 9); sessions, key and reference caches | B4, B5, B7, B8, B10 |
| Prometheus, Grafana, Loki, alerting | section 10; Alertmanager → Telegram | B14 |
| Correlation-ID tracing | `traceparent` over HTTP and Kafka | B6, B10 |
| Quality gates, coverage ≥ 80 %, deploy only if green | section 11 | B15, B16 |

### Deductions to avoid
| Deduction | Countermeasure |
|---|---|
| Weak hashing, plain-text secrets | Argon2 in Keycloak (legacy bcrypt/Argon2 `CHECK` kept); env variables, gitleaks, no default passwords |
| Missing validation, unhandled exceptions, wrong status codes | Bean Validation, `BatchValidator`; global handler (500 with reference only); status per `ErrorCode`, role-matrix and contract tests |
| DB not matching docs, missing API docs | `ddl-auto=validate`, `SchemaMatchesDocumentationIT`; contract, Swagger UI, diff test |
| Unreadable or duplicated code, no layering | Javadoc, Checkstyle, SonarQube duplication condition, ArchUnit |
| Inefficient queries | lazy fetching, list views, indexes, statement-count tests |
| Hardcoded config, magic strings | validated `@ConfigurationProperties`; enums and constants for codes, roles, topics |
| Coverage < 70 %, non-REST URLs | JaCoCo at 80 %; action URLs removed (section 6) |
