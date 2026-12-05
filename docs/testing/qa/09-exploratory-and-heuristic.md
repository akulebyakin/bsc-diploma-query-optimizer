# 09. Exploratory testing, heuristic evaluation and walkthrough

The qualitative part of the work. No usability session with participants took place and no SUS score exists; nothing
here stands in for them (UX specification section 9 remains the plan for that test).

## 1. Exploratory testing

**What exists.** The system test on Spring PetClinic of 2026-11-27 (cycle 0,
[`../e2e-petclinic-2026-11-27/README.md`](../e2e-petclinic-2026-11-27/README.md)) was exploratory: one tester, a
real application with injected defects (D1 N+1, D2 missing index, D3 unindexable search), a scripted path through
the interface (`scripts/qa.mjs`) and free investigation of every problem, suggestion and verification. It found
E2E-1 to E2E-7 (DEF-01 to DEF-07), among them the only Critical defect of the log.

**What does not exist.** That session had no charter written before it, and its report records no start and end
times. A charter is not written after the fact here. The 2026-11-27 results are mapped onto test cases only where
the report shows them (field "Cycle 0" of the catalogue: 11 PASS, 8 FAIL). A charter-based session with a time box is
recommendation 2 of [10](10-methods-comparison.md).

## 2. Heuristic evaluation (Nielsen's 10 heuristics)

**Setup.** One evaluator (the review role), 2026-12-03, on the compose stack of cycle 2 (images
`b3d1c8e5327f-dirty`, data of the Newman run: PetClinic-shaped batches, one N+1 and two full scans, one finished
verification). Screens of SC2 and the SC3 decision captured at 1440 × 900 by
[`evidence/cycle-2/heuristic/capture.mjs`](evidence/cycle-2/heuristic/capture.mjs); the texts and times of each step
are in [`steps.json`](evidence/cycle-2/heuristic/steps.json). Screens: Problems (SCR-05), problem pane (SCR-06),
Verify (SCR-07), progress (SCR-08), result and decision (SCR-09).

**Severity scale** (Nielsen): 0 not a problem, 1 cosmetic, 2 minor, 3 major, 4 catastrophe.

| # | Heuristic | Problems | Verify | Result | Findings |
|---|---|---|---|---|---|
| H1 | Visibility of system status | good: period and project under the title, filters show their value | good: "What happens" lists the 4 steps | mixed | UX-04, UX-07 |
| H2 | Match with the real world | mixed | good | mixed | UX-01, UX-02, UX-06 |
| H3 | User control and freedom | good: filters, Esc, "Clear filters" | good: Cancel, back via breadcrumb | good: Reopen, "Verify again" | - |
| H4 | Consistency and standards | mixed | mixed | good | UX-03, UX-05 |
| H5 | Error prevention | good: role-hidden actions | good: minus button disabled at 10 | good: Accept disabled with I-08 | UX-04 |
| H6 | Recognition rather than recall | mixed: two rows with the same title | good | good: verdict first | UX-01 |
| H7 | Flexibility and efficiency | good: sort, filter in the address, keyboard (tested by `accessibility.spec.ts`) | good: scenario select | good: collapsible details | - |
| H8 | Aesthetic and minimalist design | good | good | mixed: the speedup is the boldest number of an inconclusive result | UX-06 |
| H9 | Help users recognise and recover from errors | n/a | good: V-08 under the field (`h04`) | good: V-10 with the counter (`h08`) | UX-07 |
| H10 | Help and documentation | good: "Place in code" | good: helper texts under each field | good: "What does this mean?" | - |

### Findings

