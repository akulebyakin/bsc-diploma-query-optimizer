# TC-VER: Verification by replay

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-VER-01 A verification of an index suggestion reaches DONE with a verdict

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | positive |
| Technique | use case |
| Requirements | US4.1, US4.2, SC2 |
| Risks | R09 |
| Expected result from | ADR 0012; OpenAPI `startVerification` 201 |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/verification/VerificationWorkflowIT.java` (requestedVerificationReachesDoneWithAVerdictAndIsAnnounced); `qopt-web/e2e/system/system.spec.ts` (a verification of the index suggestion reaches a final status); `docs/testing/api/qopt-api.postman_collection.json` (folder "Verification") |
| Cycle 0 | PASS (report section 5: verifications 4 and 7, IMPROVES) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with a database copy and recorded requests; index suggestion UNVERIFIED.

**Steps:**
1. Start a verification with 10 runs.
2. Poll `GET /verifications/{id}` until a final status.
3. Open the result.

**Expected result:** Start answers 201 with status QUEUED; the job passes RUNNING and ends DONE; the result has a verdict, medians, p95, the interval and 10 runs per variant; the copy container is removed; the target database is not touched.

## TC-VER-02 Runs per variant at the boundaries 9/10/50/51

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | US4.2, NFR3 |
| Risks | R03 |
| Expected result from | OpenAPI `StartVerificationRequest.repetitions` 10-50; UX spec V-08 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/verification/VerificationApiIT.java` (preconditionsAndFieldsAreChecked); `qopt-web/src/pages/verify/VerifyPage.test.tsx`; `docs/testing/api/qopt-api.postman_collection.json` (folder "Verification") |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Suggestion with a copy and recorded requests.

**Steps:**
1. Start with `repetitions` 9, 10, 50 and 51.

**Expected result:** 9 and 51: 422 `VALIDATION_FAILED`, `fieldErrors[0]` = {`repetitions`, `OUT_OF_RANGE`}; the form shows V-08 "Enter a whole number from 10 to 50. ...". 10 and 50: accepted.

## TC-VER-03 Without a database copy the verification cannot start (ERR-05)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US4.1 |
| Risks | R09 |
| Expected result from | OpenAPI `startVerification` 422 `NO_SNAPSHOT`; UX spec ERR-05 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/verification/VerificationApiIT.java` (preconditionsAndFieldsAreChecked); `qopt-web/src/pages/verify/VerifyPage.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Project without a copy.

**Steps:**
1. Open Verify for a suggestion.
2. Send `POST /suggestions/{id}/verifications`.

**Expected result:** The page shows ERR-05; the API answers 422 `NO_SNAPSHOT`; no job is queued.

## TC-VER-04 A statement that changes data is refused without a job (ADR 0032)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US4.1 |
| Risks | R09 |
| Expected result from | ADR 0032; OpenAPI 422 `STATEMENT_CHANGES_DATA`; UX spec I-06 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/verification/VerificationApiIT.java` (aSuggestionWhoseStatementChangesDataIsRefusedWithoutAJob) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Suggestion whose statement is an `UPDATE` or a `SELECT ... FOR UPDATE`.

**Steps:**
1. Start a verification.

**Expected result:** 422 `STATEMENT_CHANGES_DATA`; no `verification_run` row; "Verify" is disabled with I-06.

## TC-VER-05 A second start while one is queued or running is refused (ERR-06)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | state transition |
| Requirements | US4.1 |
| Risks | R09 |
| Expected result from | OpenAPI 409 `VERIFICATION_RUNNING`; UX spec ERR-06 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/verification/VerificationApiIT.java` (aSecondStartWhileOneIsActiveIs409WithTheRunningId) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** A verification of the suggestion is QUEUED.

**Steps:**
1. Start another verification of the same suggestion.

**Expected result:** 409 `VERIFICATION_RUNNING` with the id of the running verification; the form shows ERR-06 with "Open the running verification".

