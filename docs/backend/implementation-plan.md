# Back-end implementation plan

Ordered, pull-request-sized steps that implement [`architecture.md`](architecture.md) and ADR 0016-0025. Each step can
be done by a separate session without the design conversation. Steps T1-T4 (thesis features, ADR 0026, 0027) come
after the back-end review (2026-12-02 to 2026-12-10).

## Rules for every step
- Read `AGENTS.md`, `CONTEXT.md`, `docs/backend/architecture.md` and the ADRs named in the step first.
- One step = one branch (`feat/...`, `docs/...`) = one pull request to `main`. Do not start a step before the steps it
  depends on are merged (or branch from their branch and say so in the pull request).
- Database changes only through new Flyway migrations, with the AGENTS.md checklist (reference DDL in
  `docs/database/sql/`, data dictionary, `DatabasePrivilegesIT.DECISIONS`, `SchemaMatchesDocumentationIT`).
- Contract changes: `docs/api/openapi.yaml` first, then the MSW mock and generated types, then the server.
- Done means: `./mvnw verify` green (Testcontainers needs Docker; if Docker is missing in the environment, say so in the
  pull request and list which tests did not run), `npm run verify` green when `qopt-web` changed, coverage gate holds,
  no new Checkstyle or SpotBugs findings, `LOG.md` entry, `PLAN.md` checkbox.
- Plain imperative commit messages; no trailers; no names of tools or models anywhere in the repository.
- Numbers (latency, memory, coverage) are written only when measured, with command, commit and date.

## Dependency graph and waves
```mermaid
flowchart LR
    B1["B1 contract"]
    B2["B2 skeleton, Java 25"]
    B3["B3 migrations, roles"]
    B4["B4 qopt-ingest"]
    B5["B5 qopt-worker"]
    B6["B6 qopt-api foundation"]
    B7["B7 security, Keycloak"]
    B8["B8 projects, copies, users"]
    B9["B9 problems, suggestions"]
    B10["B10 verifications, analyses"]
    B11["B11 remove qopt-platform"]
    B12["B12 SPA on real API"]
    B13["B13 images, compose"]
    B14["B14 observability"]
    B15["B15 quality gates"]
    B16["B16 continuous deployment"]
    B17["B17 load and stress test"]
    B18["B18 final docs"]
    B2 --> B3 --> B4 & B5 & B6
    B6 --> B7 --> B8 & B9 & B10
    B5 --> B10
    B4 & B5 & B8 & B9 & B10 --> B11
    B1 --> B12
    B8 & B9 & B10 --> B12
    B4 & B5 & B6 --> B13 --> B14
    B11 --> B15
    B12 & B13 & B14 & B15 --> B16 --> B17 --> B18
```
| Wave | Steps (parallel within a wave) |
|---|---|
| 1 | B1, B2 |
| 2 | B3 |
| 3 | B4, B5, B6 |
| 4 | B7, B13 |
| 5 | B8, B9, B10, B14 |
| 6 | B11, B12 |
| 7 | B15 |
| 8 | B16, then B17, then B18 |

Cut order if time runs out before the review: Redis caches (keep the session store), Loki, alerting, then the service
split (B4/B5 stay inside one service). The minimum level (B1-B3, B6-B12, B13, B15, B16) and the verification gate are
never cut.

---

## B1. Contract update for the implemented API
ADR 0019, 0021. Wave 1. Depends on: nothing.

Files: `docs/api/openapi.yaml`; `qopt-web/src/mocks/{handlers.ts,db.ts,data.ts,contract.test.ts}`;
`qopt-web/src/shared/api/schema.gen.ts` (regenerated); SPA code that calls cancel, deactivate, sign-in and sign-out
(`qopt-web/src/features/**`, `qopt-web/src/pages/**`, `qopt-web/src/shared/api/interceptor.ts`); SPA tests;
`docs/frontend/README.md` if it lists the operations.

Changes:
1. `POST /verifications/{id}/cancel` → `PATCH /verifications/{id}` with body `{"status":"CANCELLED"}`; 409 with new
   code `VERIFICATION_NOT_CANCELLABLE` when the job is not QUEUED; 403 when the role rule of UX spec 3.3 forbids it.
