# 10. Comparison of the test methods and recommendations

Which method found which defects ([06](06-defect-log.md)), at what cost and where it stops. Times: wall clock on one machine unless a CI run is named.

## 1. Methods against defects and cost

| Method | Defects found (log) | Of these Critical/Major product | Run time per cycle | Effort to keep | Flakiness seen | Main limit |
|---|---|---|---|---|---|---|
| Static analysis (SpotBugs, SonarQube) | 5 (DEF-08, 12, 13, 18, 19) | 2 (DEF-12, 13) | inside `verify`; Sonar gate ≈ 1 min in CI | low; findings need triage (13.3 of the strategy lists accepted ones) | none | needs a server for Sonar (DEF-23); finds patterns, not wrong behaviour |
| Unit, property and component tests | 2 (DEF-10, DEF-11 via axe in a component-level test) + 3 test defects (DEF-15-17) | 1 (DEF-11) | Java unit tests ≈ 48 s (sum of class times); Vitest 17 s | medium | DEF-17 (focus timing), fixed | mocks and demo data can share a wrong assumption with the code (see DEF-01, DEF-26) |
| Contract tests (mock API, `OpenApiContractIT`) | 1 (DEF-09) | 0 | inside the suites | low | none | checks one service against the contract, not two services against each other |
| Integration tests (Testcontainers) | 0 new in this period; they now hold the fixes of DEF-01-03 (`WorkerWrittenNPlusOneIT`, `ReplaySpecsIT`, `ReplayIT`) | - | most of `verify` (15 min 34 s locally in cycle 1) | medium | `IngestIT` row count (LOG 2026-11-30), fixed | slow; one database version |
| Mutation testing (PIT) | 0 product defects; raised test strength (PR #140) | - | 2:43 min for 1,230 mutations (cycle 2) | low (nightly) | none | equivalent mutants need reading (27 in PR #140) |
| End-to-end on the mock API (Playwright) | 0 product defects in this period | - | 122 s for 202 tests | medium (page objects) | 0 flaky in cycles 1 and 2 | the mock API is not the real one |
| Visual regression (Playwright snapshots) | 1 test defect (DEF-20) | 0 | 1.4 min for 42 images in the container | medium: references must be remade after every intended UI change | arm64 and x64 renderings stayed within 1 % on 28 unchanged screens | catches size and layout changes, also intended ones |
| System test (compose stack, Playwright) | 0 in this period; 1 environment limit (DEF-25) | - | ≈ 90 s plus ≈ 3 min image build | medium | ports on the shared runner (LOG 2026-11-30) | one scripted path |
| API collection (Postman/Newman) | 0 new product defects; confirmed the fixes of E2E-1, E2E-3, E2E-6 on the stack | - | 19 s for 63-64 requests plus ≈ 5 min stack start | low (generated from code) | 0 in 3 runs | one iteration, one data set |
| Scans (Trivy, Dependency-Check, npm audit) | DEF-14, DEF-21 (+ DEF-22 as tool configuration) | 2 (DEF-14, DEF-21) | Trivy ≈ 1 min per image set | low | depends on the CVE feed, not on the code | red without a code change (new CVEs) |
| Exploratory system test (PetClinic, manual) | 7 (DEF-01-07) | 3 (DEF-01 Critical, DEF-02, 03 Major) | one working day (session length not recorded in the report) | high | - | not repeatable without the scripts in the report; single runs |
| Test design review (state transitions) | 1 documentation defect (DEF-24) | 0 | part of writing [04](04-test-design.md) | low | - | finds inconsistencies, not failures |
| Heuristic evaluation and SC2 walkthrough | 1 product defect (DEF-26) and 7 usability findings | 0 | about 40 s of scripted steps plus the review of 8 screens | low | - | one evaluator who knows the code |

## 2. What the comparison shows
| Finding | Evidence |
|---|---|
| Manual exploratory testing found the most severe defects | DEF-01..03 (all Critical/Major that reached `main`), after every suite passed; they lie between components, where tests share the code's assumptions. Each now has a boundary test |
| Static analysis is cheap and keeps finding real defects | 5 of 17 product defects (2 Major) from SpotBugs/Sonar; DEF-18 confirmed by a failing test |
| Coverage is not test strength | `qopt-replay`: 88.6 % lines but 56 % mutation score before PR #140; the 80 % gate passed both times |
| Most red builds on `main` were not product defects | of 28 runs, 4 green; classified red runs: environment, stale references, scan config |
| Black-box API tests on the real stack are a cheap net | Newman: ~20 s, checks the 3 cross-service fixes in one pass |

## 3. Recommendations
| # | Recommendation | Addresses |
|---|---|---|
| 1 | Newman in CI job `system` after the Playwright test (~30 s) | cross-service regressions (E2E-1) |
| 2 | One chartered, time-boxed exploratory session per release on PetClinic D1-D3 | the only Critical defect came from this |
| 3 | PIT on PRs touching verdict, replay, analysis, with a threshold | weak tests hidden by coverage |
| 4 | Update visual references in the PR that changes a screen | DEF-20 |
| 5 | Separate environment from product failures; scheduled base image updates | DEF-21, DEF-22 |
| 6 | Align the UX spec with the system; check documented status transitions | DEF-24 |
| 7 | System test on macOS + colima (copy on the Docker host) | DEF-25 |
| 8 | Usability test with participants before claiming NFR7 | UX spec section 9 |
