# TC-DEC: Decisions on suggestions

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-DEC-01 A tech lead accepts a suggestion with the verdict IMPROVES (S-04)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | yes |
| Type | positive |
| Technique | state transition |
| Requirements | SC3, US5.2 |
| Risks | R10 |
| Expected result from | OpenAPI `decide`; UX spec S-04 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (techLeadAcceptsAnImprovingSuggestionAndTheHistoryNamesThemAndTheReason); `qopt-web/e2e/sc3-decision.spec.ts` |
| Cycle 0 | PASS (report section 5: verification 4 IMPROVES, then Accepted) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Suggestion VERIFIED with latest verdict IMPROVES; signed in as Tech lead.

**Steps:**
1. Press "Accept", enter a note, confirm.

**Expected result:** 200 with status ACCEPTED; toast "Suggestion accepted. Apply the change in your code or a migration."; the history names the tech lead, the time and the note.

## TC-DEC-02 A suggestion without the verdict IMPROVES cannot be accepted (I-08)

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | decision table |
| Requirements | SC3 |
| Risks | R10 |
| Expected result from | UX spec I-08; OpenAPI `decide` 409 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (acceptNeedsTheVerdictImprovesOfTheLatestFinishedVerification); `qopt-web/e2e/sc3-decision.spec.ts` (SC3: an inconclusive result cannot be accepted (I-08)) |
| Cycle 0 | PASS (report section 5: INCONCLUSIVE with 10 runs, accepted only after IMPROVES with 30) |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Latest finished verdict INCONCLUSIVE.

**Steps:**
1. Open the result as Tech lead.
2. Send ACCEPT through the API.

**Expected result:** "Accept" is disabled with I-08 "Only suggestions with the verdict "Improves" can be accepted."; the API refuses with a 409 `DECISION_CONFLICT`; the status is unchanged.

## TC-DEC-03 Reject reason length at the boundaries 9/10 and 500/501, after trimming

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | boundary |
| Technique | BVA |
| Requirements | SC3 |
| Risks | R10 |
| Expected result from | OpenAPI `DecisionRequest.reason` (max 500; REJECT needs 10 after trimming); UX spec V-10, V-11 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (rejectNeedsAReasonOfTenCharactersAndReopenGoesBackToNotTested, rejectReasonBoundariesCountTheTrimmedText); `qopt-web/src/features/decide-suggestion/ui/DecisionPanel.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Suggestion UNVERIFIED; signed in as Tech lead.

**Steps:**
1. REJECT with no reason, with 9 characters, with 9 characters surrounded by spaces, with 10, with 500 and with 501 characters.

**Expected result:** None: 422 `REQUIRED`. 9 and padded 9: 422 `TOO_SHORT`. 501: 422 `TOO_LONG`. 10 and 500: 200, status REJECTED. The dialog shows V-10 / V-11 under the field.

## TC-DEC-04 Suggestion status follows only the six allowed transitions

| Field | Value |
|---|---|
| Priority | P1 |
| Smoke | no |
| Type | negative |
| Technique | state transition |
| Requirements | SC3, US4.1 |
| Risks | R10 |
| Expected result from | docs/database `recommendation_status_transition`; UX spec 3.6 |
| Automated by | `qopt-migrate/src/test/java/io/github/akulebyakin/qopt/migrate/reference/ReferenceDataIT.java` (referenceTablesHoldExactlyTheDocumentedRows); `qopt-migrate/src/test/java/io/github/akulebyakin/qopt/migrate/database/DatabaseRulesIT.java` (recommendationStatusFollowsOnlyTheAllowedTransitions); `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (transitionsTheDatabaseRefusesAreConflictsNotServerErrors) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify` passed ([05](../05-execution-report.md)) |

**Preconditions:** A recommendation in each reachable status.

**Steps:**
1. Try every status change of [04-test-design.md](../04-test-design.md) section 4.1.

**Expected result:** The 6 allowed changes succeed and write a history row; every other change is refused by the trigger (SQLSTATE 23514) and answered 409 by the API, never 500; VERIFIED needs a finished verification with a verdict.

## TC-DEC-05 Two decisions at once: one wins, the other gets ERR-09

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | state transition |
| Requirements | SC3 |
| Risks | R10 |
| Expected result from | OpenAPI 409 `DECISION_CONFLICT`; UX spec ERR-09 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/DecisionConcurrencyIT.java`; `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (staleExpectedStatusIsADecisionConflictWithWhoAndWhen); `qopt-web/src/features/decide-suggestion/ui/DecisionPanel.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed ([05](../05-execution-report.md)) |

**Preconditions:** Two tech leads see the same VERIFIED suggestion.

**Steps:**
1. Both accept at the same moment.

**Expected result:** One 200; the other 409 `DECISION_CONFLICT` with the current status, who and when; the panel shows ERR-09 "This suggestion was already accepted by ... Reload the page to see the current decision."

## TC-DEC-06 A developer sees status and history but no decision buttons

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | negative |
| Technique | decision table |
| Requirements | SC3, US7.2 |
| Risks | R04 |
| Expected result from | UX spec 3.3 (Decision panel hidden for Developer) |
| Automated by | `qopt-web/e2e/sc3-decision.spec.ts` (SC3 roles); `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/suggestion/SuggestionsApiIT.java` (onlyATechLeadDecides) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Playwright passed; Newman collection passed ([05](../05-execution-report.md)) |

**Preconditions:** Signed in as Developer.

**Steps:**
1. Open a verification result.
2. Send ACCEPT through the API.

**Expected result:** No "Accept", "Reject" or "Reopen decision"; status and history are shown; the API answers 403 `FORBIDDEN`.
