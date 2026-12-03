# TC-AUTH: Sign-in, sessions and access control

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-AUTH-01 The first administrator signs in through Keycloak and replaces the temporary password

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | positive |
| Technique | use case |
| Requirements | US7.2, SC1 |
| Risks | R04 |
| Expected result from | ADR 0019; UX spec SCR-01 |
| Automated by | `qopt-web/e2e/system/system.spec.ts` (the first administrator signs in through Keycloak ...) |
| Cycle 0 | - |
| Last result | NOT EXECUTED |
| Evidence | the system test cannot run on this host (DEF-25); its result in cycle 2 is the CI job `system` of the pull request ([05](../05-execution-report.md) section 5) |

**Preconditions:** Compose stack started by `scripts/system/system-test.sh`; the first administrator was created by `qopt-api` at start-up with a temporary password.

**Steps:**
1. Open the platform address.
2. Choose sign-in; on the Keycloak page enter the administrator e-mail and the temporary password.
3. Set a new password when Keycloak asks for it.

**Expected result:** The browser returns to the platform signed in; `GET /api/v1/session` answers 200 with the role `ADMINISTRATOR`; the sidebar shows Projects and Administration.

## TC-AUTH-02 A wrong password shows ERR-01 and keeps the e-mail

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US7.2, SC1 |
| Risks | R04 |
| Expected result from | UX spec 5.11 ERR-01 |
| Automated by | `qopt-web/e2e/errors.spec.ts` (SC1-E1); `qopt-web/src/features/sign-in/ui/SignInForm.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Vitest, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Demo build (mock API); account `admin@example.org` exists.

**Steps:**
1. Open `/sign-in`.
2. Enter `admin@example.org` and a wrong password.
3. Press "Sign in".

**Expected result:** Alert: "The e-mail address or password is incorrect. Check them and try again." The e-mail field still holds `admin@example.org`; the password field is empty; the address stays `/sign-in`.

## TC-AUTH-03 A guest who opens a protected page signs in and returns to that page

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | state transition |
| Requirements | US7.2 |
| Risks | R04 |
| Expected result from | UX spec 3.4 (Guest state) |
| Automated by | `qopt-web/e2e/errors.spec.ts` (401: a guest is sent to sign in ...); `qopt-web/src/app/router/guards.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Vitest, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Not signed in.

**Steps:**
1. Open `/projects/1/problems` directly.
2. Sign in with a valid account.

**Expected result:** Step 1 shows SCR-01 instead of the page; after step 2 the browser is on `/projects/1/problems`.

## TC-AUTH-04 The API refuses a request without credentials with 401 UNAUTHENTICATED

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | negative |
| Technique | EP |
| Requirements | US7.2, NFR5 |
| Risks | R04 |
| Expected result from | OpenAPI `components.responses.Unauthorized` |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/problem/ProblemsApiIT.java` (guestsGetUnauthenticated); `docs/testing/api/qopt-api.postman_collection.json` (folder "Auth") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Platform API reachable.

**Steps:**
1. Send `GET /api/v1/projects` without a cookie and without `Authorization`.
2. Send it again with `Authorization: Bearer not-a-token`.

**Expected result:** Both answer 401 with `Content-Type: application/problem+json` and `code` = `UNAUTHENTICATED`; no project data in the body.

## TC-AUTH-05 Each role gets exactly the actions of UX spec 3.3 (decision table)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | decision table |
| Requirements | US7.2, NFR5 |
| Risks | R04 |
| Expected result from | UX spec 3.3; `Action.java`; OpenAPI `x-roles` |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/security/ActionTest.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/security/MethodSecurityIT.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/security/ProjectAndUserRoleMatrixIT.java` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** One account per role and one without roles; the script client `qopt-scripts`.

**Steps:**
1. For each of the 10 actions of `Action` and each of Developer, Tech lead, DBA, Administrator, no role, guest and script client, call the operation.

**Expected result:** Allowed combinations answer 2xx; every other combination answers 403 `FORBIDDEN` (signed in) or 401 `UNAUTHENTICATED` (guest). The full table is in [04-test-design.md](../04-test-design.md) section 3.

## TC-AUTH-06 A developer who opens Administration sees "Access denied" (ERR-17)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | decision table |
| Requirements | US7.2 |
| Risks | R04 |
| Expected result from | UX spec 5.11 ERR-17; 3.3 |
| Automated by | `qopt-web/e2e/errors.spec.ts` (403: a developer who opens Administration ...) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Signed in as a developer only.

**Steps:**
1. Open `/admin/users` by address.

**Expected result:** SCR-14 with "You do not have permission to open this page. Ask an administrator if you need access."; the sidebar has no Administration item.

## TC-AUTH-07 The script client cannot manage users

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | decision table |
| Requirements | US7.2, NFR5 |
| Risks | R04 |
| Expected result from | ADR 0037; OpenAPI `listUsers` (ADMINISTRATOR) |
| Automated by | `docs/testing/api/qopt-api.postman_collection.json` (request "Users: script client is forbidden"); `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/security/ActionTest.java` (onlyStartAnalysisAllowsTheScriptClientWithoutRole) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Bearer token of `qopt-scripts` (client credentials); its account has the roles DEVELOPER and DBA.

**Steps:**
1. Send `GET /api/v1/users` with the token.

**Expected result:** 403 with `code` = `FORBIDDEN`.