## TC-VER-06 Cancel: a queued job becomes CANCELLED, a started job cannot be cancelled

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | state transition |
| Requirements | US4.1 |
| Risks | R09 |
| Expected result from | ADR 0012; OpenAPI `cancelVerification`; UX spec C-03, I-07 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/verification/VerificationApiIT.java` (theRequesterCancelsTheirOwnQueuedVerification, aStartedJobIsNotCancellable, someoneElsesVerificationOnlyATechLeadMayCancel); `qopt-web/e2e/errors.spec.ts` (C-03) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Playwright passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** One QUEUED and one RUNNING verification of the requester; one of another user.

**Steps:**
1. PATCH status CANCELLED on each.

**Expected result:** QUEUED: 200, status CANCELLED, I-07. RUNNING: 409 `VERIFICATION_NOT_CANCELLABLE`. Another user's: 403 unless the caller is Tech lead.

## TC-VER-07 Statements with `fetch first ? rows only` and `= any (?)` are replayed (E2E-2)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US4.1 |
| Risks | R02 |
| Expected result from | ADR 0005 amendment 2026-11-28 (row limit 20, offset 0, 16 array elements) |
| Automated by | `qopt-replay/src/test/java/io/github/akulebyakin/qopt/replay/ReplayIT.java` (indexVariantWithPaginationAndAnyArrayNeedsNoValuesFromTheCaller); `qopt-replay/src/test/java/io/github/akulebyakin/qopt/replay/params/ParameterSynthesizerPlanTest.java` (anyArrayIsSampledFromItsColumn); `qopt-replay/src/test/java/io/github/akulebyakin/qopt/replay/params/ColumnInferenceEdgeCasesTest.java` (fetchNextIsPaginationButFirstWithoutFetchIsNot) |
| Cycle 0 | FAIL (E2E-2: verifications 2 and 6 REFUSED) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Index suggestion for a paged Hibernate 7 query and for a batch fetch with an array parameter.

**Steps:**
1. Start a verification of each.

**Expected result:** Neither is REFUSED for its statement shape; both reach DONE (or INCONCLUSIVE for a noisy baseline) with values synthesised from the copy.

## TC-VER-08 The replay uses the most frequent parameter shapes, not the latest (E2E-3)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US4.1 |
| Risks | R02 |
| Expected result from | ADR 0012 amendment (most frequent shape combination, share in the evidence) |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/verification/ReplaySpecsIT.java` (theMostFrequentShapesWinOverAnAtypicalLastExecution, onATieTheNewestShapesWin) |
| Cycle 0 | FAIL (E2E-3: verification 1 REFUSED after an empty search ended the load) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Recorded executions: most with a prefix pattern, the latest with `%` only.

**Steps:**
1. Start a verification.

**Expected result:** The replay uses the prefix shape; the evidence has `shapes` with the chosen share of all recorded executions; the run is not refused.

## TC-VER-09 Verdict rule at its boundaries (CV 10 %, interval against 1, neutral zone)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | US4.2, NFR3 |
| Risks | R03 |
| Expected result from | ADR 0006, ADR 0070; US4.2 |
| Automated by | `qopt-verdict/src/test/java/io/github/akulebyakin/qopt/verdict/VerdictRuleTest.java`; `qopt-verdict/src/test/java/io/github/akulebyakin/qopt/verdict/VerdictPropertiesTest.java`; `qopt-verdict/src/test/java/io/github/akulebyakin/qopt/verdict/WorkedExamplesTest.java` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Pure function `VerdictCalculator.decide(cv, lower, upper)` with the default configuration.

**Steps:**
1. Evaluate the boundary inputs of [04-test-design.md](../04-test-design.md) section 2.3.

