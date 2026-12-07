# Testing of the Query Optimizer Platform: technical report

Andrei Kulebiakin, European Humanities University, bachelor project. Criterion: "Qualitative or Quantitative
Testing".

| | |
|---|---|
| Test runs | 2026-12-03, one machine, branch `docs/testing-evidence` |
| Merged to `main` | PR 260, 2026-12-05 |
| Status statements | checked on 2026-12-07 (section 7 and conclusion 4) |
| Criterion item → where → how to check | [`../qa/CRITERIA_MAPPING.md`](../qa/CRITERIA_MAPPING.md) |
| Details and reproduction | [`../qa/README.md`](../qa/README.md), documents 01-10 |

## 1. Purpose and framing
The report describes how the software of the diploma project was tested and what the numbers say about the platform
and its tests. It does not evaluate the research question of the thesis (Exp.1-Exp.3 measure that).

The approach is **combined, with a quantitative focus**: automated suites, an API collection and metrics carry the
conclusions; an exploratory system test, a heuristic evaluation and a walkthrough explain what the numbers cannot.
Every number comes from a run of 2026-12-03 or from a cited artifact (CI run id, commit, file).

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

Size on 2026-12-03: 30,782 non-blank lines of production code (Java 22,663, SPA 8,119). Requirements: 24 user stories
(12 Must), NFR1-NFR7, scenarios SC1-SC3.

## 3. Strategy
- **Risk analysis.** Fifteen risks scored by probability and impact (1-5); the score sets the priority P1-P4 and the
  depth of testing ([01](../qa/01-test-plan.md) section 6). Top risks: shared JSON between worker and API (R01, score
  20), replay of Hibernate statement shapes (R02, 16), the verdict rule, access control, privacy and the collector's
  fail-open behaviour (R03-R06, impact 5).
- **Workflow.** Requirements and risks → test design → cases and automated tests → cycle 1 on `main` → defects →
  fixes → cycle 2 and retests → report. Cycle 0 is the recorded PetClinic system test of 2026-11-27.
- **Entry and exit criteria.** Five entry and six exit criteria ([01](../qa/01-test-plan.md) section 5); their
  evaluation is in [05](../qa/05-execution-report.md) section 8.

| Type | How it is covered |
|---|---|
| Functional | unit and property tests (JUnit 6, jqwik), component tests (Vitest, MSW), integration tests on PostgreSQL 18 (Testcontainers), contract tests against `openapi.yaml`, Playwright end-to-end tests with page objects, system test on the compose stack, API collection (Postman/Newman) |
| Non-functional | load (k6), accessibility (axe), visual tests on 11 emulated devices, static analysis and scans (Checkstyle, SpotBugs, SonarQube, Trivy, Dependency-Check, gitleaks), mutation tests (PIT) |
| Usability | heuristic evaluation and a cognitive walkthrough; no test with participants |
| Exploratory | PetClinic system test (cycle 0); no chartered session |
| Regression | the suites run in CI on every merge (ADR 0013) |

## 4. Work done
1. **Diagnosis of the red `main` (2026-12-03).** Causes read from the job logs of run 47006614567: three SonarQube
   bugs in the assistant code, 14 outdated visual references, HIGH CVEs in the base images, an empty NVD key. The
   first two were fixed (the Sonar findings also on `main` by PR 258); the other two were recorded for the owner.
2. **Test case catalogue.** 60 cases in 10 areas (8 smoke, 28 negative, 9 boundary), each with preconditions, steps,
   an expected result from the OpenAPI contract, the UX message catalogue or an ADR, a priority and the automated
   test that runs it. A unit-tested validator checks fields, ids and that every named test exists.
3. **Traceability.** 34 requirements → cases → automated tests → cycle-2 result → defects.
4. **Test design** ([04](../qa/04-test-design.md)). EP and BVA for six inputs; decision tables for the role matrix
   (70 rules instead of 160 combinations) and the start of a verification (7 rules cover 64 combinations); state
   transitions of the suggestion and the verification job. The design found untested valid boundaries and 6 untested
   status changes; 17 test inputs were added (status pairs covered: 6 → 12 of 12).
5. **API collection.** 58 Postman requests in 9 folders, generated from reviewable code, run by Newman on the real
   compose stack; secrets are generated per run and never stored.
6. **Cycles 1 and 2**, the retest of the seven cycle-0 defects, PIT, Trivy, a heuristic evaluation and an SC2
   walkthrough.
7. **Metrics** collected and charted by a unit-tested script (standard-library Python).

## 5. Tools
Postman/Newman 6.2.1, JUnit 6.0.3, jqwik 1.9.3, Testcontainers 2.0.5, JaCoCo 0.8.14, PIT 1.30.2, Vitest 3.2.7,
Playwright 1.65.1 with axe-core, k6 1.0.0, SonarQube, Checkstyle 12.3.1, SpotBugs 4.9.8, Trivy 0.76.1,
Dependency-Check 13.0.0, gitleaks 8.30.1, GitHub Actions. Purpose and configuration: [08](../qa/08-tools.md).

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

*Figure 1. Executed tests per level in cycle 2: a large base of fast tests, the API collection and end-to-end tests
on top.*

![Cycles](../qa/metrics/cycles.svg)

*Figure 2. Executed and failed checks per cycle. No product test failed in cycles 1 and 2.*

