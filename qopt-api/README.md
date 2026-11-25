# qopt-api

JSON API of the single page application and of the experiment scripts (ADR 0017): Spring Boot 4 on Java 25 (ADR
0020), JPA on the platform database (ADR 0016), Problem Details and a contract test against
`docs/api/openapi.yaml` (ADR 0021), ECS JSON logs with trace IDs and Prometheus metrics (ADR 0023). Step B6 of
`docs/backend/implementation-plan.md` built the foundation and the first operation, `GET /api/v1/roles`; B7 added
sign-in through Keycloak as a backend for frontend (ADR 0019), sessions in Redis (ADR 0022), the role matrix and
`GET /api/v1/session`; B10 added verifications and analyses on demand with Kafka events and Redis caches; B9 problems
and suggestions; B8 projects and their keys, endpoints, database copies, user administration and the Redis cache of
the roles.

## Packages
By feature, layered inside (architecture.md section 4; `ArchitectureTest` enforces the rules):

| Package | Content |
|---|---|
| `role/` | `GET /roles` end to end, the template of every feature: `web/` (`RoleController`, `dto/RoleInfo`, `RoleMapper`), `service/` (`RoleService`, `RoleDescription`), `persistence/` (`RoleEntity`, `RoleRepository`) |
| `project/` | `listProjects`, `registerProject`, `getProject`, `getConnection`, `createAccessKey` (SCR-02 to SCR-04): `ProjectService`, `ProjectKeys` (32 random bytes, base64url, SHA-256 digest and 4-character hint stored, key shown once), `ProjectKeyRotated` after commit through `EventPublisher`; list figures and connection status in one native statement each (`ProjectReads`) |
| `endpoint/` | `listEndpoints`: names from table `endpoint` (written by `qopt-ingest`) |
| `snapshot/` | `listSnapshots`, `addSnapshot` (SCR-12, ADR 0010): `DumpFile` (plain name in the folder, custom-format header, versions 9.2 to 18, SHA-256 and size, read outside the transaction), `SnapshotService` |
| `user/` | `listUsers`, `addUser`, `PATCH /users/{id}` (SCR-13): `UserAdministration` (list from `v_user_account_masked`, own row in clear; Keycloak user then platform account, Keycloak user deleted again if the insert fails; deactivation disables account and Keycloak user and ends the sessions), and the sign-in services of B7 |
| `problem/` | `listProblems`, `getProblem` (B9): `web/` (`ProblemController`, `dto/`, `ProblemMapper`), `service/` (`ProblemService`, `ProblemTexts` for title, summary and place in code), `persistence/` (`ProblemRepository` with the JPQL fragment `ProblemSearch`, evidence entities) |
| `suggestion/` | `listSuggestions`, `getSuggestion`, `decide` (B9): `web/` (`SuggestionController`, `dto/`, `SuggestionMapper`), `service/` (`SuggestionService`, `DecisionService`, `SuggestionChanges`), `persistence/` (`SuggestionRepository` with the fragments `SuggestionSearch` and `StatusWriter`, `RecommendationStatusEntity`) |
| `verification/` | B10: `getVerificationOptions`, `startVerification`, `listVerifications`, `getVerification`, `cancelVerification` (`PATCH /verifications/{id}`), `getVerificationResult`. `web/` (`VerificationController`, `dto/`, `VerificationMapper`), `service/` (`VerificationService`, `RecordedRequestsCounter` with the cache `recordedRequests`, `VerificationEventsListener` for `VerificationCompleted`, `VerificationRules`, `Workloads`), `persistence/` (`VerificationRunEntity`, `VerificationVerdictEntity`, `VerificationSummaryView`, `VerificationMeasurementEntity`, `VerificationRunRepository` with JPQL row queries and the fragment `VerificationQueries`) |
| `analysis/` | B10: `startAnalysis` (202, publishes `AnalysisRequested`) and `getLatestAnalysis` (cache `latestAnalysis`, evicted by `AnalysisCompleted`); `AnalysisRunEntity` (read-only) and `AnalysisRunRepository` |
| `messaging/` | `EventPublisher` (Kafka events after commit, `qopt_events_publish_failures_total`), `EventCodec` (reads an event of a named type) |
| `config/` | `JpaConfig` with `CurrentUserJpaTransactionManager` (`set_config('qopt.current_user_id', ..., true)` in every transaction with a known user), `OpenApiConfig`, `DatabaseCredentialsCheck`, `KafkaConfig` (B10; B8 added the topic `qopt.project.key-rotated`), `CacheConfig` (B10; B8 added the cache `roles`), `ContractSchemas` (shared component schemas: reference enums under their contract names, `Problem`), `ContractShape` (notation of the contract: path parameters on the path item, `Nullable<Name>` references as `oneOf` with null, no `int32`/`double`/`minLength: 0`/`maxLength: 2147483647`, `allOf` for `ProblemDetail` and `Suggestion`, the result's suggestion as `Suggestion`), `ContractExamples` (examples per operation and the shared error responses, recognised by their `ApiResponseTexts` description) |
| `error/` | `ApiExceptionHandler`, `ApiException`, `ProblemFactory`, `FieldErrorCode` |
| `security/` | `SecurityConfig` (two filter chains, see below), `PlatformOidcUserService` and `PlatformJwtConverter` (identity → platform account), `Roles` (authority names), `Action` (the role matrix of UX spec 3.3) with `@Allowed` and `AccessRules`, `@OpenToGuests`, `CurrentUser`, `PlatformSessions` (end an account's sessions), `KeycloakAdminClient`, `AdminBootstrap`, `ProblemSecurityHandlers` |
| `session/` | `GET /session`: `web/` (`SessionController`, `dto/CurrentUserInfo`), `service/SessionService` |
| `user/service/` | `AccountSignIn` (subject → `user_account.idp_subject`, link by verified e-mail once, refusals, `last_login_at`), `AdministratorAccounts`, `UserDirectory` |

Rules of the template: DTOs are records in `web/dto`, mapped by hand-written mappers; entities never leave the
service layer; every to-one association is `LAZY`, no collections except the role codes of a user; lists read the
database views (`v_problem_list`, `v_recommendation_overview`, `v_verification_summary`, `v_user_account_masked`) as
immutable entities; every endpoint gets a statement-count test (`StatementCounts.assertStatementCount`, datasource-proxy
in test scope).

## Verifications and analyses (step B10, ADR 0018, 0021, 0022)
- Start: the job is inserted as QUEUED in one transaction with the checks (404 suggestion, `NO_SNAPSHOT`, a copy and
  a workload of the suggestion, `NO_WORKLOAD` counted afresh); `VerificationRequested` is published after the commit,
  keyed by the project, with the `traceparent` of the request. The partial unique index
  `verification_run_one_active_uq` decides a concurrent start: 409 `VERIFICATION_RUNNING` with
  `runningVerificationId`, read in a second transaction after the rollback.
- Workload IDs are `<endpoint>|24h`, `|7d` or `|30d`: recorded requests of the suggestion's endpoint that ran its
  statement in that period. The worker replays the statement with its recorded parameter shapes, so the period is
  not stored with the job; `VerificationResult.workload` stays empty.
- Cancel: the role matrix lets DEVELOPER, TECH_LEAD and DBA call it; the service allows the requesting user, or any
  job for TECH_LEAD (`CANCEL_ANY_VERIFICATION`), else 403. The status changes with one compare-and-set statement
  `UPDATE ... SET status = 'CANCELLED' WHERE id = ? AND status = 'QUEUED'` (the role has `UPDATE (status)` only);
  0 rows gives 409 `VERIFICATION_NOT_CANCELLABLE`.
- Progress: the worker records no progress inside a replay, so `step` is 4 for DONE and null otherwise, `run` and
  `secondsLeft` are null; `queuePosition` counts QUEUED jobs of all projects requested earlier, plus one.
- Problem title (also in the result's suggestion): type and endpoint, e.g. "Full table scan in GET /owners";
  `changesData` is true unless the statement starts with SELECT or WITH.
- Caches in Redis (prefix `qopt:api:`): `recordedRequests` per suggestion (the Verify form; cleared by
  `VerificationCompleted`) and `latestAnalysis` per project (evicted by `AnalysisCompleted`). A Redis error falls back
  to the database. Unreadable events go to `<topic>.DLT` without retry.

## Problems and suggestions (B9)
- Lists read `v_problem_list` and `v_recommendation_overview` with the evidence of the latest detection joined by key;
  only the filters that are set become predicates, sort keys come from enums, search text is a parameter with LIKE
  wildcards escaped. A page is one query plus the count; the suggestion page adds one query for the latest finished
  verdicts and the problem detail one for the histories of all its suggestions. Statement counts, checked for 1 and 50
  rows: problem list 4, problem detail 7 (two read transactions), suggestion list 4, suggestion detail 5, each
  including the `set_config` of the current user.
- `verdict`, `speedup` and `lastTestedAt` of a suggestion come from its latest finished verification;
  `lastVerificationId` and `runningVerificationId` from its latest verification in any status.
- `decide` locks the row of `recommendation` with `PESSIMISTIC_WRITE` through `RecommendationStatusEntity`, which
  maps only the root table: a lock through the JOINED entity would also lock the kind table (Hibernate's follow-on
  locking), which needs an `UPDATE` grant that `svc_api` does not have and should not get. Then it compares
  `expectedStatus`, sets `qopt.status_reason`, changes the status and flushes; the trigger checks the transition and
  writes the history with user and reason. A stale `expectedStatus`, a decision that would not change the status and a
  transition the trigger refuses (SQLSTATE 23514) answer 409 `DECISION_CONFLICT` with `currentStatus`, `decidedBy`
  and `decidedAt` of the last history row. REJECT without a reason of 10 characters and ACCEPT without the verdict
  IMPROVES of the latest finished verification answer 422.
- The title of a problem is built from its evidence ("Repeated queries on visits", "Full scan of owners"); the search
  covers query text, endpoint and place in code, so the table name of the title is found through the query text.
  `callPath` has one entry, because the collector records one application frame per statement. `noSuggestionReason`
  is always null and `FullScanEvidence.plan` is left out: neither is stored by the worker yet.

## Errors
Every error is `application/problem+json` with `status`, `title`, `code` (`ErrorCode` of `qopt-service-commons`) and
`reference`, the first eight digits of the trace ID (`7F3A-21C9`; lower case without the dash it is a prefix of the
`traceId` in the logs). `ApiException(code, detail, properties)` carries the contract's extra members. Bean Validation
errors, missing or malformed parameters and unreadable bodies give 422 `VALIDATION_FAILED` with `fieldErrors`
(`NotNull/NotBlank/NotEmpty -> REQUIRED`, `Size/Length -> TOO_LONG` or `TOO_SHORT`, `Pattern/Email -> FORMAT`,
`Min/Max/Range` and the other bounds `-> OUT_OF_RANGE`). Other Spring MVC errors keep their status (404 `NOT_FOUND`;
405, 406, 415 with `VALIDATION_FAILED`, see open question in `LOG.md`); anything unexpected is 500 `INTERNAL` without
exception text, logged with the stack trace.

## Security (ADR 0019, 0022)
Two filter chains in `SecurityConfig`:

- **Browser** (backend for frontend). Sign-in: the browser opens `/oauth2/authorization/keycloak`; Spring Security's
  `oauth2Login` sends it to Keycloak (client `qopt-api`, authorization code with PKCE `S256`, added explicitly because
  Spring Security 7.1 adds PKCE by default only for public clients) and exchanges the code; tokens stay on the
  server. `PlatformOidcUserService` maps the identity to its platform account (below); the browser returns to `/`
  (the SPA restores the page it saved), a refusal to `/sign-in?error=ACCOUNT_DEACTIVATED` or
  `/sign-in?error=UNAUTHENTICATED`. Session in Redis (Spring Session, namespace `qopt:api:session`, indexed by the
  account id, 30 minutes), cookie `SESSION` HttpOnly, Secure, SameSite=Lax. CSRF: cookie `XSRF-TOKEN` (readable by
  the SPA, Secure, SameSite=Lax), sent back in the header `X-XSRF-TOKEN` or, for the sign-out form, in the field
  `_csrf` (raw value). Sign-out: `POST /logout` ends the session and redirects to Keycloak's end-session endpoint
  (OIDC RP-initiated logout), which returns the browser to `{baseUrl}/`.
- **Bearer** (requests with `Authorization: Bearer`): JWT resource server with the realm issuer. Only tokens issued
  to `qopt-scripts` (`azp`) are accepted; they act as the platform account `QOPT_SCRIPTS_ACCOUNT_EMAIL` (linked to the
  service account's subject on first use) with its roles plus the authority `CLIENT_SCRIPTS`. Stateless, no CSRF.

Identity → account (`AccountSignIn`): by `user_account.idp_subject` = `sub`; otherwise, once, the account with the
same e-mail when Keycloak marks it verified and the account is not linked to another subject; unknown identities are
refused (`UNAUTHENTICATED`), deactivated accounts too (`ACCOUNT_DEACTIVATED`, not linked, not marked signed in).
Authorities come from `user_role` at sign-in (`ROLE_<code>`, constants in `Roles`); `last_login_at` is updated at each
browser sign-in and once per Bearer token. `GET /api/v1/session` reads masked name and current roles from the database
on each call (204 for a guest).

Authorization: `/api/**` needs a signed-in user; roles are checked by method security, `@Allowed(Action.X)` on the
handler, evaluated against the matrix `Action` (UX spec 3.3, written once; `ActionTest` compares it with the
specification's table, `MethodSecurityIT` checks every action and role). `ArchitectureTest` requires every handler to
carry `@Allowed` or `@OpenToGuests` (only `GET /session` and `GET /roles`). Refusals under `/api/**` are Problem
Details: 401 `UNAUTHENTICATED`, 403 `FORBIDDEN` (also for a missing or wrong CSRF token), 403 `ACCOUNT_DEACTIVATED`
for a token of a deactivated account. `/v3/api-docs` and Swagger UI need a signed-in user (a guest is sent to the
sign-in). Actuator `health`, `info`, `prometheus` only on the management port.

First administrator (`AdminBootstrap`): at start-up, when no active account has `ADMINISTRATOR` and
`QOPT_ADMIN_USER` / `QOPT_ADMIN_PASSWORD` are set, the Keycloak user is created through the client `qopt-api-admin`
(e-mail verified, the password temporary) and the platform account with `ADMINISTRATOR`; if the database insert fails,
the new Keycloak user is deleted again and the start-up stops.

Known limits: authorities are fixed at sign-in; a deactivation ends the account's sessions
(`PlatformSessions.endAll`), and the contract has no operation that changes roles. After a refusal the Keycloak session stays, so "Continue to sign in" signs the same
Keycloak user in again until it signs out at Keycloak or the session expires. Back-channel logout is not enabled.

## Configuration
| Variable | Default | Meaning |
|---|---|---|
| `QOPT_DB_URL` | `jdbc:postgresql://localhost:55433/qopt` | platform database |
| `QOPT_DB_API_USER` | `qopt_api` | database role, member of `svc_api` (migration V14) |
| `QOPT_DB_API_PASSWORD` | none | password of that role; the service refuses to start without it |
| `QOPT_OIDC_ISSUER_URI` | `http://localhost:8180/realms/qopt` | realm address in the browser: authorization and end-session endpoints, and the `iss` every ID and access token must carry; never called by the service |
| `QOPT_KEYCLOAK_URL` | none | Keycloak base address as the service sees it (`http://keycloak:8080` in Docker Compose): token, key set, user-info (issuer path appended) and Admin API calls; empty = the issuer's address |
| `QOPT_API_CLIENT_SECRET` | none | secret of the Keycloak client `qopt-api` |
| `QOPT_API_ADMIN_CLIENT_SECRET` | none | Keycloak Admin API through the client `qopt-api-admin` (needs `QOPT_KEYCLOAK_URL`) |
| `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD` | none | first administrator (e-mail, temporary password) |
| `QOPT_SCRIPTS_ACCOUNT_EMAIL` | none | platform account of the `qopt-scripts` tokens |
| `QOPT_REDIS_HOST`, `QOPT_REDIS_PORT`, `QOPT_REDIS_PASSWORD` | `localhost`, `6379`, none | session store |
| `QOPT_VIRTUAL_THREADS` | `true` | request handling on virtual threads (ADR 0020); `false` only for the comparison in `docs/testing/load/README.md` |
| `QOPT_SESSION_TIMEOUT` | `30m` | session timeout (ADR 0022 proposal) |
| `QOPT_COOKIE_SECURE` | `true` | `Secure` flag of `SESSION` and `XSRF-TOKEN` |
| `QOPT_API_PORT` | `8080` | API port |
| `QOPT_API_MANAGEMENT_PORT` | `8081` | Actuator (`health`, `info`, `prometheus`); not routed by the reverse proxy |
| `QOPT_KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka broker (ADR 0018) |
| `QOPT_KAFKA_MAX_BLOCK_MS` | `5000` | longest wait of a request for broker metadata; the row is committed anyway |
| `QOPT_KAFKA_PARTITIONS`, `QOPT_KAFKA_REPLICAS` | `1`, `1` | topics created at start-up if missing |
| `QOPT_CACHE_VERIFICATION_OPTIONS_TTL`, `QOPT_CACHE_LATEST_ANALYSIS_TTL` | `5m`, `5m` | fallback lifetimes of the Redis caches; the completion events evict earlier (proposal) |
| `QOPT_CACHE_ROLES_TTL` | `1h` | lifetime of the cached roles (only a migration changes them) |
| `QOPT_COLLECTOR_URL` | none | public base URL shown as `qopt.collector-url` with a new key (a placeholder when empty) |
| `QOPT_SNAPSHOT_DIR` | none | folder with `pg_dump -Fc` files, mounted read-only; empty = no database copies can be added (I-10) |

Logging and tracing come from `qopt-service-commons` (ECS JSON on the console, Micrometer Tracing with the
OpenTelemetry bridge, 100% sampling, `X-Trace-Id` response header). Migrations are never run by this service
(`spring.flyway.enabled=false`); the `qopt-migrate` job applies them.

## Run and test
```bash
docker compose up -d                                # metadata PostgreSQL on 127.0.0.1:55433
set -a; . ./.env; set +a
# plus Keycloak with the realm (deploy/keycloak, KC_HTTP_PORT=8180) and Redis with QOPT_REDIS_PASSWORD; the full
# stack comes with B13
./mvnw -B -ntp -DskipTests -pl qopt-migrate,qopt-api -am install
java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar   # migrations as app_admin, then exits
java -jar qopt-api/target/qopt-api-0.1.0-SNAPSHOT.jar
curl -i http://localhost:8080/api/v1/roles
curl -i http://localhost:8080/api/v1/session                # 204 for a guest
curl http://localhost:8081/actuator/health
./mvnw -pl qopt-api -am verify                      # unit tests, integration tests (Docker), coverage gate 80%
```
The integration tests start PostgreSQL 18.0 with Testcontainers, run `docs/database/sql/01_roles.sql`, migrate with
the `qopt-migrate` job (test data included) and connect as `qopt_api`. They also start Keycloak 26.8.2 with
`deploy/keycloak/realm-qopt.json` and the login theme (testcontainers-keycloak; client secrets and redirect URIs from
the environment, as in production) and Redis 8.2.2 with a password; the service runs on a fixed free port because the
realm's redirect URIs name it. `BrowserSignInIT` signs in through Keycloak's login page over real HTTP (PKCE, code
exchange, Redis session, cookies, logout); `SignInRefusalIT`, `BearerTokenIT`, `MethodSecurityIT`, `SessionApiIT`,
`AdminBootstrapIT`, `KeycloakAdminClientIT` and `PlatformSessionsIT` cover the rest. Kafka 4.1.1 (KRaft) runs as a
fourth container (`EventBroker`); `VerificationApiIT` and `AnalysisApiIT` build their rows with `PlatformFixtures` as
`app_admin`, read the published records with `KafkaRecords` and check the trace ID of the HTTP request in the
`traceparent` header. B8: `ProjectsApiIT`, `EndpointsApiIT`,
`SnapshotsApiIT` (dump headers written by `SnapshotFolder`), `UsersApiIT` (users created and disabled in the Keycloak
container) and `ProjectAndUserRoleMatrixIT` (every B8 operation with every role and as guest); audit rows are checked
for the acting user with `TestAccounts.auditActors`, the key-rotation event with `EventProbe`. Do not use Spring
Security's
`csrf()` request post-processor in these tests: it replaces the shared filter chain's token repository with a
session-based one; use `SignedIn.csrfToken()`. `OpenApiContractIT` compares the
served document with the whole contract and allows no difference (step B11); it writes
`target/contract/openapi-diff.md` (empty when they agree) and `generated-openapi.json`.
