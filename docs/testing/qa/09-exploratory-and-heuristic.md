# 09. Exploratory testing, heuristic evaluation and walkthrough

The qualitative part. No usability session with participants and no SUS yet; nothing here replaces UX spec section 9.

## 1. Exploratory testing

| | |
|---|---|
| Exists | PetClinic system test 2026-11-27 ([report](../e2e-petclinic-2026-11-27/README.md)): one tester, injected defects D1 N+1, D2 missing index, D3 unindexable search; scripted path + free investigation; found E2E-1..7 incl. the only Critical |
| Missing | a charter and time box written beforehand (not written after the fact); recommendation 2 of [10](10-methods-comparison.md) |

## 2. Heuristic evaluation (Nielsen's 10 heuristics)

Setup: one evaluator, 2026-12-03, cycle-2 stack (Newman data), 1440 × 900, captured by
[`capture.mjs`](evidence/cycle-2/heuristic/capture.mjs) ([`steps.json`](evidence/cycle-2/heuristic/steps.json)).
Screens SCR-05 to SCR-09. Severity: 0 none, 1 cosmetic, 2 minor, 3 major, 4 catastrophe.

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

UX-01..07 are one evaluator's proposals, not defects (the spec states no expected behaviour). UX-06 is major: it touches the thesis claim that only verified suggestions count.

## 3. Walkthrough of SC2 ("Investigate a slow endpoint and verify a suggestion")

Steps of [`user-flows.md`](../../frontend/user-flows.md) SC2, persona: backend developer (UX spec 2.4). Times = system time of the scripted walk, not human time.

| Step | t (s) | Screen | Will the user know what to do? | Will they see the action? | Will they understand the feedback? | Issues |
|---|---|---|---|---|---|---|
| SC2.1 Open Problems, sorted by share of time | 2 | `h01` | yes: the most expensive row is first | yes | yes: share of time with a bar | UX-01 |
| SC2.2 Open the most expensive problem | 3 | `h02` | yes | yes: the row opens a pane on the right from 1280 px | yes: table, rows, query, place in code, suggestion with "Improves" from an earlier run | UX-02, UX-03 |
| SC2.3 Verify | 4-5 | `h03`, `h04` | yes: "Verify again" in the pane, form with defaults | yes | yes: V-08 under the field | UX-04, UX-05 |
| SC2.4 Follow the progress | 5 | `h05` | yes: 4 steps, "You can leave this page" | yes: "Cancel verification" | no: the queue text was wrong | DEF-26 |
| SC2.5 See the result in place | 6-37 (the job took about 30 s) | `h06` | yes: verdict first | yes: "Verify again with more runs", Accept disabled with I-08 | partly: verdict and speedup point in different directions | UX-06, UX-07 |
| SC3.4 Reject with a short reason | 38 | `h08` | yes | yes | yes: V-10 and the counter "9 / 500" | - |

Step `h07` did not open the plans section in the script; plans are covered by `e2e/plans.spec.ts`, TC-VER-13.

**Result.** SC2 completes without help; 1 defect (DEF-26, fixed), 7 findings (UX-06 major).

## 4. Limits
One evaluator who knows the code; desktop width only; one data set.
