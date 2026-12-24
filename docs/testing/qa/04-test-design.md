# 04. Test design techniques

EP, BVA, decision tables and state transitions: where they are used, what they saved, and tests added where they
showed a gap. "Effect" counts test inputs (one parameterised test with six rows = six inputs).

## 1. Summary

| # | Subject | Technique | Input space without the technique | Inputs tested | Gap found and closed here |
|---|---|---|---|---|---|
| 2.1 | Runs per variant (V-08) | EP + BVA | every integer 0-100 (101) and non-integers | 6 + 1 nominal | none |
| 2.2 | N+1 threshold (US2.1) | EP + BVA | repeat counts 1-∞ per request shape | 3 boundary + 5 class + properties | none |
| 2.3 | Verdict rule (ADR 0006) | EP + BVA | continuous (cv, lower, upper) | 5 classes, 18 boundary points | none |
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
| Class | Test |
|---|---|
| below / at / above threshold (9, 10, 11) | `NPlusOneDetectorTest.thresholdBoundary` |
| repeated writes; no parameters; no preceding statement; outside a request; interleaved | one test each in `NPlusOneDetectorTest` |
| generated request shapes (finding ⇔ threshold reached; endpoint shares ≤ 1) | `NPlusOneDetectorPropertiesTest` |

Real data (cycle 0): `pets` N+1 (5 per request) not reported, `visits` N+1 (19) reported.

### 2.3 Verdict rule (ADR 0006)
(baseline CV, CI lower, CI upper) → verdict, rules in fixed order. `VerdictRuleTest` checks each boundary and its
neighbour (`Math.nextUp`/`nextDown`):

| Rule | Class | Boundary points tested |
|---|---|---|
| 1 | CV > 0.10 → INCONCLUSIVE, unless upper < 0.80 or lower > 1.25 (ADR 0070) | 0.10 (IMPROVES), nextUp(0.10) (INCONCLUSIVE); upper nextDown(0.80), 0.80; lower nextUp(1.25), 1.25 |
| 2 | upper < 1 → IMPROVES | nextDown(1.0) (IMPROVES), 1.0 (not IMPROVES) |
| 3 | lower > 1 → DEGRADES | nextUp(1.0) (DEGRADES), 1.0 (not DEGRADES) |
| 4 | [lower, upper] ⊆ [0.95, 1.05] → NEUTRAL | 0.95 and 1.05 inclusive; nextDown(0.95), nextUp(1.05) (INCONCLUSIVE) |
| 5 | otherwise → INCONCLUSIVE | [0.90, 1.10] |
| harmful | lower > 1.05 | 1.05 (not harmful), nextUp(1.05) (harmful) |

Also: rule order where rules overlap (`rule2PrecedesNeutral`), minimum 10 runs (`rejectsTooFewRuns`: 9 refused),
and Newman recomputes the verdict of a real result from its own `baselineCv`, `ciLower`, `ciUpper`.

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
Classes: blank; 1-100 after stripping; > 100; duplicate in any case. Had: blank, 101, duplicates. Added: exactly 100
and one character in spaces (`aNameOfExactly100CharactersIsAccepted`).

### 2.6 Paging (`page` 0..10737418, `size` 1..200)
Had: invalid `size` 0/201, `page` -1 on three lists; valid boundary only on users. Added: `size` 1 and 200 on problems
(`pageSizeAtTheLimitsIsAccepted`); Newman runs the same six inputs on the stack.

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
| MANAGE_PROJECT (key, members; own project, ADR 0073) | Y | Y | Y | Y | - | - | as its account |
| ADD_SNAPSHOT | - | - | Y | - | - | - | as its account |
| REGISTER_PROJECT | Y | Y | Y | Y | - | - | as its account |
| MANAGE_USERS | - | - | - | Y | - | - | - |
| START_ANALYSIS | - | - | - | Y | - | - | Y |

Script client = account with DEVELOPER and DBA (ADR 0037).

