# 04. Test design techniques

Where the platform's tests use equivalence partitioning (EP), boundary value analysis (BVA), decision tables and state
transition testing, what each technique saved or added, and the tests added in this work where a technique showed a
gap. Property-based tests (jqwik) cover the same partitions with generated inputs; they are listed in section 5.

The numbers in "Effect" count test inputs, not test methods: one parameterised test with six rows is six inputs.

## 1. Summary

| # | Subject | Technique | Input space without the technique | Inputs tested | Gap found and closed here |
|---|---|---|---|---|---|
| 2.1 | Runs per variant (V-08) | EP + BVA | every integer 0-100 (101) and non-integers | 6 + 1 nominal | none |
| 2.2 | N+1 threshold (US2.1) | EP + BVA | repeat counts 1-∞ per request shape | 3 boundary + 5 class + properties | none |
| 2.3 | Verdict rule (ADR 0006) | EP + BVA | continuous (cv, lower, upper) | 5 classes, 14 boundary points | none |
| 2.4 | Reject reason (V-10, V-11) | EP + BVA | lengths 0-∞ | before 4, after 7 | 10, 500 and a padded 9 were untested |
| 2.5 | Project name (V-04, V-05) | EP + BVA | lengths 0-∞, letter case | before 4, after 6 | 1 and 100 were untested |
| 2.6 | Paging `page`, `size` | EP + BVA | 2 integers | before 4 invalid + 1 valid (other endpoint), after 4 + 3 | valid `size` 1 and 200 on problems |
| 3.1 | Who may do what (UX spec 3.3) | decision table | 2^4 role sets × 10 actions = 160, plus guest and script client | 70 rules (10 × 7 caller kinds) | none |
| 3.2 | Start of a verification | decision table | 2^6 = 64 condition combinations | 7 rules | none |
| 4.1 | Suggestion status | state transition | 4 × 4 = 16 status pairs | before 6 of 12 pairs, after 12 of 12 | 6 pairs untested, incl. 5 refusals |
| 4.2 | Verification job status | state transition | 6 × 6 = 36 status pairs | 7 transitions + 1 refusal | UX spec shows a transition the system forbids (DEF-24) |

Tests added in this work (cycle 2): `DatabaseRulesIT.recommendationStatusFollowsOnlyTheAllowedTransitions` (12 rows),
`SuggestionsApiIT.rejectReasonBoundariesCountTheTrimmedText`, `ProjectsApiIT.aNameOfExactly100CharactersIsAccepted`,
`ProblemsApiIT.pageSizeAtTheLimitsIsAccepted` (2 rows). Their results are in [05](05-execution-report.md).

## 2. Equivalence partitioning and boundary values

### 2.1 Runs per variant (`StartVerificationRequest.repetitions`, V-08)
| Class | Values | Expected | Tested by |
|---|---|---|---|
| missing | - | V-07 "Enter the number of runs." / 422 `REQUIRED` | `start-verification/model/schema.test.ts` |
| not a whole number | `10.5`, `ten` | V-08 | `schema.test.ts` |
| below range | 9 (boundary) | V-08 / 422 `OUT_OF_RANGE` | `schema.test.ts`, `VerificationApiIT.preconditionsAndFieldsAreChecked`, Newman "Runs 9" |
| in range | 10, 50 (boundaries), 12 (nominal) | accepted | `schema.test.ts` ("accepts 10 to 50 runs"), `VerificationApiIT` (12), Newman (10) |
| above range | 51 (boundary) | V-08 / 422 `OUT_OF_RANGE` | `schema.test.ts`, `VerificationApiIT`, Newman "Runs 51" |

Effect: 7 inputs instead of 101 integers; every boundary of the contract (`minimum: 10`, `maximum: 50`) is tested on
both sides in the SPA and in the API.

