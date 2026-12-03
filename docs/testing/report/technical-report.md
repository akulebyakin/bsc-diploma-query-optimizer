# Testing of the Query Optimizer Platform: technical report

Andrei Kulebiakin, European Humanities University, bachelor project. Criterion: "Qualitative or Quantitative
Testing". Date of the runs: 2026-12-03. Repository branch `docs/testing-evidence`.

## 1. Purpose and framing
This report describes how the software of the diploma project was tested: what was tested, how, with what result,
and what the numbers say about the quality of the platform and of its tests. It does not evaluate the research
question of the thesis (Exp.1-Exp.3 measure that).

The approach is **combined, with a quantitative focus**: automated suites, an API collection and metrics carry the
conclusions; an exploratory system test, a heuristic evaluation and a walkthrough explain what the numbers cannot.
Every number comes from a run of 2026-12-03 on one machine, or from a cited artifact (CI run id, commit, file).
Details are in `docs/testing/qa/` (01-10); this report links to them.

## 2. System under test
The platform detects inefficient SQL in Java applications and verifies each suggested fix by replaying the recorded
workload on an isolated copy of the database, with a statistical verdict.

| Part | Technology | Role |
|---|---|---|
| Collector (`qopt-collector-core`, Spring Boot 3 and 4 starters) | Java 17 | wraps the application's `DataSource`, masks values, sends batches |
| `qopt-ingest` | Spring Boot 4, Java 25 | accepts batches with a project key |
| `qopt-worker` | Spring Boot 4, Java 25 | analysis (N+1, full scans), suggestions, verification jobs |
| `qopt-api` | Spring Boot 4, JPA | JSON API of 29 operations behind Keycloak (backend for frontend) |
| `qopt-replay`, `qopt-verdict` | Java 17 libraries | replay on a PostgreSQL copy; verdict from the 95 % interval (ADR 0006) |
| `qopt-web` | React SPA | the user interface (scenarios SC1-SC3) |
| Infrastructure | PostgreSQL 18, Kafka, Redis, Keycloak, Docker Compose | one database, a role per service |

Size: 30,782 non-blank lines of production code (Java 22,663, SPA 8,119). Requirements: 24 user stories (12 Must),
NFR1-NFR7, scenarios SC1-SC3.

## 3. Strategy
**Risk analysis.** Fifteen risks were scored by probability and impact (1-5); the score sets the priority P1-P4 and
the depth of testing ([01](../qa/01-test-plan.md) section 6). The top risks: shared JSON between worker and API
(R01, score 20), replay of Hibernate statement shapes (R02, 16), the verdict rule, access control, privacy and the
collector's fail-open behaviour (R03-R06, impact 5).

**Levels and types.** Unit and property tests (JUnit 6, jqwik), component tests (Vitest, MSW), integration tests on
PostgreSQL 18 (Testcontainers), contract tests against `openapi.yaml`, end-to-end tests (Playwright with page
objects), accessibility (axe) and visual tests on 11 emulated devices, a system test on the compose stack, an API
collection (Postman/Newman), load tests (k6), mutation tests (PIT), static analysis and scans (Checkstyle, SpotBugs,
SonarQube, Trivy, Dependency-Check, gitleaks). Functional, non-functional (performance, security, accessibility),
usability (heuristic evaluation), exploratory (PetClinic) and regression (every suite on every merge) are covered;
the CI workflow runs them all (ADR 0013).

**Entry and exit criteria.** Five entry criteria (commit recorded, build passes, Docker and versions, cases
validated, red CI diagnosed) and six exit criteria (P1 and smoke cases passed, 0 failed automated tests, coverage
gates, no open Critical/Major defect in a Must story, every cycle-0 defect retested, every Must story and NFR
traced).

**Workflow.** Requirements and risks → test design → cases and automated tests → cycle 1 on `main` → defects → fixes
→ cycle 2 and retests → report. Cycle 0 is the recorded PetClinic system test of 2026-11-27.

## 4. Work done
1. **Step 0, the red `main`.** The last green run was 46486622580 (2026-11-30); the last red, 47006614567. Its causes,
   read from the job logs: three SonarQube bugs in the assistant code, 14 outdated visual references, HIGH CVEs in
   the base images, and an empty NVD key. The first two were fixed in separate commits (the Sonar findings were fixed on `main` at the same time by PR 258, whose version the merge kept); the environment causes were
   recorded for the owner (section 7).
2. **Test case catalogue.** 60 cases in 10 areas, each with preconditions, steps, an expected result taken from the
   OpenAPI contract, the UX message catalogue or an ADR, a priority, the automated test that runs it and its results
   (8 smoke, 28 negative, 9 boundary). A validator with unit tests checks fields, ids, requirement ids, that every
   named test exists, and the catalogue size. Checking the expected results against the system corrected two of my
   own expectations (`startVerification` answers 201, not 202; a suggestion exposes `change` and `diff`).
