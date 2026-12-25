# TC-PRJ: Projects and access keys

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-PRJ-01 Registering a project returns the access key once and stores only its digest

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | positive |
| Technique | use case |
| Requirements | US7.1, SC1 |
| Risks | R04 |
| Expected result from | OpenAPI `registerProject` 201; UX spec SCR-03 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/project/ProjectsApiIT.java` (registerReturnsTheKeyOnceAndStoresOnlyItsDigest); `qopt-web/e2e/sc1-connect-application.spec.ts` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Signed in as administrator.

**Steps:**
1. Projects > "Register project".
2. Enter a new name, press "Register".
3. Press "Copy".

**Expected result:** 201 with `Location: /api/v1/projects/{id}`, `Cache-Control: no-store`, `accessKey` of 43 characters `[A-Za-z0-9_-]`; the dialog shows "Copy the access key now. It is shown only once and cannot be recovered."; S-01 "Access key copied."; the table `project` holds the SHA-256 of the key and its last 4 characters, never the key.

## TC-PRJ-02 A blank project name is refused (V-04)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US7.1 |
| Risks | R04 |
| Expected result from | OpenAPI `RegisterProjectRequest.name` minLength 1, stripped; UX spec V-04 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/project/ProjectsApiIT.java` (aBlankNameIsRequired); `qopt-web/src/features/register-project/ui/RegisterProjectDialog.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Signed in as administrator.

**Steps:**
1. Register a project with the name `"   "`.

**Expected result:** API: 422 `VALIDATION_FAILED`, `fieldErrors[0]` = {`field`: `name`, `code`: `REQUIRED`}. Dialog: "Enter a project name." under the field; nothing is created.

## TC-PRJ-03 Project name length at the boundary 100/101

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | US7.1 |
| Risks | R04 |
| Expected result from | OpenAPI `RegisterProjectRequest.name` maxLength 100; UX spec V-05 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/project/ProjectsApiIT.java` (aNameOver100CharactersIsTooLong, aNameOfExactly100CharactersIsAccepted) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Signed in as administrator.

**Steps:**
1. Register a project whose name has exactly 100 characters.
2. Register one with 101 characters.

**Expected result:** Step 1: 201. Step 2: 422 `VALIDATION_FAILED` with `fieldErrors[0].code` = `TOO_LONG`; no project is created.

## TC-PRJ-04 A name that differs only in letter case is taken (ERR-03)

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US7.1 |
| Risks | R04 |
| Expected result from | OpenAPI `registerProject` 409 `PROJECT_NAME_TAKEN`; UX spec ERR-03 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/project/ProjectsApiIT.java` (theNameIsStrippedBeforeTheCheck) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Project `petclinic-demo` exists.

**Steps:**
1. Register `PETCLINIC-Demo`.
2. Register `  petclinic-demo  `.

**Expected result:** Both answer 409 `PROJECT_NAME_TAKEN` with `projectName`; the dialog shows ERR-03 under the field.

## TC-PRJ-05 A project is open to its members only

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | decision table |
| Requirements | US7.1, NFR5 |
| Risks | R04 |
| Expected result from | ADR 0073; UX spec 3.3 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/project/ProjectAccessIT.java` |
| Cycle 0 | - |
| Last result | not run in a cycle since the change |
| Evidence | - |

**Preconditions:** A project with an owner and a member; a third account without administrator role.

**Steps:**
1. As the third account, list the projects and call every operation on the project and its problems, suggestions and
   verifications.
2. As the owner, add the third account by e-mail; repeat a read; remove it; repeat the read.
3. As the member, try to add a member and to create a new key.

**Expected result:** Step 1: the project is not listed, every call answers 404 `NOT_FOUND`. Step 2: 200 after adding, 404
after removing. Step 3: 403 `FORBIDDEN`.

## TC-PRJ-06 A rotated access key is refused at once (C-02)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | boundary |
| Technique | state transition |
| Requirements | US7.1, NFR5 |
| Risks | R04 |
| Expected result from | UX spec C-02; ADR 0017 |
| Automated by | `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/IngestIT.java` (rotatedKeyIsRefusedRightAfterTheEvent); `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/key/KeyRotationListenerTest.java` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with key K1.

**Steps:**
1. Create a new key K2 (`POST /projects/{id}/access-key`).
2. Send a batch with K1.
3. Send a batch with K2.

**Expected result:** Step 2: 401, nothing stored. Step 3: 202, stored.