| Id | Screen (evidence) | Heuristic | Severity | Finding | Suggestion |
|---|---|---|---|---|---|
| UX-01 | Problems, `h01-problems.png` | H6, H2 | 2 | Two rows read "Full scan of owners, about 20,000 rows read" with the same place in code; they are the page query and the count query. Telling them apart needs opening both. | add the statement kind or the first words of the query to the summary line |
| UX-02 | Problem pane, `h02-problem-pane.png` | H2 | 1 | "Also addresses 1 other problem: Problem 3" names the other problem by its id only. | use its title and endpoint as the link text |
| UX-03 | Pane, Verify, Result (`h02`, `h03`, `h06`) | H4 | 1 | Numbers are formatted two ways: "20,000 rows in the table" and "about 20000 rows" in the suggestion title. | format the number in the suggestion title as elsewhere |
| UX-04 | Verify, `h04-runs-out-of-range.png` | H1, H5 | 2 | With 5 runs entered, V-08 says at least 10 are needed while "What happens" already says "Run the workload 5 times without the change". | keep the last valid value in "What happens" until the field is valid |
| UX-05 | Verify, `h03-verify-form.png` | H4 | 1 | The breadcrumb says Problems › Full scan of owners › Verify while the sidebar highlights Suggestions. | highlight the section of the breadcrumb's first item |
| UX-06 | Result, `h06-result.png` | H8, H2 | 3 | The verdict is Inconclusive (baseline variation 28 %, limit 10 %), but "9.8x faster" is the most prominent number of the summary. A hurried reader can take the speedup as the result. | show the speedup with the same caution as the verdict (for example greyed, "not reliable: baseline variation 28 %") |
| UX-07 | Result, `h06-result.png` | H9, H1 | 2 | The advice "Verify again with more runs" assumes more runs reduce the variation; the coefficient of variation of the baseline does not shrink with more runs on a noisy host (this run had 30 + 30 runs). In cycle 0 more runs did help (14.0 % → 8.8 %), so the advice is right only sometimes. | name the cause ("the copy's runs varied 28 %; the host may be busy") and offer more runs as one option |
| DEF-26 | Progress, `h05-progress.png` | H1 | 2 | "Waiting for a free worker. 1 verification ahead." with no other job queued. A defect, not only a usability issue: fixed in this branch ([06](06-defect-log.md)). | - |

UX-01 to UX-07 are usability findings of one evaluator, not defects against a requirement; the UX specification does
not state the expected behaviour for any of them. They are proposals for the owner. UX-06 is rated major because it
touches the thesis's central claim (a suggestion counts only when verified).

## 3. Walkthrough of SC2 ("Investigate a slow endpoint and verify a suggestion")

Cognitive walkthrough of the steps of [`user-flows.md`](../../frontend/user-flows.md) SC2, with the persona of a
backend developer (UX spec 2.4). Times are those of the scripted walk (`steps.json`, seconds from the start); they
show how long the system took, not how long a person needs.

| Step | t (s) | Screen | Will the user know what to do? | Will they see the action? | Will they understand the feedback? | Issues |
|---|---|---|---|---|---|---|
| SC2.1 Open Problems, sorted by share of time | 2 | `h01` | yes: the most expensive row is first | yes | yes: share of time with a bar | UX-01 |
| SC2.2 Open the most expensive problem | 3 | `h02` | yes | yes: the row opens a pane on the right from 1280 px | yes: table, rows, query, place in code, suggestion with "Improves" from an earlier run | UX-02, UX-03 |
| SC2.3 Verify | 4-5 | `h03`, `h04` | yes: "Verify again" in the pane, form with defaults | yes | yes: V-08 under the field | UX-04, UX-05 |
| SC2.4 Follow the progress | 5 | `h05` | yes: 4 steps, "You can leave this page" | yes: "Cancel verification" | no: the queue text was wrong | DEF-26 |
| SC2.5 See the result in place | 6-37 (the job took about 30 s) | `h06` | yes: verdict first | yes: "Verify again with more runs", Accept disabled with I-08 | partly: verdict and speedup point in different directions | UX-06, UX-07 |
| SC3.4 Reject with a short reason | 38 | `h08` | yes | yes | yes: V-10 and the counter "9 / 500" | - |

Step `h07` (expand "Execution plans before and after") did not open the section in the script (the screenshot equals
`h06`); the plan view is covered by `e2e/plans.spec.ts` and TC-VER-13, not by this walkthrough.

**Result.** All steps of SC2 can be completed on the real stack without help. The walkthrough found one defect
(DEF-26, fixed) and seven usability findings, one rated major (UX-06).

## 4. Limits
- One evaluator, who also knows the code; findings a first-time user would have are likely missed.
- Desktop width only (1440 px); the adaptive layouts are covered by the automated adaptive suite, not here.
- One data set; a project with hundreds of problems would stress the list differently.
