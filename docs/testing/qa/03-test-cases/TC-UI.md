# TC-UI: User interface states, accessibility, layout

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-UI-01 A server error on a list is shown in place with "Try again" (ERR-11)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | error guessing |
| Requirements | SC2 |
| Risks | R11 |
| Expected result from | UX spec ERR-11, section 7 |
| Automated by | `qopt-web/e2e/errors.spec.ts` (ERR-11); `qopt-web/src/pages/problems/ProblemsPage.test.tsx` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Vitest, Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Mock API answers 500 on the problem list.

**Steps:**
1. Open Problems.
2. Press "Try again" after the server recovers.

**Expected result:** "Could not load the problems. Check your connection and try again." with "Try again"; filters kept; after retry the list is shown.

## TC-UI-02 A failed problem, suggestion or verification load shows the error and its reference (E2E-4)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | error guessing |
| Requirements | SC2 |
| Risks | R11 |
| Expected result from | manual-check-2026-11-30 E2E-4; UX spec ERR-19 |
| Automated by | `qopt-web/src/pages/verify/VerifyPage.test.tsx`; `qopt-web/src/pages/verification/VerificationPage.test.tsx` |
| Cycle 0 | FAIL (E2E-4: empty pane and Verify page with heading only) |
| Last result | PASS |
| Evidence | cycle 2: Vitest passed; retest of E2E-4 on main passed (evidence/cycle-2/retest) ([05](../05-execution-report.md)) |

**Preconditions:** Signed in; the API answers 404 or 5xx for the problem.

**Steps:**
1. Open `/projects/{id}/problems/999999`.
2. Open the Verify page of an unknown suggestion.

**Expected result:** Pane and Verify page show an error banner with "Try again"; on a 5xx the text contains `reference: XXXX-XXXX`; neither is empty.

## TC-UI-03 Main screens have no WCAG 2.2 AA violations in Light and Dark (NFR7)

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | positive |
| Technique | error guessing |
| Requirements | NFR7 |
| Risks | R13 |
| Expected result from | NFR7 (0 critical WCAG violations on 3 main screens); UX spec 12 |
| Automated by | `qopt-web/e2e/accessibility.spec.ts`; `qopt-web/e2e/adaptive/accessibility.spec.ts` |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Demo build.

**Steps:**
1. Run axe (WCAG 2.2 AA rules) on sign-in, Problems, Problem details, Verify, Verification result and Decision dialog in Light and Dark.

**Expected result:** 0 violations on every screen and scheme.

## TC-UI-04 Layout fits phone, tablet and desktop without sideways scrolling

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | NFR7 |
| Risks | R13 |
| Expected result from | ADR 0014; UX spec 3.2 |
| Automated by | `qopt-web/e2e/adaptive/layout.spec.ts`; `qopt-web/e2e/accessibility.spec.ts` (phone: sections are in the bottom tab bar ...) |
| Cycle 0 | - |
| Last result | PASS |
| Evidence | cycle 2: Playwright passed ([05](../05-execution-report.md)) |

**Preconditions:** Demo build; 11 emulated devices.

**Steps:**
1. Open the key screens on each device.

**Expected result:** No horizontal overflow; navigation per device class (bottom tab bar on phones, sidebar from tablet); targets at least 24 px.

## TC-UI-05 Texts after E2E-7: I-05 without "plan", no "the application" in the breadcrumb

| Field | Value |
|---|---|
| Priority | P4 |
| Smoke | no |
| Type | positive |
| Technique | error guessing |
| Requirements | SC1, SC2 |
| Risks | R12 |
| Expected result from | UX spec I-05; manual-check-2026-11-30 E2E-7 |
| Automated by | `qopt-api/src/test/java/io/github/akulebyakin/qopt/api/problem/service/ProblemTextsTest.java`; `qopt-web/src/pages/settings/ConnectionPage.test.tsx` |
| Cycle 0 | FAIL (E2E-7: "The query and its execution plan are shown above" with no plan; breadcrumb "the application > Project settings") |
| Last result | PASS |
| Evidence | cycle 2: Java tests in `./mvnw verify`, Vitest passed; retest of E2E-7 on main passed (evidence/cycle-2/retest) ([05](../05-execution-report.md)) |

**Preconditions:** A FULL_SCAN problem without a suggestion; a project just registered.

**Steps:**
1. Open the problem.
2. Open the connection page after registration.

**Expected result:** I-05 ends with "The query is shown above." and does not mention a plan; the breadcrumb shows the project name, never "the application".
