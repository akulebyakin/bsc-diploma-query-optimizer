# 10. Comparison of the test methods and recommendations

Which method found which defects ([06](06-defect-log.md)), at what cost in time, how stable it was and where it stops.
Times are wall-clock times of this session on one machine ([05](05-execution-report.md) section 2) unless a CI run is
named. "Defects" counts the defects of the log whose "Found by" is that method.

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
1. **The manual exploratory test found the most severe defects.** All three Critical or Major product defects of the
   last two weeks that reached `main` (DEF-01-03) were found by the PetClinic session, after every automated suite
   had passed. They live between components: the worker wrote JSON the API could not read; the replay met statement
   shapes that only Hibernate 7 produces. The automated suites shared the assumptions of the code (demo data in the
   documented shape). After the session each defect got an automated test at the boundary it crossed; the leakage
   figure of [07](07-metrics.md) section 3 is the quantitative side of this.
2. **Static analysis is cheap and keeps finding real defects.** Five of the 17 product defects were found by SpotBugs
   or SonarQube, two of them Major. DEF-18 (this session) was a crash within the allowed input length, confirmed by a
   failing unit test before the fix.
3. **Coverage is not test strength.** In PR #140, `qopt-replay` had 88.6 % line coverage and a mutation score of 56 %;
   the same classes reached 98 % after the tests were improved (strategy section 6). The JaCoCo gate (80 % lines)
   was met before and after; only PIT showed the difference. Cycle 2 repeats PIT on the same targets ([07](07-metrics.md)
   section 6).
4. **Most red builds on `main` were not caused by product code.** Of the last 28 completed `ci` runs on `main`, 4
   were green; of the red runs whose cause was classified from the logs, none was red for a product defect alone:
   the causes were environment (runner, secrets, base images), outdated test references and scan configuration, in
   one run together with the two Sonar findings DEF-18 and DEF-19 ([07](07-metrics.md) section 5; two red runs are
   unclassified).
5. **Black-box API tests on the real stack are a cheap regression net for cross-service defects.** The Newman run
   needs about 20 seconds once the stack is up and checks in one pass the three cross-service fixes that the
   PetClinic session forced (E2E-1, E2E-3, E2E-6).

## 3. Recommendations
1. Run the Newman collection in the CI job `system` after the Playwright system test (the stack is already up; about
   30 s more), so a cross-service regression of the E2E-1 kind fails a pull request.
2. Keep one scripted exploratory session per release on a real application (PetClinic D1-D3 of the 2026-11-27 report),
   with a charter and a time box written before the session; it found the only Critical defect.
3. Run PIT on pull requests that touch `qopt-verdict`, `qopt-replay` or the analysis classes, with a score threshold
   (strategy section 12, item 1), instead of only nightly.
4. Make the visual references part of the change that alters a screen: the pull request template asks for
   `npm run test:visual:update` when a page changes (DEF-20 made the nightly runs of 2026-11-30 and 2026-12-03 red).
5. Separate environment failures from product failures in CI: let the owner set `NVD_API_KEY` (DEF-22), update the
   Alpine base images on a schedule (DEF-21), and report the cause of a red job in its summary, as `sonar-gate.sh`
   already does for Sonar.
6. Align the UX specification with the system where they differ (DEF-24) and add a check that the documented
   status transitions match `recommendation_status_transition` and the verification statuses.
7. Make `scripts/system/system-test.sh` run on macOS with colima by writing the copy on the Docker host, as
   `run-newman.sh` does (DEF-25), so the system test can be run where the owner works.
8. Run the usability test of UX specification section 9 with participants before claiming NFR7; the heuristic
   evaluation of [09](09-exploratory-and-heuristic.md) does not replace it.
