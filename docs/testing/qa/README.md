# Testing evidence: criterion "Qualitative or Quantitative Testing"

How the platform (Java services and libraries, the SPA `qopt-web`) was tested: plan, cases, design, three test
cycles, defects, metrics, tools and a technical report. The framing is **combined with a quantitative focus**
([01](01-test-plan.md) section 1). This folder is about testing the software; the thesis experiments Exp.1-Exp.3 that
measure the research effect are in `docs/experiments/` and are not part of it.

The automated suites themselves were documented for an earlier criterion ("Automated tests") in
[`../strategy.md`](../strategy.md) and [`../README.md`](../README.md); this folder builds on them and does not repeat
them.

## Reading order

| # | Document | What it answers |
|---|---|---|
| - | [`CRITERIA_MAPPING.md`](CRITERIA_MAPPING.md) | every criterion item → where → how to verify; what is partial or not done |
| - | [`../report/technical-report.md`](../report/technical-report.md) | the concise technical report (system, strategy, work, metrics, defects, conclusions) |
| 01 | [`01-test-plan.md`](01-test-plan.md) | framing, workflow, scope, goals, entry and exit criteria, risk table, priorities |
| 02 | [`02-traceability.md`](02-traceability.md) | requirement → cases → automated tests → cycle-2 result → defects; coverage |
| 03 | [`03-test-cases/index.md`](03-test-cases/index.md) | 60 manual test cases with preconditions, steps, expected results, priority |
| 04 | [`04-test-design.md`](04-test-design.md) | EP, BVA, decision tables, state transitions, with numbers and the tests added |
| 05 | [`05-execution-report.md`](05-execution-report.md) | cycles 0, 1, 2: environment, counts, failures, retests, exit criteria |
| 06 | [`06-defect-log.md`](06-defect-log.md) | 25 defects with severity, stage, fix and retest; leakage |
| 07 | [`07-metrics.md`](07-metrics.md), [`metrics/dashboard.md`](metrics/dashboard.md) | formulas, values, charts, interpretation, threats to validity |
| 08 | [`08-tools.md`](08-tools.md) | tools, versions, configuration; the Postman/Newman collection |
| 09 | [`09-exploratory-and-heuristic.md`](09-exploratory-and-heuristic.md) | heuristic evaluation (Nielsen) and the SC2 walkthrough |
| 10 | [`10-methods-comparison.md`](10-methods-comparison.md) | which method found which defects at what cost; recommendations |

Evidence files: [`evidence/`](evidence/) (cycle 1 and 2 logs and summaries, the UI retest with screenshots, the
heuristic screens), [`metrics/`](metrics/) (cycle data, CI history, Newman summaries, charts).

## Reproduction from a clean clone

Requirements: JDK 25 (Temurin), Docker (colima on macOS works, see below), Node.js 20.19+, Python 3.9+, `gh`
(only for the CI history), `jq`, `curl`. No secret is needed: every run generates its own.

```bash
git clone https://github.com/akulebyakin/bsc-diploma-query-optimizer.git && cd bsc-diploma-query-optimizer
git switch docs/testing-evidence          # until the pull request is merged
```

1. Java suites (unit, property, integration with Testcontainers, coverage gate, Checkstyle, SpotBugs):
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
4. Images, system test (Linux; see the note) and the API collection:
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
   python3 scripts/testing/qa-metrics.py collect --cycle 2 --java-root . \
     --jacoco qopt-coverage/target/site/jacoco-aggregate/jacoco.csv \
     --web-coverage qopt-web/coverage/coverage-summary.json --vitest files=43,tests=500,failed=0 \
     --playwright <playwright json> --newman docs/testing/qa/metrics/newman-cycle-2.json \
     --pit qopt-*/target/pit-reports/mutations.xml
   python3 scripts/testing/qa-metrics.py ci --limit 30
   python3 scripts/testing/qa-metrics.py report
   ```
   The exact arguments of the recorded cycles are in [05](05-execution-report.md) section 9.

**macOS with colima.** The system test cannot run there (DEF-25: its copy folder is not readable inside the VM); the
CI job `system` runs it on Linux, and `run-newman.sh` writes its copy on the Docker host, so step 4's collection and
step 5 work. Everything else above was run on macOS 26.6.2 with colima 0.10.3 on 2026-12-03.

**Walked from a clean clone.** On 2026-12-03 a fresh clone of the branch was checked: the commands above exist with
these arguments, the scripts' unit tests pass and the catalogue check passes ([05](05-execution-report.md) section 9).
