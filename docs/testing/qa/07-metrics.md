# 07. Metrics

Every value below is computed by `scripts/testing/qa-metrics.py report` from the files in [`metrics/`](metrics/), the
defect log, the catalogue and the traceability matrix; [`metrics/summary.json`](metrics/summary.json) holds them all,
[`metrics/dashboard.md`](metrics/dashboard.md) shows them as tables with the charts. How the cycle files were
collected: [05](05-execution-report.md) section 9.

## 1. Sources
| Source | Cycle 0 | Cycle 1 | Cycle 2 |
|---|---|---|---|
| Surefire/Failsafe XML of the 13 reactor modules | - | `main` 4ac0a48 | branch b3d1c8e (Java unchanged after it) |
| JaCoCo aggregate CSV (`qopt-coverage`) | - | yes | yes |
| Vitest counts and `coverage-summary.json` | - | yes | yes (after the DEF-26 fix, d945579) |
| Playwright JSON report | - | yes | yes |
| Newman summary | - | `newman-cycle-1.json` (+ a repeat) | `newman-cycle-2.json` |
| PIT `mutations.xml` | - | - | verdict, replay, worker |
| System test | - | 3 passed, 1 failed, 3 not run (DEF-25) | CI job `system` of the pull request |
| Test case catalogue (last result) | "Cycle 0" field (19 cases) | - | 60 cases |
| `gh run list/view` (30 latest `ci` runs on `main`) and the hand classification `ci-causes.json` | | | 28 completed runs |
| k6 summaries `docs/testing/load/results/*/` | | | run of 2026-11-25, cited |

## 2. Formulas
| Metric | Formula |
|---|---|
| Pass rate | passed / executed; executed = run and not skipped; for the API collection one assertion is one check |
| Execution share of the catalogue | (PASS + FAIL + BLOCKED) / cases |
| Defect density | product defects / KLOC; KLOC = non-blank lines of `src/main/java` of the reactor modules plus `qopt-web/src` without tests, mocks and generated files (30,782 lines: Java 22,663, SPA 8,119) |
| Leakage past the pre-merge suite | product defects with stage `post-merge` or `system` / all product defects |
| Line coverage | covered lines / lines (JaCoCo aggregate; V8 for the SPA) |
| Mutation score | killed (incl. timed out) / generated mutations; strength = killed / mutations with coverage |
| Requirements coverage | requirements with at least one case (or automated test, or all cases passed) / requirements in the set |
| Defects per risk priority | defects whose risk (field "Risk") has that priority in [01](01-test-plan.md) section 6 |
| CI result | per completed run: success, or the cause class of `ci-causes.json`; a red run without a class is "unclassified" |

## 3. Values per cycle

| Cycle | What | Executed | Failed | Pass rate |
|---|---|---|---|---|
| 0 | PetClinic system test of 2026-11-27, mapped onto 19 cases | 19 | 8 | 57.9 % |
| 1 | `main` as it is (4ac0a48) | 2,605 | 1 | 99.96 % |
| 2 | this branch after the fixes | 2,677 | 1 | 99.96 % |

| Suite | Cycle 1 executed / failed | Cycle 2 executed / failed | Time cycle 1 → 2 |
|---|---|---|---|
| Java unit and property (`*Test`) | 996 / 0 | 997 / 0 | 47.9 s → 48.5 s (sum of class times) |
| Java integration (`*IT`) | 671 / 0 | 687 / 0 | 772.9 s → 527.4 s |
| `./mvnw verify` wall clock | | | 15:34 min → 11:12 min |
| SPA component (Vitest) | 500 / 0 | 501 / 0 | 17 s → 17 s |
| SPA end-to-end (Playwright; 415 skipped on macOS: visual and device cases) | 202 / 0, 0 flaky | 202 / 0, 0 flaky | 122.8 s → 121.7 s |
| API collection (Newman assertions; 64 requests incl. polling) | 232 / 0 | 232 / 0 | 18.8 s → 19.2 s |
| System test (compose stack) | 4 / 1 (+3 not run) | CI job of the pull request | 89 s |
| Catalogue cases | - | 58 / 1 (+2 not executed) | - |

