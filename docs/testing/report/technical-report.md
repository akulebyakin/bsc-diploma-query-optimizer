# Testing of the Query Optimizer Platform: technical report

Criterion "Qualitative or Quantitative Testing". Item → evidence map: [`CRITERIA_MAPPING.md`](../qa/CRITERIA_MAPPING.md);
details: [`qa/README.md`](../qa/README.md).

| | |
|---|---|
| Test runs | 2026-12-03, one machine |
| Merged | PR 260, 2026-12-05 |
| Status re-checked | 2026-12-07 |
| Scope | the software, not the research question (that is Exp.1-3) |
| Approach | quantitative (suites, API collection, metrics) + qualitative (exploratory test, heuristic review) |

## 1. System under test
| Part | Technology | Role |
|---|---|---|
| Collector + Boot 3/4 starters | Java 17 | wraps `DataSource`, masks values, sends batches |
| `qopt-ingest` | Spring Boot 4, Java 25 | accepts batches with a project key |
| `qopt-worker` | Spring Boot 4, Java 25 | analysis, suggestions, verification jobs |
| `qopt-api` | Spring Boot 4, JPA | JSON API, 29 operations, Keycloak BFF |
| `qopt-replay`, `qopt-verdict` | Java 17 | replay on a DB copy, verdict from the 95 % interval |
| `qopt-web` | React | UI (scenarios SC1-SC3) |

Size: 30,782 lines of production code (Java 22,663, SPA 8,119); 24 user stories (12 Must), NFR1-NFR7.

## 2. Strategy
```mermaid
flowchart LR
  R[Requirements + 15 risks] --> D[Test design] --> C[60 cases + automated tests]
  C --> C1[Cycle 1 on main] --> F[Defects + fixes] --> C2[Cycle 2 + retests] --> Rep[Report]
  C0[Cycle 0: PetClinic system test, 2026-11-27] --> F
```

- Risks scored probability × impact (1-5) → priority P1-P4 → test depth ([01](../qa/01-test-plan.md) §6). Top: shared
  JSON worker↔API (R01, 20), Hibernate statement replay (R02, 16), verdict, access, privacy, fail-open (R03-R06).
- Entry/exit criteria: [01](../qa/01-test-plan.md) §5, evaluated in [05](../qa/05-execution-report.md) §8.

| Type | Coverage |
|---|---|
| Functional | JUnit/jqwik, Vitest + MSW, Testcontainers on PostgreSQL 18, contract tests, Playwright, compose system test, Newman |
| Non-functional | k6 load, axe, visual tests on 11 devices, Checkstyle/SpotBugs/Sonar/Trivy/Dependency-Check/gitleaks, PIT |
| Usability | heuristic evaluation, cognitive walkthrough (no participants yet) |
| Exploratory | PetClinic system test (cycle 0) |
| Regression | all suites in CI on every merge (ADR 0013) |

## 3. Work done
| Item | Result |
|---|---|
| Red `main` diagnosed (run 47006614567) | 3 Sonar bugs, 14 stale visual references fixed; CVEs, NVD key handed to owner |
| Test case catalogue | 60 cases, 10 areas (8 smoke, 28 negative, 9 boundary), validator checks each named test exists |
| Traceability | 34 requirements → cases → tests → result → defects |
| Test design ([04](../qa/04-test-design.md)) | EP/BVA for 6 inputs; role matrix 70 rules (of 160); verification start 7 rules (of 64); status pairs covered 6 → 12 of 12 |
| API collection | 58 Postman requests, Newman on the compose stack, secrets per run |
| Cycles 1-2 | + retest of 7 cycle-0 defects, PIT, Trivy, heuristic review |

Tools and versions: [08](../qa/08-tools.md).

## 4. Results
| | Cycle 0 (PetClinic) | Cycle 1 (`main`) | Cycle 2 (fixes) |
|---|---|---|---|
| Checks executed | 19 | 2,605 | 2,677 |
| Failed | 8 | 1 (environment) | 1 (environment) |
| Java unit / integration | - | 996 / 671 | 997 / 687 |
| SPA component / e2e | - | 500 / 202 | 501 / 202 |
| API assertions | - | 232 | 232 |
| Line coverage Java / SPA | - | 95.3 % / 98.4 % | 95.3 % / 98.4 % |

| Mutation score (PIT, cycle 2) | `qopt-verdict` 99.0 % | `qopt-replay` 97.7 % | `qopt-worker` 95.4 % |
|---|---|---|---|

![Tests per level](../qa/metrics/pyramid.svg)

*Figure 1. Tests per level, cycle 2.*

