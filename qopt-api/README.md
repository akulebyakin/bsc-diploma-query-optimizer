# qopt-api

JSON API of the single page application and of the experiment scripts (ADR 0017): Spring Boot 4 on Java 25 (ADR
0020), JPA on the platform database (ADR 0016), Problem Details and a contract test against
`docs/api/openapi.yaml` (ADR 0021), ECS JSON logs with trace IDs and Prometheus metrics (ADR 0023). Step B6 of
`docs/backend/implementation-plan.md` built the foundation and the first operation, `GET /api/v1/roles`; the other
operations follow in B8-B10, sign-in with Keycloak in B7.

## Packages
By feature, layered inside (architecture.md section 4; `ArchitectureTest` enforces the rules):

| Package | Content |
|---|---|
| `role/` | `GET /roles` end to end, the template of every feature: `web/` (`RoleController`, `dto/RoleInfo`, `RoleMapper`), `service/` (`RoleService`, `RoleDescription`), `persistence/` (`RoleEntity`, `RoleRepository`) |
| `project/`, `snapshot/`, `user/`, `problem/`, `suggestion/`, `verification/` | `persistence/` only for now: the entities of architecture section 5, so that `ddl-auto=validate` checks the whole mapped schema at start-up; their operations come in B8-B10 |
| `config/` | `JpaConfig` with `CurrentUserJpaTransactionManager` (`set_config('qopt.current_user_id', ..., true)` in every transaction with a known user), `OpenApiConfig`, `DatabaseCredentialsCheck` |
| `error/` | `ApiExceptionHandler`, `ApiException`, `ProblemFactory`, `FieldErrorCode` |
| `security/` | interim `SecurityConfig` (see below) and the Problem Details entry point |

Rules of the template: DTOs are records in `web/dto`, mapped by hand-written mappers; entities never leave the
service layer; every to-one association is `LAZY`, no collections except the role codes of a user; lists read the
database views (`v_problem_list`, `v_recommendation_overview`, `v_verification_summary`, `v_user_account_masked`) as
immutable entities; every endpoint gets a statement-count test (`StatementCounts.assertStatementCount`, datasource-proxy
in test scope).

## Errors
Every error is `application/problem+json` with `status`, `title`, `code` (`ErrorCode` of `qopt-service-commons`) and
`reference`, the first eight digits of the trace ID (`7F3A-21C9`; lower case without the dash it is a prefix of the
`traceId` in the logs). `ApiException(code, detail, properties)` carries the contract's extra members. Bean Validation
errors, missing or malformed parameters and unreadable bodies give 422 `VALIDATION_FAILED` with `fieldErrors`
(`NotNull/NotBlank/NotEmpty -> REQUIRED`, `Size/Length -> TOO_LONG` or `TOO_SHORT`, `Pattern/Email -> FORMAT`,
`Min/Max/Range` and the other bounds `-> OUT_OF_RANGE`). Other Spring MVC errors keep their status (404 `NOT_FOUND`;
405, 406, 415 with `VALIDATION_FAILED`, see open question in `LOG.md`); anything unexpected is 500 `INTERNAL` without
exception text, logged with the stack trace.

## Security until B7
Open: `GET /api/v1/roles` and, on the management port only, `health`, `info`, `prometheus`. Every other request,
`/v3/api-docs` and Swagger UI included, gets 401 `UNAUTHENTICATED` (403 `FORBIDDEN` for a state-changing request
without a CSRF token). No session, no form or basic sign-in.

## Configuration
| Variable | Default | Meaning |
|---|---|---|
| `QOPT_DB_URL` | `jdbc:postgresql://localhost:55433/qopt` | platform database |
| `QOPT_DB_API_USER` | `qopt_app` | database role. **Interim value `qopt_app`** until step B3 adds the role `qopt_api`; the coordinating session switches the default after B3 is merged |
| `QOPT_DB_API_PASSWORD` | none | password of that role; the service refuses to start without it. Until B3, the value of `QOPT_DB_APP_PASSWORD` |
| `QOPT_API_PORT` | `8080` | API port |
| `QOPT_API_MANAGEMENT_PORT` | `8081` | Actuator (`health`, `info`, `prometheus`); not routed by the reverse proxy |

Logging and tracing come from `qopt-service-commons` (ECS JSON on the console, Micrometer Tracing with the
OpenTelemetry bridge, 100% sampling, `X-Trace-Id` response header). Migrations are never run by this service
(`spring.flyway.enabled=false`); the `qopt-migrate` job applies them.

## Run and test
```bash
docker compose up -d                                # metadata PostgreSQL on 127.0.0.1:55433
set -a; . ./.env; set +a; export QOPT_DB_API_PASSWORD="$QOPT_DB_APP_PASSWORD"
./mvnw -B -ntp -DskipTests -pl qopt-migrate,qopt-api -am install
java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar   # migrations as app_admin, then exits
java -jar qopt-api/target/qopt-api-0.1.0-SNAPSHOT.jar
curl -i http://localhost:8080/api/v1/roles
curl http://localhost:8081/actuator/health
./mvnw -pl qopt-api -am verify                      # unit tests, integration tests (Docker), coverage gate 80%
```
The integration tests start PostgreSQL 18.0 with Testcontainers, run `docs/database/sql/01_roles.sql`, migrate with
the `qopt-migrate` job (test data included) and connect as `qopt_app`. `OpenApiContractIT` writes
`target/contract/openapi-diff.md`, `generated-openapi.json` and `missing-operations.txt` (operations of the contract
not implemented yet).