2. `POST /users/{id}/deactivate` → `PATCH /users/{id}` with body `{"active": false}` (409 `OWN_ACCOUNT` kept).
3. Remove `POST /session` and `DELETE /session`; keep `GET /session`; document sign-in as navigation to
   `/oauth2/authorization/keycloak` and sign-out as `POST /logout` (form, CSRF) outside `/api/v1` in the description;
   401 responses carry `code: UNAUTHENTICATED`. The SPA interceptor navigates to sign-in on 401.
4. Add `POST /projects/{projectId}/analyses` (202, roles ADMINISTRATOR or the script client) and
   `GET /projects/{projectId}/analyses/latest` (200 summary, 404 `NOT_FOUND` when none).
5. Pagination: optional `page` (minimum 0) and `size` (1-200, default 50) on `listProblems`, `listSuggestions`,
   `listVerifications`, `listUsers`; optional `page` object (`number`, `size`, `totalElements`, `totalPages`) in their
   envelopes (change `listVerifications` and `listUsers` to envelopes if they return bare arrays; adjust the SPA).
6. Add a `bearer` security scheme (JWT from Keycloak, for scripts) next to `session`.
7. List the 404 responses the LOG noted as missing (`decide`, `startVerification`, cancel, deactivate).
8. Add the error codes to the `Problem.code` enum; `info.version` 0.2.0; remove the "DRAFT, not implemented" wording
   only in B18.

Acceptance: `npm run api:check`, `npm run verify` and the mock contract test pass; the SPA still works on the mock
(cancel, deactivate, sign-out flows covered by component or e2e tests); no other contract change.

## B2. Module skeleton, Java 25 for services, shared commons
ADR 0017, 0020. Wave 1. Depends on: nothing.

Files: root `pom.xml`; new `qopt-service-commons/` and `qopt-migrate/` modules; `qopt-platform/pom.xml`;
`.github/workflows/ci.yml` (JDK 25, plus a JDK 17 job that builds and tests the libraries); `README.md`;
`qopt-coverage/pom.xml`.

Changes:
1. Parent POM: `maven.compiler.release` per module (17 for `qopt-protocol`, `qopt-collector-core`, both starters,
   `qopt-verdict`, `qopt-replay`; 25 for service-side modules); enforcer `enforceBytecodeVersion` (or equivalent
   free rule) for the Java 17 modules; enforcer JDK requirement `[25,)` for the build.
