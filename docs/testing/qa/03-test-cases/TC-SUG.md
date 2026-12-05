# TC-SUG: Suggestions

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-SUG-01 An index suggestion is a CREATE INDEX statement with status UNVERIFIED

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US3.1 |
| Risks | R08 |
| Expected result from | US3.1; OpenAPI `getSuggestion` |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/IndexAdvisorTest.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (indexSuggestionShowsTheDdlAsChangeAndDiff) |
| Cycle 0 | PASS (report section 4: `visits(pet_id)` for D2) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** FULL_SCAN problem with an equality predicate on `visits.pet_id`.

**Steps:**
1. Open the suggestion.

**Expected result:** `kind` = CREATE_INDEX, `status` = UNVERIFIED, `change` and `diff` contain `CREATE INDEX ... ON visits (pet_id)`.

## TC-SUG-02 Prefix search gets `text_pattern_ops`; a leading wildcard gets no index (I-05)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | EP |
| Requirements | US3.1 |
| Risks | R08 |
| Expected result from | ADR 0040; UX spec I-05 |
| Automated by | `qopt-worker/src/test/java/io/github/akulebyakin/qopt/worker/analysis/IndexAdvisorTest.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/problem/service/ProblemTextsTest.java` |
| Cycle 0 | PASS (report section 4: `text_pattern_ops` for the prefix search; no suggestion for D3) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** Full scans of `owners` for `last_name like ?` with a trailing wildcard and with a leading wildcard.

**Steps:**
1. Run the analysis and open both problems.

**Expected result:** Trailing wildcard: `CREATE INDEX ... (last_name text_pattern_ops)`. Leading wildcard: no suggestion; I-05 "No suggestion could be generated for this problem: {reason}. The query is shown above."

## TC-SUG-03 One index is one suggestion for all its problems (E2E-6)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | US3.1 |
| Risks | R08 |
| Expected result from | ADR 0034; UX spec I-12 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/OneIndexSuggestionApiIT.java`; `qopt-migrate/src/test/java/io/github/akulebyakin/qopt/migrate/IndexRecommendationMergeMigrationIT.java` |
| Cycle 0 | FAIL (E2E-6: 4 identical `visits(pet_id)` suggestions) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed; retest of E2E-6 on main passed (evidence/cycle-2/retest) ([05](../05-execution-report.md)) |

**Preconditions:** Two statement forms on `visits.pet_id` (`= ?` and `= any (?)`).

**Steps:**
1. Run the analysis; list suggestions; open both problems.

**Expected result:** One CREATE_INDEX suggestion, listed once with "and 1 more"; both problems show the same suggestion; a merged duplicate opens by id but cannot be verified or decided (409 `SUGGESTION_MERGED`).

## TC-SUG-04 An N+1 suggestion written by the worker opens and offers verification (E2E-1)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | positive |
| Technique | use case |
| Requirements | US3.2, SC2 |
| Risks | R01 |
| Expected result from | ADR 0033; OpenAPI `getProblem`, `getSuggestion`, `getVerificationOptions` |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/WorkerWrittenNPlusOneIT.java`; `qopt-web/e2e/system/system.spec.ts` (the N+1 suggestion written by the worker opens ...) |
| Cycle 0 | FAIL (E2E-1: 500 on every N+1 problem and suggestion) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed; Newman collection passed; retest of E2E-1 on main passed (evidence/cycle-2/retest) ([05](../05-execution-report.md)) |

**Preconditions:** Batches with an N+1 on `visits` ingested; analysis finished.

**Steps:**
1. `GET /problems/{id}` of the N+1 problem.
2. `GET /suggestions/{id}`.
3. `GET /suggestions/{id}/verification-options`.
4. Open the problem in the SPA and press "Verify".

**Expected result:** All three answer 200; `change` and `diff` are code (e.g. `@BatchSize(size = 32)`), not prose; the Verify form opens.

## TC-SUG-05 Suggestions are filtered by status (decision queue)

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | SC3, US5.2 |
| Risks | R10 |
| Expected result from | OpenAPI `listSuggestions`; UX spec SC3.1 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (filtersByStatusKindAndLatestVerdictAndPages); `qopt-web/src/pages/suggestions/SuggestionsPage.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Suggestions in several statuses.

**Steps:**
1. Open `/projects/{id}/suggestions?status=VERIFIED`.

**Expected result:** Only VERIFIED suggestions, each with its latest verdict and speedup; the page envelope gives the position.