| Test | Checks |
|---|---|
| `ActionTest.theMatrixIsTheTableOfTheUxSpecification` | `Action` against an independent copy of this table |
| `MethodSecurityIT` | 10 actions × 4 roles + no role + guest on service methods |
| `ProjectAndUserRoleMatrixIT` | HTTP operations per role |
| `onlyStartAnalysisAllowsTheScriptClientWithoutRole` | last column |
| Newman | 4 script-client refusals on the running stack |

Effect: 16 role sets × 10 actions = 160 rules. `rightsAddUp` proves rights are the union of roles, so 4 single roles
(40) + 3 other callers (30) = 70 rules suffice, all tested.

### 3.2 Start of a verification (`startVerification`; ERR-05 to ERR-08, ADR 0032, 0034)
Conditions in code order: role allows; not a merged duplicate; read-only statement; project has a copy; recorded
requests in the period; no active verification of the suggestion. Field errors are EP classes (section 2).

| Rule | Role | Not merged | Read only | Copy | Requests | None active | Outcome | Tested by |
|---|---|---|---|---|---|---|---|---|
| R1 | no | any | any | any | any | any | 403 `FORBIDDEN` | `VerificationApiIT.startFollowsTheRoleMatrix` |
| R2 | yes | no | any | any | any | any | 409 `SUGGESTION_MERGED` | `OneIndexSuggestionApiIT.aMergedDuplicateOpensByIdButCannotBeVerifiedOrDecided` |
| R3 | yes | yes | no | any | any | any | 422 `STATEMENT_CHANGES_DATA` | `aSuggestionWhoseStatementChangesDataIsRefusedWithoutAJob` |
| R4 | yes | yes | yes | no | any | any | 422 `NO_SNAPSHOT` | `preconditionsAndFieldsAreChecked` |
| R5 | yes | yes | yes | yes | no | any | 422 `NO_WORKLOAD` | `preconditionsAndFieldsAreChecked` |
| R6 | yes | yes | yes | yes | yes | no | 409 `VERIFICATION_RUNNING` | `aSecondStartWhileOneIsActiveIs409WithTheRunningId`, Newman |
| R7 | yes | yes | yes | yes | yes | yes | 201 QUEUED | `startQueuesTheJob...`, Newman |

Effect: 6 conditions = 64 combinations; the first failing one decides, so 7 rules cover all 64, each tested.

## 4. State transitions

### 4.1 Suggestion status (`recommendation_status_transition`, UX spec 3.6)
```mermaid
stateDiagram-v2
  [*] --> UNVERIFIED
  UNVERIFIED --> VERIFIED: verification with verdict
  UNVERIFIED --> REJECTED
  VERIFIED --> ACCEPTED
  VERIFIED --> REJECTED
  ACCEPTED --> VERIFIED: reopen
  REJECTED --> UNVERIFIED: reopen
```

Pairs not drawn are refused; both arrows into VERIFIED need a finished verification with a verdict. Had: 6 of 12
status pairs. Added: `DatabaseRulesIT.recommendationStatusFollowsOnlyTheAllowedTransitions` runs all 12
against the trigger (allowed → one history row; refused → SQLSTATE 23514, row unchanged; VERIFIED without a verdict
refused). Coverage 6/12 → 12/12.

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

The UX spec shows RUNNING → CANCELLED; contract, API and SPA allow cancelling only QUEUED. Recorded as DEF-24.

## 5. Property-based tests (jqwik 1.9.3, fixed seeds)
Generated inputs inside each partition: `VerdictPropertiesTest`, `StatsPropertiesTest`, `MeasurementPropertiesTest`,
`ParameterInferencePropertiesTest`, `NPlusOneDetectorPropertiesTest`, `IndexAdvisorPropertiesTest`,
`FingerprintsPropertiesTest`. Strength: PIT ([07](07-metrics.md)).

## 6. Error guessing
Where no natural partitions exist: long inputs that make regexes recurse (DEF-12, DEF-18), JSON shared between
services (DEF-01), atypical last executions (DEF-03), responses leaking stack traces or SQL errors (Newman).