**Expected result:** CV 0.10 with [0.40, 0.50]: IMPROVES; CV nextUp(0.10) with [0.85, 0.95]: INCONCLUSIVE; CV 0.15 with upper nextDown(0.80): IMPROVES, 0.80: INCONCLUSIVE; CV 0.15 with lower nextUp(1.25): DEGRADES, 1.25: INCONCLUSIVE; upper nextDown(1): IMPROVES; [0.97, 1.0]: NEUTRAL; lower nextUp(1): DEGRADES; [0.95, 1.05]: NEUTRAL; [nextDown(0.95), 1.01]: INCONCLUSIVE; harmful only above 1.05.

## TC-VER-10 Fewer than 10 runs per variant are rejected by the verdict module

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | US4.2, NFR3 |
| Risks | R03 |
| Expected result from | NFR3 (at least 10 runs); ADR 0006 |
| Automated by | `qopt-verdict/src/test/java/io/github/akulebyakin/qopt/verdict/InputValidationTest.java` (rejectsTooFewRuns, minRunsIsConfigurable) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Default configuration (minimum 10).

**Steps:**
1. Evaluate 9 before runs against 10 after runs, and the reverse.
2. Evaluate 10 against 10.

**Expected result:** 9 runs: `IllegalArgumentException` "before has 9 runs, at least 10 are required" (or "after has 9 runs"); 10 runs: a result.

## TC-VER-11 The result shows the evidence of US5.2 and the speedup of the geometric means (E2E-7)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US5.2, SC3 |
| Risks | R12 |
| Expected result from | US5.2; UX spec SCR-09; LOG 2026-11-28 (speedup = 1 / ratio) |
| Automated by | `qopt-web/src/pages/verification/VerificationPage.test.tsx`; `qopt-web/e2e/sc2-problem-to-result.spec.ts` (SC2: open a problem and see the verification result) |
| Cycle 0 | FAIL (E2E-7: speedup 7.9x was the ratio of medians, the interval the ratio of geometric means 0.131) |
| Last result | PASS |
| Evidence | cycle 2: Vitest, Playwright passed; retest of E2E-7 on main passed (evidence/cycle-2/retest) ([05](../05-execution-report.md)) |

**Preconditions:** A DONE verification.

**Steps:**
1. Open `/projects/{id}/verifications/{vid}`.

**Expected result:** The verdict, the speedup equal to 1 / ratio, its 95 % range and every run are shown in the answer; median and p95 before and after are under "Numbers"; the speedup equals the Speedup column of the Suggestions list.

## TC-VER-12 The result names the workload, never "null" (E2E-5)

| Field | Value |
|---|---|
| Priority | P4 |
| Smoke | no |
| Type | positive |
| Technique | error guessing |
| Requirements | US5.2 |
| Risks | R12 |
| Expected result from | UX spec SCR-09 header; manual-check-2026-11-30 E2E-5 |
| Automated by | `qopt-web/src/pages/verification/VerificationPage.test.tsx` |
| Cycle 0 | FAIL (E2E-5: "Workload: null") |
| Last result | PASS |
| Evidence | cycle 2: Vitest passed; retest of E2E-5 on main passed (evidence/cycle-2/retest) ([05](../05-execution-report.md)) |

**Preconditions:** A DONE verification created by the worker on the real API.

**Steps:**
1. Open the result page and its tab "Conditions".

**Expected result:** "Conditions" shows "Workload: Recorded executions of the query, last 24 hours" and the database copy; the word "null" does not appear.

## TC-VER-13 Plans before and after are shown as trees with the changed nodes marked

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US5.3 |
| Risks | R12 |
| Expected result from | ADR 0043, 0044; UX spec SCR-09 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/verification/service/PlansTest.java`; `qopt-web/src/widgets/verification-result/PlanComparison.test.tsx`; `qopt-web/e2e/plans.spec.ts` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** A DONE verification of an index suggestion (plans recorded with EXPLAIN ANALYZE after the measured runs).

**Steps:**
1. Open the result and its tab "What changed", then "PostgreSQL plans".

**Expected result:** Both plans are shown side by side as trees; the changed node (Seq Scan -> Index Scan) is marked "Changed"; nodes show estimated cost and, for new plans, actual time, rows and loops; long lines do not widen the page.
