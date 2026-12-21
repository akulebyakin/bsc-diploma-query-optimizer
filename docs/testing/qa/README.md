# Testing evidence: criterion "Qualitative or Quantitative Testing"

How the platform was tested: combined, with a quantitative focus ([01](01-test-plan.md) section 1). Exp.1-3 (the
research effect) are in `docs/experiments/`, not here.

| Read | For |
|---|---|
| [`../report/technical-report.md`](../report/technical-report.md) | the short report |
| [`CRITERIA_MAPPING.md`](CRITERIA_MAPPING.md) | full mapping with penalties |
| [`../strategy.md`](../strategy.md), [`../README.md`](../README.md) | automated suites, commands |

## Status on 2026-12-07
| Fact | Evidence |
|---|---|
| Cycles 1-2 ran 2026-12-03 ("this branch" in 01-10 = `docs/testing-evidence`) | [05](05-execution-report.md) |
| Merged to `main` | PR 260, 2026-12-05, `a974747` |
| `ci` on `main` green on push | runs 47728993333, 47734741738 (2026-12-07) |
| Nightly 47639759288 (2026-12-06) | Trivy, PIT passed; Sonar gate (fixed by PR 263) and Dependency-Check failed |
| DEF-22 `NVD_API_KEY` set 2026-12-07 | nightly 47814542451: Dependency-Check runs and fails on CVSS ≥ 7.0, not triaged |
| Deployed at <https://qopt.kulebiakin.com> | no cycle ran against it |
| Not done | usability test with participants (no SUS); chartered exploratory session; load rerun; NFR1 |

## Criterion item → where → how to check

| Item | Where | How to check |
|---|---|---|
| Min 1 workflow, framing | [01](01-test-plan.md) sections 1-2 | read; cycles in [05](05-execution-report.md) |
| Min 2 scope, goals, entry and exit criteria | [01](01-test-plan.md) sections 3-6 | exit evaluation, [05](05-execution-report.md) section 8 |
| Min 3 requirements analysis | [02](02-traceability.md): 34 requirements | `python3 scripts/testing/qa-metrics.py report` |
| Min 4 manual test cases | [03](03-test-cases/index.md): 60 cases | `python3 scripts/testing/check-test-cases.py` |
| Min 5 metrics | [07](07-metrics.md), [`metrics/summary.json`](metrics/summary.json) | `qa-metrics.py report` |
| Min 6 UX findings (**partial**: no participants) | [09](09-exploratory-and-heuristic.md) | screenshots in [`evidence/cycle-2/heuristic/`](evidence/cycle-2/heuristic/) |
| Min 7 execution report, defects, retest | [05](05-execution-report.md), [06](06-defect-log.md) | [`retest/results.json`](evidence/cycle-2/retest/results.json) |
| Min 8 professional tool | Postman/Newman: [08](08-tools.md), [`../api/`](../api/README.md) | `CYCLE=2 scripts/testing/api/run-newman.sh` |
| Min 9 repository, reproduction | this file; PR 260 | steps 1-6 below |
| Min 10 technical report | [`../report/technical-report.md`](../report/technical-report.md) | read |
| Max 1 risk-justified strategy | [01](01-test-plan.md) sections 3, 6; [`../strategy.md`](../strategy.md) | [`metrics/dashboard.md`](metrics/dashboard.md) |
| Max 2 EP, BVA, decision tables, state transitions | [04](04-test-design.md) | tests named in [05](05-execution-report.md) section 5 |
| Max 3 risk-based prioritisation | [01](01-test-plan.md) section 6.1; [07](07-metrics.md) section 7 | `riskPriorities` in `summary.json` |
| Max 4 metrics collected, charted, automated, compared over cycles | `scripts/testing/qa-metrics.py`; [07](07-metrics.md) | `python3 -m unittest discover -s scripts/testing -p 'test_*.py'` |
| Max 5a exploratory sessions with charters (**partial**: no charter) | [09](09-exploratory-and-heuristic.md) section 1 | [`../e2e-petclinic-2026-11-27/`](../e2e-petclinic-2026-11-27/README.md) |
| Max 5b-c heuristic evaluation, walkthrough, evidence | [09](09-exploratory-and-heuristic.md) sections 2-3 | each finding names its screenshot |
| Max 6 automated UI, API, load, static checks | `qopt-web/e2e/` (page objects), `*ApiIT`, Newman, k6 | [08](08-tools.md) |
| Max 7 CI runs tests and keeps artifacts | `.github/workflows/ci.yml` | artifacts of the runs named above |
| Max 8 charts, dashboard | [`metrics/dashboard.md`](metrics/dashboard.md), 8 SVG charts | open [`metrics/`](metrics/) |
| Max 9 comparison of methods | [10](10-methods-comparison.md) | read |

## Results at a glance (cycle 2, 2026-12-03)
| Checks | Failed | Manual cases | Defects |
|---|---|---|---|
| 2,677 | 1 (Trivy, environment) | 57 PASS, 1 FAIL, 2 not executed | 26, 22 closed |

![Executed and failed checks per cycle](metrics/cycles.svg)

![Defects by severity and stage](metrics/defects.svg)

![Retest of E2E-1](evidence/cycle-2/retest/e2e-1-n-plus-one-problem.png)

*Retest of E2E-1, the only Critical defect: the N+1 problem now shows its suggestion.*

## Reproduction from a clean clone

Requirements: JDK 25, Docker, Node.js 20.19+, Python 3.9+, `jq`, `curl`. No secret needed.

```bash
git clone https://github.com/akulebyakin/bsc-diploma-query-optimizer.git && cd bsc-diploma-query-optimizer
```

1. Java suites (unit, property, integration, coverage gate, Checkstyle, SpotBugs):
   ```bash
   ./mvnw -B -ntp verify
   ```
   With colima: `export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`.
2. SPA suites:
   ```bash
   cd qopt-web && npm ci && npx playwright install chromium
   npm run verify && npm run test:coverage
   npm run build:demo && npm run test:e2e
   cd ..
   ```
3. Mutation testing of the core logic (about 4 minutes):
   ```bash
   ./mvnw -B -ntp -pl qopt-verdict,qopt-replay,qopt-worker -am test-compile org.pitest:pitest-maven:mutationCoverage
   ```
4. Images, system test (Linux only, DEF-25) and the API collection:
   ```bash
   scripts/docker/build-images.sh
   scripts/system/system-test.sh
   CYCLE=2 scripts/testing/api/run-newman.sh
   ```
5. UI retest of E2E-1, E2E-4 to E2E-7 on a stack left running by the collection:
   ```bash
   KEEP=1 CYCLE=2 scripts/testing/api/run-newman.sh     # prints the env file of the stack
   node docs/testing/qa/evidence/cycle-2/retest/retest-ui.mjs <env file>
   ```
6. Catalogue, metrics, charts and the dashboard:
   ```bash
   python3 -m unittest discover -s scripts/testing -p 'test_*.py'
   python3 scripts/testing/check-test-cases.py --write-index
   python3 scripts/testing/qa-metrics.py report
   ```
   The `collect` arguments of the recorded cycles are in [05](05-execution-report.md) section 9.

Run on macOS 26.6.2 + colima 0.10.3 on 2026-12-03; the system test runs in CI job `system`.