3. **Traceability.** 34 requirements → cases → automated tests → cycle-2 result → defects.
4. **Test design** ([04](../qa/04-test-design.md)). EP and BVA for runs per variant, the N+1 threshold, the verdict
   rule, the reject reason, the project name and paging; decision tables for the role matrix (70 rules instead of
   160 combinations) and the start of a verification (7 rules cover 64 combinations); state transitions of the
   suggestion and the verification job. The design found untested valid boundaries and 6 untested status changes;
   17 test inputs were added (status pairs covered: 6 → 12 of 12).
5. **API collection.** Postman collection of 58 requests in 9 folders, generated from reviewable code, run by Newman
   on the real compose stack with a client-credentials token; secrets are generated per run and never stored.
6. **Cycles 1 and 2**, the retest of the seven cycle-0 defects, PIT, Trivy, a heuristic evaluation and an SC2
   walkthrough on the compose stack.
7. **Metrics** collected and charted by a script (standard-library Python, unit-tested): pass rate, defect density,
   leakage, time, coverage, mutation score, CI history, risk effect.

## 5. Tools
Postman/Newman 6.2.1 (API test), JUnit 6.0.3, jqwik 1.9.3, Testcontainers 2.0.5, JaCoCo 0.8.14, PIT 1.30.2, Vitest
3.2.7, Playwright 1.65.1 with axe-core, k6 1.0.0, SonarQube, Checkstyle 12.3.1, SpotBugs 4.9.8, Trivy 0.76.1,
Dependency-Check 13.0.0, gitleaks 8.30.1, GitHub Actions. Purpose, configuration and reasons:
[08](../qa/08-tools.md).

## 6. Results and metrics

| | Cycle 0 (PetClinic, recorded) | Cycle 1 (`main`) | Cycle 2 (after fixes) |
|---|---|---|---|
| Checks executed | 19 (mapped cases) | 2,605 | 2,677 |
| Failed | 8 | 1 (system test on this host, environment) | 1 (Trivy, environment) |
| Java unit / integration | - | 996 / 671 | 997 / 687 |
| SPA component / end-to-end | - | 500 / 202 | 501 / 202 |
| API collection assertions | - | 232 | 232 |
| Line coverage Java / SPA | - | 95.3 % / 98.4 % | 95.3 % / 98.4 % |

![Tests per level](../qa/metrics/pyramid.svg)

*Figure 1. Executed tests per level in cycle 2. The base of fast tests is large; the API collection and end-to-end
tests sit on top, as a pyramid should.*

![Cycles](../qa/metrics/cycles.svg)

*Figure 2. Executed and failed checks per cycle. No product test failed in cycles 1 and 2.*