Interpretation:
- The failure of cycle 1 is the system test on this host (DEF-25, environment); the same test passed in CI on `main`
  (run 47006614567). The failure of cycle 2 is TC-NFR-02: Trivy finds HIGH vulnerabilities with a fix in all five
  images (DEF-21), on `main` and on this branch alike. No product test failed in either cycle.
- Cycle 2 has 72 more checks: 16 integration inputs and 1 unit test added in this work, 1 component test for DEF-26
  and the 58 executed catalogue cases, minus the 4 system-test checks that ran locally only in cycle 1.
- The integration tests ran 32 % faster in cycle 2 because the web suite ran in parallel with the Java build in
  cycle 1 (shared CPU), not because anything changed; timings of one machine are not a performance result.

## 4. Coverage
| Cycle | Java lines | Java branches | SPA lines | SPA branches |
|---|---|---|---|---|
| 1 | 95.3 % (7,402 / 7,764) | 86.6 % | 98.4 % (6,403 / 6,507) | 92.95 % |
| 2 | 95.3 % (7,403 / 7,764) | 86.6 % | 98.4 % (6,402 / 6,507) | 93.0 % |

![Coverage](metrics/coverage.svg)

Every module is above the 80 % gate; the starters are closest (80.6 %; servlet wiring, strategy section 11). The added
tests do not move line coverage: they test boundaries and transitions of code that was already executed. That is
the point of section 6: coverage measures what ran, not what was checked.

## 5. Defects and leakage
26 defects: 17 product, 4 test, 4 environment, 1 documentation; Critical 1, Major 9, Minor 15, Trivial 1; 22 closed,
4 open (DEF-21, DEF-22 environment; DEF-24 documentation; DEF-25 test host).

| Metric | Value |
|---|---|
| Defect density | 0.55 product defects per 1,000 lines (17 / 30.8 KLOC) |
| Leakage past the pre-merge suite | 58.8 % (10 of 17 product defects: DEF-01-07 by the system test, DEF-18, DEF-19 by Sonar on `main`, DEF-26 by the walkthrough) |
| Retest of E2E-1..7 | 7 of 7 passed (Newman, UI retest, automated tests) |
| Closed | 84.6 % |

![Defects](metrics/defects.svg)

Interpretation: more than half of the product defects passed the suites that run before a merge. The severe ones did
so because they lie between components (worker ↔ API JSON, Hibernate statement shapes ↔ replay), where unit tests
with shared assumptions cannot see them; each now has a cross-component test ([10](10-methods-comparison.md)). The
log is small: one defect more or less moves leakage by 6 percentage points, so the figure describes this project,
not a rate.

## 6. Mutation testing (cycle 2; PIT 1.30.2, 2:43 min)
| Module (targets of strategy section 6) | Mutations | Killed | Score | Line coverage of the module |
|---|---|---|---|---|
| qopt-verdict | 200 | 198 | 99.0 % | 100 % |
| qopt-replay (pure classes) | 683 | 667 | 97.7 % | 93.6 % |
| qopt-worker (analysis logic) | 347 | 331 | 95.4 % | 95.4 % |

No mutant was left without coverage, so strength equals score. Compared with 2026-11-24 (strategy section 6: 200/198,
602/590, and 339/326 in `qopt-platform`), the targets grew by 81 and 8 mutations with the new replay and analysis
code and the scores stayed within one point. Before PR #140 `qopt-replay` had 88.6 % line coverage and a 56 % score:
coverage alone would not have shown that weakness.

## 7. Risk-based prioritisation: measured effect
| Priority | Risks | Cases | All defects of these risks | of them found in this session (cycles 1-2) | Product Critical/Major |
|---|---|---|---|---|---|
| P1 | 6 | 23 | 6 | 0 | 3 |
| P2 | 5 | 26 | 14 | 6 (DEF-18, 19, 21, 22, 24, 25) | 3 |
| P3 | 3 | 9 | 3 | 1 (DEF-20) | 1 |
| P4 | 1 | 2 | 3 | 1 (DEF-26) | 0 |