2. `qopt-service-commons` (Java 25, no Spring Boot application): packages `reference` (enums `Role`, `ProblemType`,
   `ProblemStatus`, `RecommendationKind`, `RecommendationStatus`, `VerificationStatus`, `Verdict`, moved from
   `qopt-platform/.../reference`), `events` (records `IngestBatchReceived`, `AnalysisRequested`, `AnalysisCompleted`,
   `VerificationRequested`, `VerificationCompleted`, `ProjectKeyRotated`, each with `eventId`, `schemaVersion`,
   `occurredAt`; class `Topics` with topic name constants), `error` (enum `ErrorCode` with HTTP status per value,
   matching the contract's `Problem.code`). Unit tests for the records' validation and `ErrorCode` statuses.
3. `qopt-migrate`: `git mv` of `qopt-platform/src/main/resources/db/{migration,testdata}` and
   `db/migration/V7_1__normalize_workload_data.java`; a tiny Spring Boot application that runs Flyway and exits
   (`spring.main.web-application-type=none`); `git mv` of the database ITs (`database/*IT`, `reference/*`,
   `AnalysisMigrationIT`, `WorkloadMigrationIT` if they test migrations only). `qopt-platform` depends on
   `qopt-migrate` for its migrations until B11.
4. `qopt-platform` on Java 25; still builds and passes all tests.

Acceptance: `./mvnw verify` green on JDK 25; libraries compile and their tests pass on JDK 17 (CI job and a local
command in the README); `javap -v` of a library class shows major version 61; coverage gate holds in every module.

## B3. Service roles, grants and new migrations
ADR 0016, 0017, 0019. Wave 2. Depends on: B2.

Files: `docs/database/sql/01_roles.sql`, `docker/db-init/01_roles.sh`, `.env.example`, `docker-compose.yml`
(passwords), new `qopt-migrate/src/main/resources/db/migration/V14__service_grants.sql`,
`V15__refresh_function.sql`, `V16__identity_provider_subject.sql`, `V17__verification_cancel.sql`,
`R__reference_data.sql` (status `CANCELLED`); `docs/database/sql/{02_schema,03_functions_triggers,05_grants,10_reference_data}.sql`;
`docs/database/{data-dictionary.md,security.md,design.md}`; `DatabasePrivilegesIT`, `ReferenceDataIT`,
`SchemaMatchesDocumentationIT` inputs; `docs/database/run_all.sh` checks.

Changes:
1. Group roles `svc_api`, `svc_ingest`, `svc_worker` (NOLOGIN) and login roles `qopt_api`, `qopt_ingest`,
   `qopt_worker` (passwords `QOPT_DB_API_PASSWORD`, `QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`) in the
   bootstrap script. Keep `qopt_app` until B11.
2. V14: grants per group role (ingest: insert/select on workload tables, select on `project`; worker: select on
   workload, write on analysis, problem, recommendation creation, verification status, measurements, verdicts;
   api: select on all application tables and views, write on `project`, `database_snapshot`, `user_account`,
   `user_role`, `recommendation` status, `verification_run` insert and status). Sequences and default privileges
   accordingly; personal columns as in `security.md`.
3. V15: `refresh_endpoint_daily_stats()` `SECURITY DEFINER`, owner `app_admin`, fixed `search_path`, `EXECUTE` to
   `svc_worker` only.
4. V16: `user_account.idp_subject uuid UNIQUE`; `password_hash` nullable (format `CHECK` kept for non-null values).
5. V17: index `verification_run (project_id, requested_at DESC)`; `CANCELLED` in `verification_status`
   (`is_active = false`) through `R__reference_data.sql`; check constraint update if `CANCELLED` needs `finished_at`.
6. Separate database and role for Keycloak (`keycloak`, owner `keycloak` login role, password
   `QOPT_DB_KEYCLOAK_PASSWORD`) in the bootstrap script.

Acceptance: database ITs green; `DatabasePrivilegesIT` asserts, per role, allowed and denied operations (e.g.
`qopt_ingest` cannot read `user_account`, `qopt_worker` cannot update `user_role`); `docs/database/run_all.sh` passes;
reference DDL and data dictionary match.

## B4. `qopt-ingest` service
ADR 0017, 0018, 0020, 0022. Wave 3. Depends on: B3.

Files: new module `qopt-ingest/` (`git mv` from `qopt-platform/.../ingest/*`, `ProjectTokenAuthenticationFilter`,
`ProjectPrincipal`, `ProjectTokens` lookup part); its tests (`IngestControllerTest`, `IngestIT`, `BatchValidatorTest`,
NFR4 scan); `application.yml`; root `pom.xml`.

Changes:
1. Spring Boot app with `spring-boot-starter-webmvc`, `-jdbc`, `-security`, `-data-redis`, `-cache`, `-actuator`,
   Spring Kafka, Micrometer tracing (via commons configuration).
2. Endpoint `POST /api/v1/ingest` unchanged (protocol in `qopt-protocol`); key filter; JDBC batch insert unchanged;
   connects as `qopt_ingest`; virtual threads on.
3. After commit, publish `IngestBatchReceived`; on publish failure increment `qopt_events_publish_failures_total`
   and log (no retry loop in the request).
4. Cache `projectByKeyDigest` in Redis; listener on `qopt.project.key-rotated` evicts the entry.
5. `@ConfigurationProperties` with validation for limits; no hardcoded values.

Acceptance: `IngestIT` (Testcontainers PostgreSQL, Kafka, Redis): valid batch stored and one event published;
invalid key → 401, nothing stored, no event; oversized → 400; rotated key → 401 immediately after the event; NFR4 scan
on logs and tables; coverage ≥ 80%.

## B5. `qopt-worker` service
ADR 0005, 0012, 0017, 0018, 0020. Wave 3. Depends on: B3.

Files: new module `qopt-worker/` (`git mv` of `qopt-platform/.../analysis/*`, `verification/*`, `maintenance/*`);
their tests (unit, jqwik, PIT configuration, `PetClinicAnalysisIT`, `VerificationWorkflowIT`); `application.yml`.

Changes:
1. Spring Boot app without a public web endpoint (management port only), connects as `qopt_worker`.
2. Kafka listeners: `verification.requested` (claim with `SKIP LOCKED`, run, publish `VerificationCompleted`),
   `analysis.requested`, `ingest.batch-received` (automatic analysis with the `min-interval` rule of ADR 0018). Error
   handler with bounded retries and `.DLT`. `max.poll.records=1`, poll interval longer than the maximum replay time.
3. Fallback sweep (the existing `VerificationWorker` poller, interval proposal 60 s) for QUEUED jobs older than the
   interval.
4. Analysis copy: restore the project's latest snapshot with `qopt-replay`'s snapshot support instead of
   `qopt.analysis.jdbc-url` (ADR 0005 amendment "wave 3"); keep the configured URL as an override for tests.
5. `EndpointStatsRefresher` calls `SELECT refresh_endpoint_daily_stats()` as `qopt_worker`; the `app_admin`
   connection is removed.
6. Replay measurement on a dedicated platform thread (ADR 0020); replay container memory from configuration
   (production 1 GB, recorded with the result).
7. Metrics: `qopt_analysis_duration_seconds`, `qopt_verification_duration_seconds`,
   `qopt_verification_total{status,verdict}`, `qopt_verification_queue_depth`.

Acceptance: existing analysis and verification tests pass in the new module; new IT: an event triggers a verification
that ends DONE with a verdict and publishes the completion event; a duplicate event does nothing; with Kafka stopped the
sweep still runs the job; automatic analysis runs at most once per interval; coverage ≥ 80%; PIT scores not lower than
before (`docs/testing/strategy.md`).

## B6. `qopt-api` foundation
ADR 0016, 0021, 0023. Wave 3. Depends on: B3.

Files: new module `qopt-api/`: `config/{JpaConfig,OpenApiConfig,JacksonConfig}`, `error/{ApiExceptionHandler,ApiException}`,
`role/` (first feature: `GET /roles` end to end as the template for all others), ArchUnit test, statement-count test
support, `application.yml`; `qopt-service-commons` logging and tracing auto-configuration
(`logging.structured.format.console=ecs`, Micrometer tracing bridge, trace ID response header filter).

Changes:
1. JPA with `ddl-auto=validate`, `open-in-view=false`, `default_batch_fetch_size=50`; connects as `qopt_api`;
   `CurrentUserJpaTransactionManager` sets `qopt.current_user_id`.
2. All entities of architecture section 5 mapped (even if their endpoints come later), so validation covers the whole
   mapped schema; a test boots the context against migrated PostgreSQL.
3. `ApiExceptionHandler`: domain `ApiException(ErrorCode, detail, extra properties)`, validation →
   `VALIDATION_FAILED` with `fieldErrors` (mapping `NotNull/NotBlank → REQUIRED`, `Size max → TOO_LONG`,
   `Size min → TOO_SHORT`, `Pattern/Email → FORMAT`, `Min/Max/Range → OUT_OF_RANGE`), Spring MVC errors, data
   integrity violations translated in services (never leaked), fallback 500 `INTERNAL` with `reference`.
4. springdoc (version compatible with Spring Boot 4, checked when added) at `/v3/api-docs` and `/swagger-ui.html`;
   `OpenApiContractIT` compares it with `docs/api/openapi.yaml` (openapi-diff); until all operations exist the test
   checks only implemented paths and lists the missing ones, and B11 switches it to "no difference at all".
5. ArchUnit rules of architecture section 4.
6. Statement-count helper: datasource-proxy (or the project's starter) in test scope, assertion
   `assertStatementCount(request, max)`.

Acceptance: `GET /api/v1/roles` returns the four roles from the database; unit tests of the handler (every error code
→ status and body), ArchUnit green, context boots with `validate`, logs are JSON with `traceId`; coverage ≥ 80%.

## B7. Security with Keycloak (backend for frontend)
ADR 0019, 0022. Wave 4. Depends on: B6.

Files: `deploy/keycloak/realm-qopt.json` (+ theme folder optional), `docker-compose.yml` (Keycloak, Redis),
`qopt-api/.../security/{SecurityConfig,PlatformOidcUserService,CurrentUser,Roles,AdminBootstrap,KeycloakAdminClient}`,
`qopt-api/.../session/` (`GET /session`), `application.yml`, `.env.example`; tests.

Changes:
1. Realm: clients `qopt-api`, `qopt-scripts`, `qopt-api-admin`, `grafana`; password policy and `hashAlgorithm(argon2)`;
   brute-force detection; no users and no secrets in the export (secrets via environment at start, checked against
   the Keycloak import documentation).
2. Browser chain: `oauth2Login`, Spring Session Redis, cookie settings, SPA CSRF (cookie `XSRF-TOKEN`, header
   `X-XSRF-TOKEN`), `401 problem+json` entry point for `/api/**`, `403 problem+json` access-denied handler, OIDC logout.
3. Bearer chain for `Authorization: Bearer` (resource server, issuer from configuration).
4. `PlatformOidcUserService` and the Bearer converter: map subject → `user_account` (link by verified e-mail once),
   refuse inactive and unknown accounts, authorities from `user_role`, update `last_login_at`.
5. Method security with `Roles` constants; role rules of UX spec 3.3 written once as a matrix used by tests.
6. `AdminBootstrap` (first administrator in Keycloak and the platform from `QOPT_ADMIN_USER` / `QOPT_ADMIN_PASSWORD`).
7. Actuator on a separate management port; only `health`, `info`, `prometheus` exposed.

Acceptance: ITs with a Keycloak Testcontainer and the realm export: sign-in round trip gives a session; `GET /session`
returns user, masked name and roles; unknown and deactivated accounts are refused; a Bearer token of `qopt-scripts`
works on an allowed endpoint and gets 403 on a forbidden one; requests without a session get 401 problem+json; a POST
without CSRF gets 403; logout invalidates the Redis session.

## B8. Projects, connection, keys, database copies, users, roles
ADR 0016, 0021, 0022. Wave 5. Depends on: B7.

Operations: `listProjects`, `registerProject`, `getProject`, `getConnection`, `createAccessKey`, `listEndpoints`,
`listSnapshots`, `addSnapshot`, `listUsers`, `addUser`, `PATCH /users/{id}`, `listRoles`.

Files: `qopt-api/.../{project,snapshot,user}/{web,service,persistence}`; tests.

Notes: key creation as in `ProjectTokens` (random 32 bytes, SHA-256 digest, hint) and `ProjectKeyRotated` published
after commit; snapshot registration ports `SnapshotService` (ADR 0010: plain file name, custom-format header, version
check, SHA-256) with the folder mounted read-only; `addUser` calls the Keycloak Admin API and inserts the platform row
in one service method (compensate by deleting the Keycloak user if the database insert fails); users listed through
`v_user_account_masked`; `OWN_ACCOUNT` rule.

Acceptance: per operation: happy path, validation errors, role matrix (allowed and forbidden roles), 404, the
contract's 409 codes (`PROJECT_NAME_TAKEN`, `SNAPSHOT_EXISTS`, `SNAPSHOT_NOT_IN_FOLDER`, `SNAPSHOT_FORMAT`,
`SNAPSHOT_VERSION`, `EMAIL_TAKEN`, `OWN_ACCOUNT`); statement-count tests for the lists; audit rows carry the acting
user; contract diff clean for these paths.

## B9. Problems and suggestions
ADR 0016, 0021. Wave 5. Depends on: B7.

Operations: `listProblems`, `getProblem`, `listSuggestions`, `getSuggestion`, `decide`.

Files: `qopt-api/.../{problem,suggestion}/{web,service,persistence}`; tests.

Notes: lists from `v_problem_list` and `v_recommendation_overview` with filters, search, sort and pagination;
details with one fetch plan each (problem with endpoint, location, fingerprint, latest detection, evidence; suggestion
with kind-specific fields through JOINED inheritance and status history); `decide` locks the recommendation
(`PESSIMISTIC_WRITE`), compares `expectedStatus`, sets `qopt.status_reason`, updates the status (trigger writes the
history); 409 `DECISION_CONFLICT` with `decidedBy` and `decidedAt`; illegal transitions (trigger) → 409, never 500.

Acceptance: as B8 plus a concurrency test (two decisions at once → one 200, one 409) and statement-count tests for
the lists and the detail pages (constant for 1 and 50 rows).

## B10. Verifications and analyses
ADR 0018, 0021. Wave 5. Depends on: B7 and B5 (event contract).

Operations: `getVerificationOptions`, `startVerification`, `listVerifications`, `getVerification`,
`PATCH /verifications/{id}`, `getVerificationResult`, `POST /projects/{id}/analyses`, `GET /projects/{id}/analyses/latest`.

Files: `qopt-api/.../{verification,analysis}/{web,service,persistence}`, Kafka producer and consumer configuration;
tests.

Notes: start inserts QUEUED (unique index → 409 `VERIFICATION_RUNNING` with `runningVerificationId`; missing copy or
workload → `NO_SNAPSHOT`, `NO_WORKLOAD`) and publishes `VerificationRequested` after commit; cancel only QUEUED;
result reads `v_verification_summary`, verdict and measurements (two queries, no N+1); consumers of
`AnalysisCompleted` and `VerificationCompleted` evict caches; trace context in Kafka headers.

Acceptance: role matrix incl. "cancel own vs any" (UX spec 3.3); an IT with Testcontainers Kafka shows
start → event with the same trace ID as the HTTP request; a worker IT (from B5) completes the job and the API shows
the verdict; statement-count tests.

## B11. Remove `qopt-platform`
ADR 0011, 0017. Wave 6. Depends on: B4, B5, B8, B9, B10.

Files: delete `qopt-platform/` (Thymeleaf templates, static assets, `web/*`, form-login classes, `AdminBootstrap`,
`HomeController`); move any remaining tests (end-to-end analysis → verification) to a cross-service IT in
`qopt-worker` or a new test module; root `pom.xml`, `qopt-coverage/pom.xml`, CI artifact paths, README, `.env.example`
(remove `qopt_app` variables and the role in a migration plus bootstrap script); `OpenApiContractIT` switched to "no
difference at all"; JaCoCo gate raised to 80% in the parent POM.

Acceptance: `./mvnw verify` green; no reference to Thymeleaf or htmx left (grep); contract diff empty; coverage ≥ 80%
per module.

## B12. SPA on the real API and a system test
ADR 0011, 0019, 0025. Wave 6. Depends on: B1, B8, B9, B10.

Files: `qopt-web/.env.production`, `qopt-web/src/shared/config/env.ts` (if needed), sign-in redirect handling,
`qopt-web/vite.config.ts` dev proxy to the local stack; new `system-test/` (or `qopt-web/e2e/system/`) Playwright tests
against the Docker Compose stack; CI job `system` (compose up, seed via the PetClinic bench or the demo data profile in
a throwaway database, Playwright SC1 and SC2 against the real API).

Acceptance: production build has no MSW; locally `docker compose up` + `npm run dev` work against the real API; system
test signs in through Keycloak, opens problems, starts a verification and sees it reach a final status; the Cloudflare
mock demo still builds.

## B13. Docker images and the compose stack
ADR 0025. Wave 4. Depends on: B4, B5, B6.

Files: `qopt-api/Dockerfile`, `qopt-ingest/Dockerfile`, `qopt-worker/Dockerfile`, `qopt-migrate/Dockerfile`,
`qopt-web/Dockerfile` + `qopt-web/nginx.conf`, `.dockerignore`, `docker-compose.yml` (full local stack: PostgreSQL,
Kafka KRaft, Redis, Keycloak, services, web), `deploy/compose.prod.yml` (required variables, memory limits, volumes,
labels for Traefik), `.env.example`.

Acceptance: `docker compose up` starts the whole stack locally; `qopt-migrate` runs first and exits 0; each service
health check turns healthy; images run as non-root; `trivy image` shows no HIGH or CRITICAL with a fix available;
measured idle memory per container recorded in `docs/backend/deployment.md` (new) with date and commit.

## B14. Observability stack
ADR 0023. Wave 5. Depends on: B13.

Files: `deploy/prometheus/{prometheus.yml,alerts.yml,alerts.test.yml}`, `deploy/alertmanager/alertmanager.yml`
(Telegram receiver, secrets from files or env), `deploy/grafana/provisioning/{datasources,dashboards}/*`,
`deploy/grafana/dashboards/*.json`, `deploy/loki/config.yml`, `deploy/alloy/config.alloy`, compose files; custom meters
in services (if not added in B4/B5); CI step `promtool test rules` and `amtool check-config`.

Acceptance: locally, Grafana shows the four dashboards with data after a k6 run; a log line found in Loki by trace ID
shows the same request in api and worker; stopping a service fires "service down" to a test Telegram chat (screenshot
in `docs/backend/deployment.md`); rule tests pass.

## B15. Quality gates
ADR 0024. Wave 7. Depends on: B11.

Files: `.github/workflows/ci.yml` (jobs `sonar`, `dependency-scan`, `image-scan`, `system`), `.github/dependabot.yml`,
root `pom.xml` (Dependency-Check, Sonar plugin, licence report), `scripts/ci/sonar-gate.sh` (start server, create token
and custom gate on overall code, analyse, read the gate status), `docs/testing/strategy.md`, `docs/testing/README.md`.

Acceptance: each gate fails on a deliberately broken branch (record the run links or local output in the pull request:
coverage below 80%, a known vulnerable dependency, a Checkstyle violation, a failing test) and passes on the clean
branch; licence report lists no paid or proprietary dependency.

## B16. Continuous deployment to Coolify
ADR 0025. Wave 8. Depends on: B12, B13, B14, B15.

Owner tasks before this step: Coolify project and resource for `deploy/compose.prod.yml`; domain or `sslip.io` name;
GHCR read token in Coolify; all secrets in Coolify; Coolify API token and resource ID as GitHub secrets; Telegram bot
and chat ID; NVD API key; GitHub Actions billing fixed.

Files: `.github/workflows/deploy.yml` (or a `deploy` job in `ci.yml` with `needs` on every gate; build and push images
with the SHA tag; set the tag and trigger deployment through the Coolify API; public smoke check), `rollback`
workflow (`workflow_dispatch` with a SHA input), `docs/backend/deployment.md` (runbook: secrets list without values,
first start, Keycloak first administrator, copying a snapshot, backup with `pg_dump`, rollback).

Acceptance: a commit on `main` reaches production without manual steps; the public URL serves the SPA; sign-in works;
ingest from the PetClinic bench works over the internet; a failing gate prevents deployment (shown once).

## B17. Load and stress test of the deployed stack
ADR 0020, 0023. Wave 8. Depends on: B16.

Files: `scripts/testing/load/` (k6 scripts for ingest and the API, a stress profile that ramps until errors appear),
`docs/testing/load/README.md` (setup, results, Grafana screenshots), comparison virtual threads off and on.

Acceptance: results with command, commit, date and machine; failure point of the stress profile described; no claims
beyond the measurements.

## B18. Final documentation
Wave 8. Depends on: B17.

Files: `docs/backend/architecture.md` (criterion map with links to code, tests and CI runs), `README.md`,
`docs/api/openapi.yaml` (remove "draft"), `CONTEXT.md`, `PLAN.md`, `LOG.md`, `docs/testing/strategy.md`.

Acceptance: every row of the criterion map points to a file, a test or a CI run.

---

## After the review (thesis features)
| Step | What | ADR |
|---|---|---|
| T1 | Replay specs for N+1 suggestions (`NPlusOneChange` mapping: parent statement, key column, batch form), PLAN.md step 9 | 0005, 0012 |
| T2 | Verification scenario documents: JSON Schema, table and migration, API, SPA form, headless runner | 0026 |
| T3 | AI assistant: Spring AI provider configuration, prompt and output schema, SQL parser check, result checksum in `qopt-replay`, storage of model metadata | 0027 |
| T4 | Loop-closing evidence: after a user applies a verified change, re-analysis marks the problem `NOT_DETECTED`; report before/after from production capture | 0005 |