**Mutation testing (cycle 2).** 1,230 mutations in the core modules, 1,196 killed: `qopt-verdict` 99.0 %,
`qopt-replay` 97.7 %, `qopt-worker` 95.4 %. Line coverage alone would not have shown the earlier weakness of the
replay tests (88.6 % lines, 56 % mutation score before PR #140).

![Coverage](../qa/metrics/coverage.svg)

*Figure 3. Line coverage per module in cycles 1 and 2; every module is above the 80 % gate. The added tests check
boundaries of code that already ran, so coverage does not move: coverage is not test strength.*

**Requirements coverage.** All 12 Must stories have cases, automated tests and all cases passed in cycle 2; of all 34
requirements, 24 have cases and 27 automated tests. The 10 without a case are not built, off by default, Could or
Won't, and NFR1 (collector overhead, not measured).

**Load (cited).** At 20 virtual users, API reads had p95 34.2 ms and ingest 71.0 ms with no failed request (run of
2026-11-25); not rerun in this work.

## 7. Defects and retest
26 defects: 17 product, 4 test, 4 environment, 1 documentation; 1 Critical, 9 Major, 15 Minor, 1 Trivial; 22 closed.

| Found in this work | Severity | Status |
|---|---|---|
| DEF-18 assistant rewrite check: `StackOverflowError` for a literal within the allowed length (SonarQube, reproduced by a new test) | Minor | fixed (2687c38; on `main` by PR 258) |
| DEF-19 nullable id unboxed (SonarQube) | Trivial | fixed (2687c38; on `main` by PR 258) |
| DEF-20 outdated visual references (14 failures, nightly) | Minor (test) | fixed (3975617) |
| DEF-21 HIGH CVEs with a fix in all images | Major (environment) | open: base image update |
| DEF-22 empty `NVD_API_KEY` | Major (environment) | open: repository secret |
| DEF-24 UX specification shows cancelling a running job, which the system forbids | Minor (documentation) | open: writing role |
| DEF-25 the system test cannot run on macOS with colima (copy folder not readable in the VM) | Minor (environment) | open; CI runs it |
| DEF-26 progress page says "1 verification ahead" for the next job (contract: position 1 = next) | Minor | fixed (d945579) |

**Retest of E2E-1..7** on the compose stack of `main`: 7 of 7 passed (Newman for the API, a Playwright script with 10
UI checks and screenshots, automated tests for E2E-2).

![Defects](../qa/metrics/defects.svg)

*Figure 4. Defects by severity and by the stage that found them. The only Critical defect and 2 of the Major product
defects were found by the manual system test, after every automated suite had passed.*

| Metric | Value |
|---|---|
| Defect density | 0.55 product defects per 1,000 lines |
| Leakage past the pre-merge suite | 58.8 % (10 of 17 product defects found after merge) |
| Catalogue: executed / passed | 96.7 % / 98.3 % (57 PASS, 1 FAIL, 2 NOT EXECUTED) |

![Risk against defects](../qa/metrics/risk.svg)

*Figure 5. Risk score against defects found. P1 and P2 risks got 82 % of the cases and hold 20 of 26 defects; the P1
areas, tested first and most, showed no new defect in this work; new defects appeared in P2-P4 areas.*

![CI trend](../qa/metrics/ci-trend.svg)

*Figure 6. The 28 latest completed runs of `ci` on `main`. Red runs were mostly caused by the environment, test
references and scan configuration (hand-classified from the logs); none of the classified ones by a product defect
alone. With this branch merged, the remaining red causes are DEF-21 and DEF-22, outside the code.*

## 8. Qualitative findings
A heuristic evaluation (Nielsen's 10 heuristics) of the Problems, Verify and Result screens and a cognitive
walkthrough of SC2 on the compose stack ([09](../qa/09-exploratory-and-heuristic.md)) found DEF-26 and seven
usability findings. The most important (UX-06, rated major): with a noisy baseline the verdict is Inconclusive, yet
"9.8x faster" is the most prominent number on the page; a hurried reader may act on an unverified speedup, which is
exactly what the platform exists to prevent. Others: two problems with identical titles (page and count query),
an explanation that echoes an invalid input, and advice ("more runs") that does not address a noisy host.

No usability test with participants and no SUS score exist; the heuristic evaluation is one evaluator's judgement.

## 9. Comparison of methods
| Method | Defects found | Strength | Limit |
|---|---|---|---|
| Exploratory system test | 7, incl. the only Critical | finds defects between components | one day, not repeatable without scripts |
| Static analysis | 5 product (2 Major) | cheap, keeps finding real defects | patterns only; needs a server |
| Unit, component, contract tests | 3 product, 3 test defects | fast, precise | share the code's assumptions |
| Mutation testing | 0 product; raised test strength | shows weak tests coverage hides | equivalent mutants |
| API collection on the stack | 0 new; confirmed 3 cross-service fixes | about 20 s once the stack runs | one data set |
| Scans | 2 Major (CVEs) | detects external risk | red without a code change |
| Heuristic walkthrough, test design | 1 product, 1 documentation, 7 usability | cheap, finds inconsistencies | one evaluator |

Recommendations ([10](../qa/10-methods-comparison.md)): run the Newman collection in the CI `system` job; keep one
chartered exploratory session per release; run PIT on pull requests of the core modules; remake visual references in
the change that alters a screen; separate environment failures from product failures in CI (NVD key, base image
updates); align the UX specification with the system; make the system test run on macOS; run the planned usability
test with participants before claiming NFR7.

## 10. Limitations
One machine and one run per cycle; the system test ran only in CI; the PetClinic scenario and the load test were not
rerun; the catalogue's results come mostly from the automated tests it names; the defect set is small (one defect
moves a percentage by 4-6 points); risk scores are judgements made after cycle 0; CI causes are hand-classified for
13 runs.

## 11. Conclusions
1. The platform passes its own tests on `main` and after the fixes: 0 product test failures in 2,600+ checks per
   cycle, 95 % Java and 98 % SPA line coverage, mutation scores of 95-99 % in the core.
2. The seven defects of the PetClinic test are fixed and stay fixed (7 of 7 retests passed on `main`).
3. The weak spot of the test process is between components: 59 % of the product defects were found after merge,
   among them all three Critical or Major defects of cycle 0. The answer is cross-component tests on the real stack
   (now: `WorkerWrittenNPlusOneIT`, the Newman collection) and a regular chartered exploratory session.
4. `main` is red for reasons that are mostly outside the code; this branch removes the code and test causes, and
   names the two environment causes the owner must fix.
5. The most important usability finding (UX-06) touches the central claim of the thesis and should be addressed
   before the usability test.