![Cycles](../qa/metrics/cycles.svg)

*Figure 2. Checks per cycle. No product test failed in cycles 1-2.*

![Coverage](../qa/metrics/coverage.svg)

*Figure 3. Line coverage per module; all above the 80 % gate.*

- Must stories: 12 of 12 have cases and tests, all passed in cycle 2. All requirements: 24 of 34 have cases; the rest
  are not built, Could/Won't, or the internal NFR1 target of 3% CPU ([measured on 2026-12-27](../../experiments/collector-overhead/README.md); the 15% limit and the 5% target for p95 are met).
- Load (2026-11-25, not rerun): 20 users, p95 reads 34.2 ms, ingest 71.0 ms, 0 failures.

## 5. Defects
26 defects (17 product, 4 test, 4 environment, 1 documentation); 1 Critical, 9 Major, 15 Minor, 1 Trivial; 22 closed (state of cycle 2; 22 more
from the system test of 2026-12-25 are in the [defect log](../qa/06-defect-log.md)).

| Found in this work | Severity | Status 2026-12-07 |
|---|---|---|
| DEF-18 `StackOverflowError` in assistant rewrite check | Minor | fixed (PR 258) |
| DEF-19 nullable id unboxed | Trivial | fixed (PR 258) |
| DEF-20 stale visual references | Minor (test) | fixed |
| DEF-21 HIGH CVEs in images | Major (env) | images patched (PR 261), scan green |
| DEF-22 empty `NVD_API_KEY` | Major (env) | key set, findings handled (PR 353, 354), scan green |
| DEF-24 UX spec shows cancel of a running job | Minor (doc) | open |
| DEF-25 system test fails on macOS + colima | Minor (env) | open, CI runs it |
| DEF-26 "1 verification ahead" off by one | Minor | fixed |

Retest of cycle-0 defects E2E-1..7: 7 of 7 passed.

![Defects](../qa/metrics/defects.svg)

*Figure 4. Defects by severity and stage. The Critical and 2 Major defects came from the manual system test.*

| Metric | Value |
|---|---|
| Defect density | 0.55 per 1,000 lines |
| Leakage past pre-merge suite | 58.8 % (10 of 17) |
| Catalogue executed / passed | 96.7 % / 98.3 % |

![Risk against defects](../qa/metrics/risk.svg)

*Figure 5. P1-P2 risks got 82 % of cases and hold 20 of 26 defects.*

![CI trend](../qa/metrics/ci-trend.svg)

*Figure 6. 28 latest `ci` runs on `main` to 2026-12-03; red runs mostly environment and scan configuration. Green
since 2026-12-07.*

## 6. Qualitative findings
Heuristic evaluation (Nielsen) and SC2 walkthrough ([09](../qa/09-exploratory-and-heuristic.md)): DEF-26 and 7
usability findings.

![Result page with an Inconclusive verdict](../qa/evidence/cycle-2/heuristic/h06-result.png)

*Figure 7. UX-06 (major): an Inconclusive verdict, yet "9.8x faster" is the most prominent number.*

## 7. Methods compared
| Method | Defects | Strength | Limit |
|---|---|---|---|
| Exploratory system test | 7 (the only Critical) | cross-component defects | not repeatable |
| Static analysis | 5 (2 Major) | cheap | patterns only |
| Unit/component/contract | 3 product, 3 test | fast, precise | share code's assumptions |
| Mutation testing | 0; raised test strength | exposes weak tests | equivalent mutants |
| API collection | 0 new; confirmed 3 fixes | ~20 s on a running stack | one data set |
| Scans | 2 Major (CVEs) | external risk | red without code change |
| Heuristic review, test design | 1 product, 1 doc, 7 UX | cheap | one evaluator |

Next steps ([10](../qa/10-methods-comparison.md)): Newman in CI `system` job; one exploratory session per release;
PIT on core PRs; separate environment from product failures in CI; fix DEF-24; usability test with participants
before claiming NFR7.

## 8. Limitations
One machine, one run per cycle; system test only in CI; PetClinic and load not rerun; small defect set (one defect =
4-6 points); risk scores set after cycle 0; no cycle against the 2026-12-07 deployment.

## 9. Conclusions
1. 0 product failures in 2,600+ checks per cycle; coverage 95 % Java, 98 % SPA; mutation 95-99 % in the core.
2. All 7 PetClinic defects fixed and retested.
3. Weak spot: integration between components (59 % of product defects found after merge). Answer: cross-component
   tests on the real stack and regular exploratory sessions.
4. UX-06 touches the thesis claim and should be fixed before the usability test.
