# 07. Metrics

Computed by `scripts/testing/qa-metrics.py report` into [`metrics/summary.json`](metrics/summary.json) and
[`metrics/dashboard.md`](metrics/dashboard.md); collection commands: [05](05-execution-report.md) §9.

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
| Defect density | product defects / KLOC; KLOC = non-blank lines of `src/main/java` of the reactor modules plus `qopt-web/src` without tests, mocks and generated files (45,837 lines on 2026-12-25: Java 33,194, SPA 12,643) |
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

- Failures: cycle 1 = system test on this host (DEF-25; passed in CI); cycle 2 = Trivy (DEF-21). No product failure.
- Cycle 2 has 72 more checks: 17 added tests, 58 catalogue cases, minus 4 local system-test checks.
- Integration tests 32 % faster in cycle 2 only because cycle 1 shared the CPU with the web suite.

## 4. Coverage
| Cycle | Java lines | Java branches | SPA lines | SPA branches |
|---|---|---|---|---|
| 1 | 95.3 % (7,402 / 7,764) | 86.6 % | 98.4 % (6,403 / 6,507) | 92.95 % |
| 2 | 95.3 % (7,403 / 7,764) | 86.6 % | 98.4 % (6,402 / 6,507) | 93.0 % |

![Coverage](metrics/coverage.svg)

All modules above the 80 % gate (starters lowest, 80.6 %). The added tests check boundaries of code that already ran, so coverage does not move: it measures what ran, not what was checked (section 6).

## 5. Defects and leakage
| | Cycles 0-2 (2026-12-03) | With the system test on a private service (2026-12-25) |
|---|---|---|
| Defects | 26 | 48 |
| Product / test / environment / documentation | 17 / 4 / 4 / 1 | 39 / 4 / 4 / 1 |
| Critical / Major / Minor / Trivial | 1 / 9 / 15 / 1 | 1 / 16 / 29 / 2 |
| Closed / open | 22 / 4 | 44 / 4 (DEF-21, DEF-22 environment; DEF-24 documentation; DEF-25 test host) |
| Product defects per 1,000 lines | 0.55 (30.8 KLOC) | 0.85 (45.8 KLOC) |
| Leakage past the pre-merge suite | 58.8 % (10 of 17) | 82.0 % (32 of 39) |

The 22 new defects come from the first run on a service that is not a demo application: enum columns, shared base
classes and queries by lists of ids do not occur in PetClinic.

| Metric | Value |
|---|---|
| Found after the pre-merge suite | DEF-01-07 and DEF-27-48 by system tests, DEF-18, DEF-19 by Sonar on `main`, DEF-26 by the walkthrough |
| Retest of E2E-1..7 | 7 of 7 passed (Newman, UI retest, automated tests) |
| Closed | 91.7 % |

![Defects](metrics/defects.svg)

Most product defects passed the pre-merge suites; the severe ones lie between components (worker ↔ API JSON, Hibernate shapes ↔ replay), where unit tests share the code's assumptions. Each now has a cross-component test ([10](10-methods-comparison.md)).

## 6. Mutation testing (cycle 2; PIT 1.30.2, 2:43 min)
| Module (targets of strategy section 6) | Mutations | Killed | Score | Line coverage of the module |
|---|---|---|---|---|
| qopt-verdict | 200 | 198 | 99.0 % | 100 % |
| qopt-replay (pure classes) | 683 | 667 | 97.7 % | 93.6 % |
| qopt-worker (analysis logic) | 347 | 331 | 95.4 % | 95.4 % |

No uncovered mutant, so strength = score; within one point of 2026-11-24. Before PR #140 `qopt-replay` had 88.6 % coverage but a 56 % score: coverage alone hid the weakness.

## 7. Risk-based prioritisation: measured effect
| Priority | Risks | Cases | All defects of these risks | of them found in this session (cycles 1-2) | Product Critical/Major |
|---|---|---|---|---|---|
| P1 | 6 | 23 | 6 | 0 | 3 |
| P2 | 5 | 26 | 14 | 6 (DEF-18, 19, 21, 22, 24, 25) | 3 |
| P3 | 3 | 9 | 3 | 1 (DEF-20) | 1 |
| P4 | 1 | 2 | 3 | 1 (DEF-26) | 0 |

![Risk against defects](metrics/risk.svg)

P1-P2 risks got 49 of 60 cases (82 %) and hold 20 of the 26 defects of cycles 0-2 (6 of 7 Critical/Major product). P1 was scored after cycle 0, so history supports rather than proves the ranking. P1 areas showed no new defect or regression; new defects were in P2-P4. DEF-26 (P4, texts) was found only by the walkthrough.

## 8. Requirements coverage
| Set | Requirements | With cases | With automated tests | All cases passed in cycle 2 |
|---|---|---|---|---|
| Must stories | 12 | 12 | 12 | 12 |
| All stories | 24 | 15 | 18 | 14 |
| NFR1-NFR7 | 7 | 6 | 6 | 4 |
| All (stories, NFR, SC1-SC3) | 34 | 24 | 27 | 20 |

![Traceability](metrics/traceability.svg)

10 requirements without a case: unbuilt or off-by-default Should/Could/Won't stories and NFR1 ([02](02-traceability.md) §3). NFR2, NFR5: case not passed (TC-NFR-01 not executed, TC-NFR-02 failed).

## 9. CI on `main`
| Runs (2026-11-29..12-03) | Green | Cancelled | Red | Median duration |
|---|---|---|---|---|
| 28 | 4 | 9 (superseded) | 15 (11 mixed, 2 infrastructure, 2 unclassified) | 39 min |

![CI trend](metrics/ci-trend.svg)

Red causes: DEF-18/19/20 (fixed here), DEF-21/22 (owner), DEF-23 (recovered). Update 2026-12-07: after PR 260,
push runs 47728993333 and 47734741738 are green.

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