### 2.2 N+1 threshold (US2.1, threshold 10)
Classes: repeats below the threshold; at or above it; repeated writes (not a load); repeats without parameters or
without a preceding statement; statements outside a request; interleaved requests. Boundary: 9, 10, 11
(`NPlusOneDetectorTest.thresholdBoundary`, `@CsvSource({"9, false", "10, true", "11, true"})`); each other class has its
own test in the same class. `NPlusOneDetectorPropertiesTest` generates request shapes with a fixed seed and checks the
invariants (a finding exists exactly when a group reaches the threshold; shares of an endpoint do not exceed 1).
Cycle 0 confirms the boundary on real data: the `pets` N+1 with 5 statements per request is not reported, the `visits`
N+1 with 19 is.

### 2.3 Verdict rule (ADR 0006)
The rule maps (baseline CV, interval lower bound, upper bound) to a verdict in a fixed order. Partitions, in rule
order, and the boundary points `VerdictRuleTest` evaluates (with `Math.nextUp`/`nextDown`, so the boundary and its
neighbour are both tested):

| Rule | Class | Boundary points tested |
|---|---|---|
| 1 | CV > 0.10 → INCONCLUSIVE | 0.10 (IMPROVES), nextUp(0.10) (INCONCLUSIVE) |
| 2 | upper < 1 → IMPROVES | nextDown(1.0) (IMPROVES), 1.0 (not IMPROVES) |
| 3 | lower > 1 → DEGRADES | nextUp(1.0) (DEGRADES), 1.0 (not DEGRADES) |
| 4 | [lower, upper] ⊆ [0.95, 1.05] → NEUTRAL | 0.95 and 1.05 inclusive; nextDown(0.95), nextUp(1.05) (INCONCLUSIVE) |
| 5 | otherwise → INCONCLUSIVE | [0.90, 1.10] |
| harmful | lower > 1.05 | 1.05 (not harmful), nextUp(1.05) (harmful) |

Order is tested where two rules overlap (`rule2PrecedesNeutral`: [0.97, 0.99] is IMPROVES, not NEUTRAL). The minimum
of 10 runs is a boundary of its own (`InputValidationTest.rejectsTooFewRuns`: 9 refused, 10 accepted). The Newman run
checks the same rule on a real result: the verdict in `/verifications/{id}/result` is recomputed from its own
`baselineCv`, `ciLower`, `ciUpper` and compared.

### 2.4 Reject reason (`DecisionRequest.reason`; V-10, V-11)
Classes: missing; blank; shorter than 10 after trimming; 10-500; longer than 500.

| Input | Expected | Before this work | Added |
|---|---|---|---|
| none | 422 `REQUIRED` | tested | |
| `"too short"` (9) | 422 `TOO_SHORT` | tested | |
| 9 characters with 3 spaces on each side (15 raw) | 422 `TOO_SHORT` (trimmed) | - | yes |
| exactly 10 | 200 REJECTED | - | yes |
| 34 characters (nominal) | 200 REJECTED | tested | |
| exactly 500 | 200 REJECTED | - | yes |
| 501 | 422 `TOO_LONG` | tested | |

