# TC-ING: Collector and ingest

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-ING-01 A valid batch with the project key is accepted and stored

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | positive |
| Technique | EP |
| Requirements | US1.1, US7.1 |
| Risks | R01 |
| Expected result from | ingest contract (`qopt-protocol`); ADR 0017 |
| Automated by | `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/IngestIT.java` (validBatchIsStoredAndExactlyOneEventIsPublished); `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/batch/IngestControllerTest.java`; `docs/testing/api/qopt-api.postman_collection.json` (folder "Ingest") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with a valid key.

**Steps:**
1. `POST /api/v1/ingest/batches` with `Authorization: Bearer <key>` and a batch of the PetClinic shape.

**Expected result:** 202; the statements are stored for that project; exactly one batch event is published.

## TC-ING-02 A batch with a missing or unknown key is refused and not stored

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US7.1, NFR5 |
| Risks | R04 |
| Expected result from | US7.1 acceptance criterion (HTTP 401) |
| Automated by | `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/IngestIT.java` (invalidKeyIs401NothingIsStoredAndNoEventIsPublished); `docs/testing/api/qopt-api.postman_collection.json` (folder "Ingest") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Platform running.

**Steps:**
1. Send a valid batch without `Authorization`.
2. Send it with `Bearer wrong-key`.

**Expected result:** Both 401; no row in the statement tables; no event.

## TC-ING-03 A malformed or oversized batch is refused with 400

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | US7.1 |
| Risks | R01 |
| Expected result from | `IngestProperties` (maximum batch size); ingest contract |
| Automated by | `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/IngestIT.java` (oversizedOrMalformedBatchIs400AndNothingIsStored); `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/batch/BatchValidatorTest.java`; `docs/testing/api/qopt-api.postman_collection.json` (folder "Ingest") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with a valid key.

**Steps:**
1. Send a batch that is not JSON.
2. Send a batch with an unknown field.
3. Send a batch one event above the configured maximum.

**Expected result:** Each answers 400; nothing is stored.

## TC-ING-04 No raw bind value reaches the platform (NFR4)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | error guessing |
| Requirements | US1.4, NFR4 |
| Risks | R05 |
| Expected result from | NFR4; US1.4 |
| Automated by | `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/IngestIT.java` (nfr4NoKeyAndNoRawValueInTablesOrLogs); `qopt-collector-core/src/test/java/io/github/akulebyakin/qopt/collector/CollectorTest.java`; `qopt-spring-boot4-starter/src/test/java/io/github/akulebyakin/qopt/boot4/it/QoptStarterIT.java` |
| Cycle 0 | PASS (report section 3: a data-only dump of the platform database contains none of the 20 search prefixes) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Application with the starter; statements with values such as `4111 1111 1111 1111` and an e-mail.

**Steps:**
1. Run the statements.
2. Dump the platform database and the service logs.
3. Search for the values.

**Expected result:** 0 occurrences of any raw value; the stored statements contain `?` placeholders and only the parameter shape (type, length class, wildcards).

## TC-ING-05 Each statement is linked to the first application frame (US1.2)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US1.2 |
| Risks | R01 |
| Expected result from | US1.2 acceptance criterion |
| Automated by | `qopt-collector-core/src/test/java/io/github/akulebyakin/qopt/collector/CodeLocatorTest.java` |
| Cycle 0 | PASS (report section 3: route patterns and the controller method as place in code) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** `qopt.app-packages` set to the application package.

**Steps:**
1. Execute a statement from a controller through a proxy and framework frames.

**Expected result:** The place in code is the first frame in the application package (class, method, line); framework, proxy and collector frames are skipped; an unknown line is -1.

## TC-ING-06 The collector fails open when the platform is unreachable (NFR6)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | error guessing |
| Requirements | NFR6 |
| Risks | R06 |
| Expected result from | NFR6 (0 agent exceptions reach application code) |
| Automated by | `qopt-collector-core/src/test/java/io/github/akulebyakin/qopt/collector/FaultInjectionTest.java` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Collector enabled; collector URL points to a stopped server, a server answering 500, or one that never answers.

**Steps:**
1. Execute statements in the application for each fault.

**Expected result:** Every statement returns its normal result; no exception reaches the application; the sender recovers after a failed batch.

## TC-ING-07 The starter connects a Spring Boot 3 and a Spring Boot 4 application without code changes (US1.1)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | positive |
| Technique | use case |
| Requirements | US1.1 |
| Risks | R01 |
| Expected result from | US1.1; ADR 0004, 0008 |
| Automated by | `qopt-spring-boot3-starter/src/test/java/io/github/akulebyakin/qopt/boot3/it/QoptStarterIT.java`; `qopt-spring-boot4-starter/src/test/java/io/github/akulebyakin/qopt/boot4/it/QoptStarterIT.java` |
| Cycle 0 | PASS (report section 3: Spring Boot 4.1 PetClinic, "qopt collector enabled", no warnings) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Test application per Boot line with the starter dependency and the four `qopt.*` settings.

**Steps:**
1. Start the application.
2. Call one endpoint.

**Expected result:** The collector reports `qopt collector enabled`; the statements of the request arrive at the stub collector with the route pattern; the application answers as without the starter.
