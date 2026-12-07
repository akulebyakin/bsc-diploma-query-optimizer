# Criterion mapping: "Qualitative or Quantitative Testing"

Declared in the criterion → where it is implemented → how to check. Status: **done**, **partial** (what is missing
is named), **not done**. Paths are relative to this folder unless they start at the repository root. The criterion
sheet itself is not in the repository; the item texts are shortened.

- State of the repository on 2026-12-07 (merge, CI, deployment): [README.md](README.md) "Status".
- The diploma application (`docs/university/diploma-application.md`, group 5) describes an experimental evaluation
  against baselines. That is the thesis evaluation (Exp.1-Exp.3, `docs/experiments/`); this package shows how the
  platform itself was tested.

## Minimum level

| # | Item | Status | Where | How to check |
|---|---|---|---|---|
| Min 1 | Structured workflow; qualitative, quantitative or combined | done | [01](01-test-plan.md) sections 1-2: combined, quantitative focus; cycles 0-2 | read; cycles in [05](05-execution-report.md) |
| Min 2 | Scope, goals, entry and exit criteria, justified by risk | done | [01](01-test-plan.md) sections 3-6 (risks R01-R15, P×I) | exit evaluation in [05](05-execution-report.md) section 8 |
| Min 3 | Requirements analysis as the basis | done | [02](02-traceability.md): 24 stories, NFR1-7, SC1-3 → cases → automated tests → result → defects | `python3 scripts/testing/qa-metrics.py report` recomputes the coverage table |
| Min 4 | Manual cases: preconditions, steps, expected results, priority | done | [03-test-cases/](03-test-cases/index.md): 60 cases (8 smoke, 28 negative, 9 boundary), P1-P4 | `python3 scripts/testing/check-test-cases.py` exits 0 |
| Min 5 | Metrics: pass rate, density, leakage, time, coverage | done | [07](07-metrics.md) sections 2-4; [metrics/summary.json](metrics/summary.json) | `qa-metrics.py report` reproduces `summary.json` |
| Min 6 | Findings on usability and UX | partial | [09](09-exploratory-and-heuristic.md): 7 findings with screenshots; E2E-4, E2E-5, E2E-7 in [06](06-defect-log.md) | [evidence/cycle-2/heuristic/](evidence/cycle-2/heuristic/). Missing: a usability test with participants |
| Min 7 | Execution report: defects, environment, retest, artifacts | done | [05](05-execution-report.md), [06](06-defect-log.md), [evidence/](evidence/) | [retest/results.json](evidence/cycle-2/retest/results.json) and screenshots |
| Min 8 | Professional tool, configured and justified | done | Postman/Newman: [08](08-tools.md) section 2, [`../api/`](../api/README.md), `scripts/testing/api/` | `CYCLE=2 scripts/testing/api/run-newman.sh`; [metrics/newman-cycle-2.json](metrics/newman-cycle-2.json) |
| Min 9 | Git history and documentation to reproduce | done | [README.md](README.md) "Reproduction"; PR 260 (18 commits, merged 2026-12-05) | README steps 1-6; `git log --oneline --no-merges a974747^1..a974747^2` |
| Min 10 | Concise technical report | done | [`../report/technical-report.md`](../report/technical-report.md) | read |

## Maximum level

