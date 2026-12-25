# qopt-api

JSON API of the SPA and the experiment scripts (ADR 0017): Spring Boot 4, Java 25 (ADR 0020), JPA (ADR 0016),
Problem Details and a contract test against `docs/api/openapi.yaml` (ADR 0021), ECS logs, trace IDs, Prometheus
(ADR 0023). Built in steps B6-B10 of `docs/backend/implementation-plan.md`.

## Packages
By feature, layered inside (architecture.md section 4; `ArchitectureTest` enforces the rules):

| Package | Content |
|---|---|
| `role/` | `GET /roles` end to end, the template of every feature: `web/` (`RoleController`, `dto/RoleInfo`, `RoleMapper`), `service/` (`RoleService`, `RoleDescription`), `persistence/` (`RoleEntity`, `RoleRepository`) |
| `project/` | `listProjects`, `registerProject`, `getProject`, `getConnection`, `createAccessKey` (SCR-02 to SCR-04): `ProjectService`, `ProjectKeys` (32 random bytes, base64url, SHA-256 digest and 4-character hint stored, key shown once), `ProjectKeyRotated` after commit through `EventPublisher`; list figures and connection status in one native statement each (`ProjectReads`) |
| `endpoint/` | `listEndpoints`: names from table `endpoint` (written by `qopt-ingest`) |
| `snapshot/` | `listSnapshots`, `addSnapshot`, `deleteSnapshot` and the upload in parts (SCR-12, ADR 0010, 0078): `UploadStore` (parts, free space, hourly clean-up), `DumpFile` (plain name in the folder, custom-format header, versions 9.2 to 18, SHA-256 and size, read outside the transaction), `SnapshotService` |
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
| `assistant/` | AI assistant (ADR 0027, 0046, 0054): conversations, tools, guard, model settings; see [`docs/ai-assistant/`](../docs/ai-assistant/README.md) |
| `live/` | live ingest telemetry over Server-Sent Events (ADR 0047); see [`docs/realtime/`](../docs/realtime/README.md) |
| `user/service/` | `AccountSignIn` (subject → `user_account.idp_subject`, link by verified e-mail once, refusals, `last_login_at`), `AdministratorAccounts`, `UserDirectory` |

Template rules: DTO records + hand-written mappers; entities stay in the service layer; to-one `LAZY`, no collections
except a user's role codes; lists read the views as immutable entities; every endpoint has a statement-count test
(`StatementCounts.assertStatementCount`).

