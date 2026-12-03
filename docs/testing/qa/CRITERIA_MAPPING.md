# Criterion mapping: "Qualitative or Quantitative Testing"

One row per item of the criterion: where it is implemented and how an expert can check it. Status: **done**,
**partial** (what is missing is named), **not done** (with the reason). Paths are relative to this folder unless they
start with the repository root. The item texts follow the criterion as given to the project (Minimum 1-10,
Maximum 1-9); the criterion sheet itself is not in the repository.

Note on the framing: the diploma application (`docs/university/diploma-application.md`, group 5) describes this
criterion as an experimental evaluation on open Java applications with injected problems against baselines. That is
the thesis evaluation (Exp.1-Exp.3, `docs/experiments/`). This package shows how the platform itself was tested
(combined, quantitative focus, [01](01-test-plan.md) section 1); the two are kept apart on purpose.

## Minimum level

| # | Item | Status | Where | How to verify |
|---|---|---|---|---|
| Min 1 | Structured testing workflow; qualitative, quantitative or combined stated | done | [01](01-test-plan.md) sections 1-2 (Mermaid workflow, cycles 0-2) | read section 1 (framing table) and 2; the cycles are in [05](05-execution-report.md) |
| Min 2 | Scope, goals, entry and exit criteria, justified by complexity and risk | done | [01](01-test-plan.md) sections 3-6 (risk table R01-R15, P×I) | exit evaluation in [05](05-execution-report.md) section 8 |
| Min 3 | Requirements broken down to tests | done | [02-traceability.md](02-traceability.md): 24 stories, NFR1-7, SC1-3 → cases → automated tests → cycle-2 result → defects | `python3 scripts/testing/qa-metrics.py report` recomputes the coverage table ([metrics/dashboard.md](metrics/dashboard.md)) |
| Min 4 | Manual test cases with preconditions, steps, expected results and priority | done | [03-test-cases/](03-test-cases/index.md): 60 cases, 8 smoke, 28 negative, 9 boundary | `python3 scripts/testing/check-test-cases.py` (exit 0); unit tests `python3 -m unittest discover -s scripts/testing -p 'test_*.py'` |
| Min 5 | Metrics: pass rate, defect density, leakage, time, coverage | done | [07-metrics.md](07-metrics.md) sections 2-4; [metrics/summary.json](metrics/summary.json) | `python3 scripts/testing/qa-metrics.py report` reproduces `summary.json` from the cycle files |
| Min 6 | UX findings | partial | [09](09-exploratory-and-heuristic.md) (heuristic evaluation, SC2 walkthrough, findings with screenshots); E2E-4, E2E-5, E2E-7 in [06](06-defect-log.md) | screenshots in [evidence/cycle-2/heuristic/](evidence/cycle-2/heuristic/). Missing: a usability test with participants (UX spec section 9 not run) |
| Min 7 | Execution report: defects, environment, retest, artifacts | done | [05-execution-report.md](05-execution-report.md), [06-defect-log.md](06-defect-log.md), [evidence/](evidence/) | retest of E2E-1..7: [evidence/cycle-2/retest/results.json](evidence/cycle-2/retest/results.json) and screenshots |
| Min 8 | One professional tool with configuration and purpose | done | Postman/Newman: [08](08-tools.md) section 2, [`../api/`](../api/README.md), `scripts/testing/api/` | `CYCLE=2 scripts/testing/api/run-newman.sh`; summary [metrics/newman-cycle-2.json](metrics/newman-cycle-2.json) |
| Min 9 | Git history plus documentation to reproduce the environment and runs | done | [README.md](README.md) "Reproduction"; commits of the pull request; `docs/testing/README.md` | follow README steps 1-6; `git log main..docs/testing-evidence` |
| Min 10 | Concise technical report | done | [`../report/technical-report.md`](../report/technical-report.md) | read it (about 10 pages) |

## Maximum level