![Risk against defects](metrics/risk.svg)

Interpretation: 49 of 60 cases (82 %) went to the P1 and P2 risks, which hold 20 of the 26 defects and 6 of the 7
Critical or Major product defects. The P1 risks were scored after cycle 0, partly from its defects, so their history
supports the ranking rather than proving it. The measurable effect in this session is that the P1 areas, tested
first and most, showed no new defect and no regression (all 7 retests passed), while the new defects were in P2-P4
areas with fewer cases. One P4 risk (R12, texts) produced a defect (DEF-26) that only the walkthrough found: low
priority meant no case checked that text against the contract.

## 8. Requirements coverage
| Set | Requirements | With cases | With automated tests | All cases passed in cycle 2 |
|---|---|---|---|---|
| Must stories | 12 | 12 | 12 | 12 |
| All stories | 24 | 15 | 18 | 14 |
| NFR1-NFR7 | 7 | 6 | 6 | 4 |
| All (stories, NFR, SC1-SC3) | 34 | 24 | 27 | 20 |

![Traceability](metrics/traceability.svg)

The 10 requirements without a case are Should, Could or Won't stories that are not built or are off by default, and
NFR1 (not measured); reasons in [02](02-traceability.md) section 3. NFR2 and NFR5 have a case that is not passed
(TC-NFR-01 not executed, TC-NFR-02 failed).

## 9. CI on `main`
The 28 latest completed runs of `ci` on `main` (2026-11-29 to 2026-12-03): 4 green, 9 cancelled (superseded pushes),
15 red: 11 with mixed causes, 2 infrastructure only, 2 unclassified. Median duration 39 minutes; the 680-minute run
46729334968 is an outlier (unclassified, 6 failed jobs). Last green run: 46486622580 (2026-11-30, 816aa08). Last red:
47006614567 (2026-12-03, nightly).

![CI trend](metrics/ci-trend.svg)

Interpretation: `main` has been red since 2026-11-30 20:04. The causes found in the logs are the Sonar findings
DEF-18 and DEF-19 (fixed here), the outdated visual references DEF-20 (fixed here), HIGH CVEs in the base images
DEF-21 and the empty NVD key DEF-22 (owner), and earlier the missing Sonar server DEF-23 (recovered). With this branch
merged, the remaining red causes are DEF-21 and DEF-22, both outside the code.

*Update 2026-12-07.* The chart and the paragraph above keep the state of 2026-12-03. The branch was merged by PR 260
(2026-12-05); the push runs 47728993333 and 47734741738 of `ci` on `main` are green (2026-12-07). The nightly-only
jobs are skipped on push; see the update in [06](06-defect-log.md) for DEF-21 and DEF-22.

## 10. Load (cited, not rerun)
![k6](metrics/k6.svg)

From the run of 2026-11-25 ([`../load/README.md`](../load/README.md)): at 20 virtual users, API reads had a median of
14.4 ms and p95 of 34.2 ms, ingest 35.5 ms and 71.0 ms (virtual threads on), with no failed request; both phases
passed their guards (p95 < 1000 ms, errors < 1 %).

## 11. Threats to validity
- **One machine, one run per cycle** for the local suites; times compare cycles only roughly (cycle 1 shared the CPU).
- **The catalogue's results mostly come from the automated tests it names**; a case is not a separate manual run
  unless its evidence says so (Newman, UI retest). Pass rates of the catalogue and of the suites overlap.
- **Small defect set** (26): percentages move by 4-6 points per defect.
- **Risk scores are judgements** made after cycle 0 (section 7).
- **CI causes are hand-classified** for 13 runs, from logs or LOG entries; 2 runs are unclassified.
- **Lines of code** are non-blank lines, not Sonar's ncloc (20,298 for Java in run 47006614567).
- **Cycle 0** is a mapping of a report, not a rerun; its 57.9 % pass rate counts only the 19 cases the report shows.