Effect: valid boundaries 0 of 2 → 2 of 2; the trimming rule of the contract ("at least 10 characters after
trimming") had no test.

### 2.5 Project name (`RegisterProjectRequest.name`; V-04, V-05, ERR-03)
Classes: blank; 1-100 after stripping; longer than 100; a name already used in any letter case. Before: blank and 101
(`aBlankNameIsRequired`, `aNameOver100CharactersIsTooLong`), duplicates (`theNameIsStrippedBeforeTheCheck`). Added:
exactly 100 characters and one character surrounded by spaces (`aNameOfExactly100CharactersIsAccepted`).

### 2.6 Paging (`page` 0..10737418, `size` 1..200)
Invalid classes were tested on problems, users and verifications (`size` 0 and 201, `page` -1). The valid boundaries
were tested only on users (`size=200`). Added on problems: `size` 1 and 200 with `page` 0
(`pageSizeAtTheLimitsIsAccepted`); the Newman collection runs the same six inputs on the compose stack.

## 3. Decision tables

### 3.1 Who may do what (UX spec 3.3; `Action`, ADR 0037, 0038)
Conditions: the caller (guest, signed in without a role, Developer, Tech lead, DBA, Administrator, script client)
and the action. Y = allowed, - = 403 `FORBIDDEN` (guest: 401 `UNAUTHENTICATED`).

| Action | Developer | Tech lead | DBA | Administrator | No role | Guest | Script client |
|---|---|---|---|---|---|---|---|
| VIEW (problems, suggestions, verifications, connection, copies) | Y | Y | Y | Y | - | - | as its account |
| START_VERIFICATION | Y | Y | Y | - | - | - | as its account |
| CANCEL_OWN_VERIFICATION | Y | Y | Y | - | - | - | as its account |
| CANCEL_ANY_VERIFICATION | - | Y | - | - | - | - | - |
| DECIDE | - | Y | - | - | - | - | - |
| CREATE_ACCESS_KEY | - | - | - | Y | - | - | - |
| ADD_SNAPSHOT | - | - | Y | - | - | - | as its account |
| REGISTER_PROJECT | - | - | - | Y | - | - | - |
| MANAGE_USERS | - | - | - | Y | - | - | - |
| START_ANALYSIS | - | - | - | Y | - | - | Y |

The script client's account has the roles DEVELOPER and DBA (ADR 0037); "as its account" means the rights of those
roles. Tests: `ActionTest.theMatrixIsTheTableOfTheUxSpecification` compares `Action` with an independent copy of
this table; `MethodSecurityIT` runs 10 actions × 4 roles = 40 rows plus "no role" and "guest" on the service methods;
`ProjectAndUserRoleMatrixIT` runs the HTTP operations per role; `onlyStartAnalysisAllowsTheScriptClientWithoutRole`
covers the last column. Newman checks four rules of the script client on the running stack (`GET /users`,
`POST /projects`, `POST /projects/{id}/access-key`, `POST /suggestions/{id}/decision`: 403).

Effect: a user can hold several roles, so the full space is 16 role sets × 10 actions = 160 rules plus the other
callers. `ActionTest.rightsAddUp` and `MethodSecurityIT.rightsAddUp` show that rights are the union of the roles'
rights; that property reduces the table to the 4 single roles (40 rules) plus the 3 other callers (30 rules) = 70
rules, all tested.

### 3.2 Start of a verification (`startVerification`; ERR-05 to ERR-08, ADR 0032, 0034)
Conditions, in the order of `@PreAuthorize` and `VerificationService.queue` (read in the code): the role allows the
start; the suggestion is not a merged duplicate; the statement only reads; the project has a database copy; recorded
requests exist in the period; no other verification of the suggestion is active (a unique index, checked by the
insert). Field errors (`snapshotId` of another project, `workloadId` format, `repetitions` range) are EP classes of
section 2, not conditions here.

| Rule | Role | Not merged | Read only | Copy | Requests | None active | Outcome | Tested by |
|---|---|---|---|---|---|---|---|---|
| R1 | no | any | any | any | any | any | 403 `FORBIDDEN` | `VerificationApiIT.startFollowsTheRoleMatrix` |
| R2 | yes | no | any | any | any | any | 409 `SUGGESTION_MERGED` | `OneIndexSuggestionApiIT.aMergedDuplicateOpensByIdButCannotBeVerifiedOrDecided` |
| R3 | yes | yes | no | any | any | any | 422 `STATEMENT_CHANGES_DATA` | `aSuggestionWhoseStatementChangesDataIsRefusedWithoutAJob` |
| R4 | yes | yes | yes | no | any | any | 422 `NO_SNAPSHOT` | `preconditionsAndFieldsAreChecked` |
| R5 | yes | yes | yes | yes | no | any | 422 `NO_WORKLOAD` | `preconditionsAndFieldsAreChecked` |
| R6 | yes | yes | yes | yes | yes | no | 409 `VERIFICATION_RUNNING` | `aSecondStartWhileOneIsActiveIs409WithTheRunningId`, Newman |
| R7 | yes | yes | yes | yes | yes | yes | 201 QUEUED | `startQueuesTheJob...`, Newman |

Effect: 6 binary conditions give 64 combinations; because the first failing condition decides, 7 rules cover all 64
(the "any" cells), and each rule has a test.

## 4. State transitions

### 4.1 Suggestion status (`recommendation_status_transition`, UX spec 3.6)
States UNVERIFIED, VERIFIED, ACCEPTED, REJECTED; allowed changes UNVERIFIED→VERIFIED (a finished verification with a
verdict), UNVERIFIED→REJECTED, VERIFIED→ACCEPTED, VERIFIED→REJECTED, ACCEPTED→VERIFIED (reopen), REJECTED→UNVERIFIED
(reopen). Writing the same status is not a change (the trigger fires only on a different status).

| From \ To | UNVERIFIED | VERIFIED | ACCEPTED | REJECTED |
|---|---|---|---|---|
| UNVERIFIED | - | allowed with guard | refused | allowed |
| VERIFIED | refused | - | allowed | allowed |
| ACCEPTED | refused | allowed with guard | - | refused |
| REJECTED | allowed | refused | refused | - |

Before this work the API tests covered 5 allowed changes (`SuggestionsApiIT`; UNVERIFIED→VERIFIED through the worker
in `VerificationWorkflowIT`) and one refused change (ACCEPTED→REJECTED in
`transitionsTheDatabaseRefusesAreConflictsNotServerErrors`): 6 of the 12 pairs. VERIFIED→REJECTED was tested only
against the mock API (`e2e/sc3-decision.spec.ts`). The new parameterised
`DatabaseRulesIT.recommendationStatusFollowsOnlyTheAllowedTransitions` runs all 12 pairs against the trigger: the
allowed ones change the row and write exactly one history row; the refused ones raise SQLSTATE 23514 with "is not
allowed", leave the row unchanged and write no history; the two guarded ones are refused with "VERIFIED requires a
finished verification with a verdict" when the row has none. Coverage of status pairs: 6/12 → 12/12.

### 4.2 Verification job (ADR 0012, 0021)
| Transition | Trigger | Tested by |
|---|---|---|
| start → QUEUED | `startVerification` | `VerificationApiIT.startQueuesTheJob...` |
| start → REFUSED | precondition fails in the worker (statement cannot be replayed, scenario of another index) | `VerificationWorkflowIT.suggestionTheJobCannotReplayIsRefusedWithAReasonAndAnnounced`, `storedScenarioVersionWithAnotherIndexIsRefused` |
| QUEUED → RUNNING → DONE | worker claims and finishes | `VerificationWorkflowIT.requestedVerificationReachesDoneWithAVerdictAndIsAnnounced`, Newman |
| RUNNING → FAILED | error during the replay | `VerificationWorkerTest` |
| QUEUED → CANCELLED | requester or tech lead | `VerificationApiIT.theRequesterCancelsTheirOwnQueuedVerification`, `e2e/errors.spec.ts` (C-03) |
| RUNNING → CANCELLED | refused: 409 `VERIFICATION_NOT_CANCELLABLE` | `VerificationApiIT.aStartedJobIsNotCancellable` |
| DONE → CANCELLED | refused: 409 | Newman "Cancel a finished verification" |

Finding: the UX specification still shows RUNNING → CANCELLED (status diagram `docs/ux/diagrams/status-lifecycle.mmd`
and the SCR-08 table, "Running ... Cancel verification -> C-03"), while the contract, the API and the SPA
(`CancelVerificationButton` renders only for QUEUED) allow cancelling a queued job only. Recorded as DEF-24
(documentation).

## 5. Property-based tests (jqwik 1.9.3, fixed seeds)
They complement EP and BVA with generated inputs inside each partition:
`VerdictPropertiesTest`, `StatsPropertiesTest` (qopt-verdict); `MeasurementPropertiesTest`,
`ParameterInferencePropertiesTest` (qopt-replay); `NPlusOneDetectorPropertiesTest`, `IndexAdvisorPropertiesTest`,
`FingerprintsPropertiesTest` (qopt-worker). Strategy section 2 lists them; PIT shows their strength (section 6 there
and [07](07-metrics.md)).

## 6. Error guessing
Used where the input space has no natural partitions: long inputs that make regular expressions recurse (DEF-12,
DEF-18), shared JSON written by one service and read by another (DEF-01, `WorkerWrittenNPlusOneIT`), atypical last
executions (DEF-03), and the Newman check that no response leaks a stack trace or SQL error text.
