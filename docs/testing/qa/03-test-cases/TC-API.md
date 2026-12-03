# TC-API: General API behaviour

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-API-01 Paging parameters at their boundaries

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | US5.1 |
| Risks | R11 |
| Expected result from | OpenAPI parameters `Page` (0..10737418) and `Size` (1..200, default 50) |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/problem/ProblemsApiIT.java` (wrongQueryParametersAreFieldErrors, pageSizeAtTheLimitsIsAccepted); `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/user/UsersApiIT.java`; `docs/testing/api/qopt-api.postman_collection.json` (folder "Paging") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with problems.

**Steps:**
1. List problems with `size` 0, 1, 200, 201 and `page` -1, 0.

**Expected result:** `size` 0, 201 and `page` -1: 422 `VALIDATION_FAILED` with the parameter in `fieldErrors[0].field`. `size` 1 and 200, `page` 0: 200 with at most `size` items and the `page` object.

## TC-API-02 Every error is Problem Details with a code; a server error carries a reference

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | error guessing |
| Requirements | NFR5 |
| Risks | R11 |
| Expected result from | ADR 0021; OpenAPI `Problem`; UX spec ERR-19 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/error/ApiExceptionHandlerTest.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/error/ProblemFactoryTest.java`; `docs/testing/api/qopt-api.postman_collection.json` (every negative request) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Platform API reachable.

**Steps:**
1. Provoke 400, 401, 403, 404, 405, 415 and 422.
2. Provoke a 500 (database down, unit test).

**Expected result:** Each answers `application/problem+json` with `status` and `code` (the required fields of `Problem`); no stack trace; the 500 has a `reference` of the form `XXXX-XXXX` that the log line carries too.

## TC-API-03 An unknown problem or project answers 404 NOT_FOUND

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US5.1 |
| Risks | R11 |
| Expected result from | OpenAPI `getProblem` 404 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/problem/ProblemsApiIT.java` (unknownProjectIsNotFound); `qopt-web/e2e/errors.spec.ts` (404); `docs/testing/api/qopt-api.postman_collection.json` (folder "Problems") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Playwright passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Signed in.

**Steps:**
1. `GET /api/v1/problems/999999999`.
2. Open `/projects/2/problems/999999` in the SPA.

**Expected result:** API: 404 `NOT_FOUND`. SPA: "Page not found" (SCR-14, ERR-18).

## TC-API-04 The implementation matches `docs/api/openapi.yaml`

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | positive |
| Technique | error guessing |
| Requirements | NFR5 |
| Risks | R01 |
| Expected result from | ADR 0021 (contract sync) |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/contract/OpenApiContractIT.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/contract/ApiExamplesIT.java`; `qopt-web/src/mocks/contract.test.ts` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Running `qopt-api` (Testcontainers) and the mock API.

**Steps:**
1. Generate the OpenAPI document of the service and compare it with the contract; check every example and the mock API responses against the schemas.

**Expected result:** Contract diff empty (`qopt-api/target/contract/openapi-diff.md`); every example validates; every mock response validates.
