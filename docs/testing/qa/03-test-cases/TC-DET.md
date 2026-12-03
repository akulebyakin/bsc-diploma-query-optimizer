# TC-DET: Detection of problems

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-DET-01 N+1 is reported from 10 repeated statements, not from 9

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | boundary |
| Technique | BVA |
| Requirements | US2.1 |
| Risks | R07 |
| Expected result from | US2.1 (threshold 10, configurable) |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/NPlusOneDetectorTest.java` (thresholdBoundary); `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/NPlusOneDetectorPropertiesTest.java` |
| Cycle 0 | PASS (report section 4: D1 found with 19 per request; pets with 5 per request not reported) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Threshold 10.

**Steps:**
1. Analyse a request with a parent statement followed by 9, 10 and 11 statements of the same form with different parameters.

**Expected result:** 9: no finding; 10 and 11: one N+1 finding with the repeated statement, the repeat count and the place in code.

## TC-DET-02 Repeated writes and repeats without parameters are not N+1

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US2.1 |
| Risks | R07 |
| Expected result from | US2.1 (same form, differing only in parameter values) |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/NPlusOneDetectorTest.java` (repeatedWritesAreNotNPlusOne, repeatsWithoutParametersOrWithoutAPrecedingStatementAreNotNPlusOne) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Threshold 10.

**Steps:**
1. Analyse 10 `DELETE` statements in a loop.
2. Analyse 10 identical statements without parameters.

**Expected result:** No N+1 finding in either case.

## TC-DET-03 A sequential scan on a large table of the copy is reported as a full scan

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US2.2 |
| Risks | R08 |
| Expected result from | US2.2; ADR 0005 |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/PetClinicAnalysisIT.java`; `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/AnalysisCopyIT.java` |
| Cycle 0 | PASS (report section 4: D2, 4 full scans of visits, about 901,592 rows) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with a registered database copy; statement on `visits` without an index on `pet_id`.

**Steps:**
1. Run the analysis.

**Expected result:** A FULL_SCAN problem with the table name and the estimated row count; the run has `fullScanStatus` = DONE.

## TC-DET-04 Without a database copy the full-scan step is skipped and I-03 is shown

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US2.2 |
| Risks | R08 |
| Expected result from | US2.2 ("without a registered snapshot this analysis is not run"); UX spec I-03 |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/AnalysisCopyIT.java`; `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/AnalysisServiceScenarioTest.java`; `qopt-web/src/pages/problems/ProblemsPage.test.tsx` |
| Cycle 0 | PASS (report section 6: the automatic analysis before the copy was registered had its full-scan step SKIPPED) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Project without a database copy.

**Steps:**
1. Run the analysis.
2. Open Problems.

**Expected result:** `fullScanStatus` = SKIPPED; no FULL_SCAN problem; banner I-03 "Full table scans are not checked because this project has no database copy. ..."

## TC-DET-05 Problems are filtered by endpoint and sorted by share of time

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US5.1, US2.4, SC2 |
| Risks | R11 |
| Expected result from | OpenAPI `listProblems`; UX spec SCR-05 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/problem/ProblemsApiIT.java`; `qopt-web/src/pages/problems/ProblemsPage.test.tsx`; `qopt-web/e2e/sc2-problem-to-result.spec.ts` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest, Playwright passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Project with problems on several endpoints.

**Steps:**
1. Open Problems with the filter `GET /owners`.

**Expected result:** Only problems of that endpoint, each with type, calls, share of time and place in code, ordered by share of time descending; the filter is in the address.