## Verifications and analyses (B10, ADR 0018, 0021, 0022)
| Topic | Behaviour |
|---|---|
| Start | insert QUEUED in one transaction with the checks (404, `NO_SNAPSHOT`, `NO_WORKLOAD`); `VerificationRequested` after commit, keyed by project, with `traceparent`. Concurrent start: unique index → 409 `VERIFICATION_RUNNING` + `runningVerificationId` |
| Workload IDs | `<endpoint>\|24h`, `\|7d`, `\|30d`: recorded requests of the endpoint that ran the statement; not stored (the worker replays the statement's shapes) |
| Cancel | DEVELOPER, TECH_LEAD, DBA; own job, or any job for TECH_LEAD (`CANCEL_ANY_VERIFICATION`), else 403. `UPDATE ... SET status = 'CANCELLED' WHERE id = ? AND status = 'QUEUED'`; 0 rows → 409 `VERIFICATION_NOT_CANCELLABLE` |
| Progress | `step` 4 for DONE, else null; `run`, `secondsLeft` null; `queuePosition` = earlier QUEUED jobs + 1 |
| Titles | "Full table scan in GET /owners"; `changesData` unless the statement starts with SELECT or WITH |
| Redis caches (`qopt:api:`) | `recordedRequests` per suggestion (cleared by `VerificationCompleted`), `latestAnalysis` per project (by `AnalysisCompleted`); Redis error → database. Unreadable events → `<topic>.DLT` |

## Problems and suggestions (B9)
| Topic | Behaviour |
|---|---|
| Lists | views + latest detection evidence; only set filters become predicates; sort keys from enums; search escaped. Statements (same for 1 and 50 rows): problem list 4, detail 7, suggestion list 4, detail 5 |
| Suggestion fields | `verdict`, `speedup`, `lastTestedAt` from the latest finished verification; `lastVerificationId`, `runningVerificationId` from the latest in any status |
| `decide` | `PESSIMISTIC_WRITE` on the root row via `RecommendationStatusEntity` (locking the JOINED entity would need an `UPDATE` grant on the kind table); compare `expectedStatus`, set `qopt.status_reason`, change, flush; trigger checks and writes history. Stale, no-op or refused (23514) → 409 `DECISION_CONFLICT` with `currentStatus`, `decidedBy`, `decidedAt`. REJECT without a 10-character reason, ACCEPT without IMPROVES → 422 |
| Problem title | from evidence ("Same query repeated: visits"); search covers query text, endpoint, place in code; `callPath` has one frame (the collector records one) |

## Errors
| Case | Answer |
|---|---|
| Every error | `application/problem+json`: `status`, `title`, `code` (`ErrorCode`), `reference` = first 8 digits of the trace ID (`7F3A-21C9`) |
| Bean Validation, bad parameters, unreadable body | 422 `VALIDATION_FAILED` + `fieldErrors`: NotNull/NotBlank/NotEmpty → `REQUIRED`, Size/Length → `TOO_LONG`/`TOO_SHORT`, Pattern/Email → `FORMAT`, bounds → `OUT_OF_RANGE` |
| Other Spring MVC errors | keep their status (404 `NOT_FOUND`; 405, 406, 415 `VALIDATION_FAILED`) |
| Unexpected | 500 `INTERNAL`, no exception text; stack trace in the log |

## Security (ADR 0019, 0022)
```mermaid
flowchart LR
    B[Browser] -->|/oauth2/authorization/keycloak| K[Keycloak<br/>code + PKCE S256]
    K -->|code| A[qopt-api oauth2Login]
    A -->|PlatformOidcUserService| U[(user_account)]
    A -->|SESSION cookie, Redis 30 min| B
    S[Script] -->|Bearer JWT, azp = qopt-scripts| A
```

| Chain | How |
|---|---|
| Browser (BFF) | `oauth2Login`, client `qopt-api`, PKCE added explicitly (Spring adds it only for public clients); tokens stay on the server. Success → `/`; refusal → `/sign-in?error=ACCOUNT_DEACTIVATED` or `UNAUTHENTICATED`. Session in Redis (`qopt:api:session`, indexed by account, 30 min); cookie `SESSION` HttpOnly, Secure, SameSite=Lax. CSRF: cookie `XSRF-TOKEN` → header `X-XSRF-TOKEN` (or field `_csrf` on sign-out). `POST /logout` → Keycloak end-session → `{baseUrl}/` |
| Bearer | JWT resource server, realm issuer; only `azp = qopt-scripts`; acts as `QOPT_SCRIPTS_ACCOUNT_EMAIL` with its roles + `CLIENT_SCRIPTS`; stateless, no CSRF |

| Topic | Rule |
|---|---|
| Identity → account (`AccountSignIn`) | by `idp_subject` = `sub`; else once by verified e-mail of an unlinked account; unknown → `UNAUTHENTICATED`; deactivated → `ACCOUNT_DEACTIVATED`. Authorities from `user_role` at sign-in; `last_login_at` per browser sign-in and once per Bearer token. `GET /session`: masked name and current roles (204 for a guest) |
| Authorization | `/api/**` needs a user; `@Allowed(Action.X)` against the matrix `Action` (UX spec 3.3; `ActionTest` compares with the spec, `MethodSecurityIT` checks every action and role). `ArchitectureTest`: every handler has `@Allowed` or `@OpenToGuests` (only `GET /session`, `GET /roles`) |
| Refusals | 401 `UNAUTHENTICATED`; 403 `FORBIDDEN` (also bad CSRF); 403 `ACCOUNT_DEACTIVATED`. Swagger UI and `/v3/api-docs` need a user; Actuator only on the management port |
| First administrator (`AdminBootstrap`) | no active ADMINISTRATOR + `QOPT_ADMIN_USER`/`PASSWORD` set → Keycloak user (verified, temporary password) + platform account; Keycloak user deleted if the insert fails, start-up stops |
| Known limits | authorities fixed at sign-in; deactivation ends sessions (`PlatformSessions.endAll`); after a refusal the Keycloak session stays until sign-out or expiry; no back-channel logout |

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
| `QOPT_SNAPSHOT_DIR` | none | folder with `pg_dump -Fc` files, mounted read-only; empty = no server folder |
| `QOPT_SNAPSHOT_HOST_DIR` | the value above | the same folder on the host, shown on SCR-12 |
| `QOPT_SNAPSHOT_UPLOAD_DIR` | none | writable folder for uploaded copies (ADR 0078); empty = no uploads; both empty = I-10 |
| `QOPT_SNAPSHOT_MAX_UPLOAD_SIZE`, `QOPT_SNAPSHOT_MIN_FREE_SPACE` | `2GB`, `5GB` | largest upload; disk space that must stay free |

Logging and tracing: `qopt-service-commons` (ECS JSON, Micrometer Tracing, 100 % sampling, `X-Trace-Id`). Migrations:
`qopt-migrate` job only (`spring.flyway.enabled=false`). Assistant variables: [`docs/ai-assistant/deployment.md`](../docs/ai-assistant/deployment.md).

## Run and test
```bash
docker compose up -d                                # metadata PostgreSQL on 127.0.0.1:55433
set -a; . ./.env; set +a
# plus Keycloak (deploy/keycloak, KC_HTTP_PORT=8180) and Redis; full stack: docs/run-locally.md
./mvnw -B -ntp -DskipTests -pl qopt-migrate,qopt-api -am install
java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar   # migrations as app_admin, then exits
java -jar qopt-api/target/qopt-api-0.1.0-SNAPSHOT.jar
curl -i http://localhost:8080/api/v1/roles
curl -i http://localhost:8080/api/v1/session                # 204 for a guest
curl http://localhost:8081/actuator/health
./mvnw -pl qopt-api -am verify                      # unit tests, integration tests (Docker), coverage gate 80%
```

| Integration tests | Containers and checks |
|---|---|
| Setup | PostgreSQL 18.0 (`01_roles.sql`, `qopt-migrate` with test data, connect as `qopt_api`); Keycloak 26.8.2 with the realm and theme; Redis 8.2.2; Kafka 4.1.1 KRaft (`EventBroker`); service on a fixed free port (realm redirect URIs) |
| Sign-in | `BrowserSignInIT` (real login page: PKCE, code exchange, Redis session, cookies, logout), `SignInRefusalIT`, `BearerTokenIT`, `MethodSecurityIT`, `SessionApiIT`, `AdminBootstrapIT`, `KeycloakAdminClientIT`, `PlatformSessionsIT` |
| B8 | `ProjectsApiIT`, `EndpointsApiIT`, `SnapshotsApiIT`, `UsersApiIT`, `ProjectAndUserRoleMatrixIT`; audit actors via `TestAccounts.auditActors`, key rotation via `EventProbe` |
| B10 | `VerificationApiIT`, `AnalysisApiIT` (rows via `PlatformFixtures`, records via `KafkaRecords`, trace ID in `traceparent`) |
| Contract | `OpenApiContractIT`: served document = contract, no difference allowed; writes `target/contract/openapi-diff.md` and `generated-openapi.json` |

Use `SignedIn.csrfToken()`, not Spring Security's `csrf()` post-processor (it replaces the shared filter chain's token
repository).