**Mutation testing (cycle 2).** 1,230 mutations in the core modules, 1,196 killed: `qopt-verdict` 99.0 %,
`qopt-replay` 97.7 %, `qopt-worker` 95.4 %.

![Coverage](../qa/metrics/coverage.svg)

*Figure 3. Line coverage per module in cycles 1 and 2; every module is above the 80 % gate. The added tests check
boundaries of code that already ran, so coverage does not move: coverage is not test strength.*

**Requirements coverage.** All 12 Must stories have cases and automated tests, and all their cases passed in cycle
2. Of all 34 requirements, 24 have cases and 27 automated tests. The 10 without a case are not built, off by default,
Could or Won't, and NFR1 (collector overhead, not measured).

**Load (cited, not rerun).** At 20 virtual users, API reads had p95 34.2 ms and ingest 71.0 ms with no failed request
(run of 2026-11-25).

## 7. Defects and retest
26 defects: 17 product, 4 test, 4 environment, 1 documentation; 1 Critical, 9 Major, 15 Minor, 1 Trivial; 22 closed
in cycle 2.

| Found in this work | Severity | Status in cycle 2 | Checked on 2026-12-07 |
|---|---|---|---|
| DEF-18 assistant rewrite check: `StackOverflowError` for a literal within the allowed length (SonarQube, reproduced by a new test) | Minor | fixed (PR 258) | - |
| DEF-19 nullable id unboxed (SonarQube) | Trivial | fixed (PR 258) | - |
| DEF-20 outdated visual references (14 failures, nightly) | Minor (test) | fixed (3975617) | - |
| DEF-21 HIGH CVEs with a fix in all images | Major (environment) | open | images patched by PR 261; `image-scan` passed in nightly run 47639759288 |
| DEF-22 empty `NVD_API_KEY` | Major (environment) | open | secret set; Dependency-Check has not run since, not verified |
| DEF-24 UX specification shows cancelling a running job, which the system forbids | Minor (documentation) | open | still open |
| DEF-25 the system test cannot run on macOS with colima | Minor (environment) | open; CI runs it | still open |
| DEF-26 progress page says "1 verification ahead" for the next job (contract: position 1 = next) | Minor | fixed (d945579) | - |

**Retest of E2E-1..7** on the compose stack: 7 of 7 passed (Newman for the API, a Playwright script with 10 UI checks
and screenshots, automated tests for E2E-2).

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
areas, tested first and most, showed no new defect in this work.*

![CI trend](../qa/metrics/ci-trend.svg)

*Figure 6. The 28 latest completed runs of `ci` on `main` as of 2026-12-03. Red runs were mostly caused by the
environment, test references and scan configuration (hand-classified from the logs for 13 runs). Later runs are not
in the chart: `main` is green on push since 2026-12-07 (runs 47728993333, 47734741738).*

## 8. Qualitative findings
A heuristic evaluation (Nielsen's 10 heuristics) of the Problems, Verify and Result screens and a cognitive
walkthrough of SC2 ([09](../qa/09-exploratory-and-heuristic.md)) found DEF-26 and seven usability findings.

![Result page with an Inconclusive verdict](../qa/evidence/cycle-2/heuristic/h06-result.png)

*Figure 7. UX-06 (rated major): the verdict is Inconclusive, yet "9.8x faster" is the boldest number on the page. A
hurried reader may act on an unverified speedup, which the platform exists to prevent.*

Other findings: two problems with identical titles, an explanation that echoes an invalid input, and advice ("more
runs") that does not address a noisy host.

No usability test with participants and no SUS score exist; the evaluation is one evaluator's judgement.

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

Recommendations ([10](../qa/10-methods-comparison.md)):
- run the Newman collection in the CI `system` job;
- hold one chartered exploratory session per release;
- run PIT on pull requests of the core modules;
- remake visual references in the change that alters a screen;
- separate environment failures from product failures in CI;
- align the UX specification with the system (DEF-24);
- run the planned usability test with participants before claiming NFR7.

## 10. Limitations
One machine and one run per cycle; the system test ran only in CI; the PetClinic scenario and the load test were not
rerun; the catalogue's results come mostly from the automated tests it names; the defect set is small (one defect
moves a percentage by 4-6 points); risk scores are judgements made after cycle 0; CI causes are hand-classified for
13 runs; no cycle ran against the deployment of 2026-12-07.

## 11. Conclusions
1. The platform passed its own tests in both cycles: 0 product test failures in 2,600+ checks per cycle, 95 % Java
   and 98 % SPA line coverage, mutation scores of 95-99 % in the core.
2. The seven defects of the PetClinic test are fixed and stay fixed (7 of 7 retests passed).
3. The weak spot of the test process is between components: 59 % of the product defects were found after merge,
   among them all three Critical or Major defects of cycle 0. The answer is cross-component tests on the real stack
   (`WorkerWrittenNPlusOneIT`, the Newman collection) and a regular chartered exploratory session.
4. Most `ci` runs on `main` between 2026-11-30 and 2026-12-06 were red, for reasons mostly outside the product code.
   Since 2026-12-07 the push runs are green; the nightly Dependency-Check has not yet run with the new key.
5. The most important usability finding (UX-06) touches the central claim of the thesis and should be addressed
   before the usability test.