| # | Item | Status | Where | How to check |
|---|---|---|---|---|
| Max 1 | Strategy: functional, non-functional, usability, exploratory, regression; risk-justified | done | [01](01-test-plan.md) sections 3, 6, 6.1; [`../strategy.md`](../strategy.md) | [metrics/dashboard.md](metrics/dashboard.md) "Risk-based prioritisation" |
| Max 2 | EP, BVA, decision tables, state transitions; effect on coverage or redundancy | done | [04](04-test-design.md): numbers per technique, tests added. No cause-effect graph | the added tests, [05](05-execution-report.md) section 5 |
| Max 3 | Risk-based prioritisation with measurable impact | done | [01](01-test-plan.md) section 6.1; [07](07-metrics.md) section 7; [metrics/risk.svg](metrics/risk.svg) | `riskPriorities` in `summary.json` |
| Max 4a | Collect, visualise, interpret metrics | done | [07](07-metrics.md), [metrics/dashboard.md](metrics/dashboard.md), 8 SVG charts | open [metrics/](metrics/) |
| Max 4b | Automated collection | done | `scripts/testing/qa-metrics.py collect`, `ci`, `report`; run by hand, not by a workflow | `python3 -m unittest discover -s scripts/testing -p 'test_*.py'` |
| Max 4c | Comparison between cycles | done | cycles 0-2 side by side in [07](07-metrics.md) section 3 and [05](05-execution-report.md) | [metrics/cycle-0.json](metrics/cycle-0.json), [1](metrics/cycle-1.json), [2](metrics/cycle-2.json) |
| Max 5a | Exploratory sessions with charters and timelines | partial | cycle 0: exploratory system test with a scripted path, [`../e2e-petclinic-2026-11-27/`](../e2e-petclinic-2026-11-27/README.md); [09](09-exploratory-and-heuristic.md) section 1 | no charter was written before a session, and none is written after the fact |
| Max 5b | Heuristic evaluation or cognitive walkthrough | done | [09](09-exploratory-and-heuristic.md) sections 2-3: Nielsen's 10 heuristics; walkthrough of SC2 | `steps.json` in [evidence/cycle-2/heuristic/](evidence/cycle-2/heuristic/) |
| Max 5c | UX issues with evidence | done | [09](09-exploratory-and-heuristic.md) "Findings"; DEF-04, DEF-05, DEF-07, DEF-24 | each finding names its screenshot |
| Max 6 | Automated UI, API, load, static checks, structured | done | UI: Playwright with page objects (`qopt-web/e2e/pages/`); API: `*ApiIT`, Newman; load: k6 (`scripts/testing/load/`); static: Checkstyle, SpotBugs, ESLint, SonarQube | [08](08-tools.md); counts in [05](05-execution-report.md) section 5 |
| Max 7 | CI runs the tests and keeps logs and reports | done | `.github/workflows/ci.yml`: test, coverage, Playwright, PIT, scan and system-test artifacts | runs 47728993333 and 47734741738 on `main` (green, 2026-12-07) |
| Max 8 | Charts and a consolidated summary | done | [metrics/dashboard.md](metrics/dashboard.md); technical report section 6 | open them |
| Max 9 | Comparison of methods, recommendations | done | [10](10-methods-comparison.md) | read |

## Penalty categories

| Category | How it is addressed | Evidence |
|---|---|---|
| Test design | every case has all fields; a validator checks them | `check-test-cases.py`, [03](03-test-cases/index.md) |
| Documentation | execution report, coverage and results per cycle | [05](05-execution-report.md), [metrics/coverage.svg](metrics/coverage.svg) |
| Functional logic | expected results come from the OpenAPI contract, the UX message catalogue or an ADR | [02](02-traceability.md) |
| Tools and methodology | versions and configuration recorded | [08](08-tools.md) |
| Analysis quality | interpretation and threats to validity per metric; conclusions | [07](07-metrics.md), [10](10-methods-comparison.md) |
| Completeness | 10 of 34 requirements have no case; each has a reason | [07](07-metrics.md) section 8 |
| Automation code quality | page objects, generated collection, unit-tested scripts | `qopt-web/e2e/pages/`, `scripts/testing/` |
| Evidence | logs, screenshots, CI run ids, commits; unexecuted cases are NOT EXECUTED with a reason | [evidence/](evidence/) |

## Not done

| Item | Reason |
|---|---|
| Usability test with participants, SUS (NFR7) | needs participants and consent; not organised |
| Exploratory session with a prepared charter | not run; recommended in [10](10-methods-comparison.md) |
| Load test rerun (TC-NFR-01) | the 2026-11-25 run is cited, not repeated |
| NFR1 collector overhead | not measured |
| Scheduled metrics workflow | not added; the script is run by hand |
| System test on macOS | DEF-25; it runs in CI on Linux |
| Tests against the deployed platform | the cycles ran on a local compose stack before the deployment of 2026-12-07 |