| # | Item | Status | Where | How to verify |
|---|---|---|---|---|
| Max 1 | Risk-justified functional, non-functional, usability, exploratory and regression strategy | done | [01](01-test-plan.md) sections 3, 6, 6.1; [`../strategy.md`](../strategy.md) sections 1-5 | risk → priority → cases per priority in [metrics/dashboard.md](metrics/dashboard.md) "Risk-based prioritisation" |
| Max 2 | EP, BVA, decision tables, state transitions with proof of coverage or less redundancy | done | [04-test-design.md](04-test-design.md) (numbers per technique; 5 tests added) | run the added tests: `./mvnw -pl qopt-migrate,qopt-api -am verify -Dit.test='DatabaseRulesIT,SuggestionsApiIT,ProjectsApiIT,ProblemsApiIT'` (see [05](05-execution-report.md) section 5) |
| Max 3 | Risk-based prioritisation with measurable impact | done | [01](01-test-plan.md) section 6.1; [07](07-metrics.md) section 7; chart [metrics/risk.svg](metrics/risk.svg) | defects per priority band in `summary.json` → `riskPriorities` |
| Max 4a | Collect cycle metrics | done | `scripts/testing/qa-metrics.py collect`, [metrics/cycle-0.json](metrics/cycle-0.json), [cycle-1](metrics/cycle-1.json), [cycle-2](metrics/cycle-2.json), [ci-runs.json](metrics/ci-runs.json) | rerun `collect` with the arguments of [05](05-execution-report.md) section 9 |
| Max 4b | Visualise and interpret | done | [07](07-metrics.md) (charts with interpretation), [metrics/dashboard.md](metrics/dashboard.md), 8 SVG charts | open the SVG files in [metrics/](metrics/) |
| Max 4c | Automate and compare across cycles | done | `qa-metrics.py report` (cycles 0-2 side by side), unit tests `scripts/testing/test_qa_metrics.py`; optional weekly workflow not added (see below) | `python3 -m unittest discover -s scripts/testing -p 'test_*.py'` |
| Max 5a | Exploratory sessions with charters and timelines | partial | cycle 0 (PetClinic, 2026-11-27) is an exploratory system test with a scripted path and results, [`../e2e-petclinic-2026-11-27/`](../e2e-petclinic-2026-11-27/README.md); [09](09-exploratory-and-heuristic.md) section 1 | no session with a charter written before the session exists, and none is written after the fact; the SC2 walkthrough in [09](09-exploratory-and-heuristic.md) has a timeline from the recorded steps |
| Max 5b | Heuristic evaluation or walkthrough | done | [09](09-exploratory-and-heuristic.md) sections 2-3 (Nielsen's 10 heuristics on Problems, Verify, Result; cognitive walkthrough of SC2) | screenshots and `steps.json` in [evidence/cycle-2/heuristic/](evidence/cycle-2/heuristic/) |
| Max 5c | UX issues with evidence | done | [09](09-exploratory-and-heuristic.md) section 4; DEF-04, DEF-05, DEF-07, DEF-24 | each finding names its screenshot |
| Max 6 | Automated UI, API, load and static checks, properly structured | done | UI: Playwright with page objects (`qopt-web/e2e/`); API: MockMvc `*ApiIT` + Newman; load: k6 (`scripts/testing/load/`); static: Checkstyle, SpotBugs, ESLint, SonarQube | [05](05-execution-report.md) section 5 counts; [08](08-tools.md) |
| Max 7 | CI artifacts | done | `.github/workflows/ci.yml` uploads test, coverage and Playwright reports; CI runs of the pull request in [05](05-execution-report.md) section 3 | the artifacts of the named runs on GitHub Actions |
| Max 8 | Charts and a summary | done | [07](07-metrics.md), [metrics/dashboard.md](metrics/dashboard.md), technical report section 6 | - |
| Max 9 | Comparison of methods and recommendations | done | [10-methods-comparison.md](10-methods-comparison.md) | - |

## Penalties and how they are avoided

| Risk of a penalty | Status | Evidence |
|---|---|---|
| Fabricated results | avoided | every number is from a run of this session (commit and date in [05](05-execution-report.md)) or a cited artifact (CI run id, commit, file); unexecuted cases are NOT EXECUTED with a reason |
| Invented usability sessions or SUS scores | avoided | none reported; Min 6 and NFR7 marked partial |
| Retroactive exploratory charters | avoided | Max 5a marked partial; the 2026-11-27 run is mapped onto cases only where its report shows a result (field "Cycle 0") |
| Secrets or personal data in the repository | avoided | runners generate secrets per run; Newman summaries keep no headers or bodies; gitleaks with `.gitleaks.toml` before every push ([05](05-execution-report.md) section 9) |
| AI attribution in commits, pull request or files | avoided | `python3 scripts/ci/check_attribution.py` before the pull request; CI status `attribution` |
| Production code changed to make tests pass | avoided | only the fix of DEF-26 (`d945579`, 5 lines of the SPA plus tests); the fix of DEF-18/DEF-19 made here (`2687c38`) was superseded by the same fix on `main` (PR 258) when `main` was merged in, so it adds no production code to the diff; `git diff --stat main...HEAD` in the pull request |
| Red CI hidden | avoided | causes of the red `main` diagnosed and cited with run ids ([05](05-execution-report.md) section 3, [07](07-metrics.md) section 5) |

## Not done

| Item | Reason |
|---|---|
| Usability test with participants, SUS (NFR7, UX spec section 9) | needs participants and consent; not organised in this period |
| Exploratory session with a prepared charter | not run in this work; recommended in [10](10-methods-comparison.md) item 2 |
| Load test rerun (TC-NFR-01) | about one hour with the stress phases; the 2026-11-25 run is cited, not repeated |
| NFR1 collector overhead | needs a load test of an application with and without the collector |
| Weekly `qa-metrics.yml` workflow | optional; not added, so no CI setting was changed beyond the header comment of `ci.yml` |
| System test on macOS | DEF-25; it runs in CI on Linux |
