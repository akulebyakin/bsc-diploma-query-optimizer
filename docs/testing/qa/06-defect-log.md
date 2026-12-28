# 06. Defect log

Sources: PetClinic system test (E2E-1..7, [report §6](../e2e-petclinic-2026-11-27/README.md#6-defects-and-observations)),
[`strategy.md` §9](../strategy.md#9-real-defects-found-by-the-tests), cycle 1 (2026-12-03), the owner's system test
(2026-12-25, commit `9503a02`, DEF-27 to DEF-54, and 2026-12-27, commit `a9c4270`, DEF-55 to DEF-64; retested by
automated tests only, DEF-63 by hand). Every row has evidence.
`scripts/testing/qa-metrics.py` reads the log table: keep its columns.

## Fields
| Field | Values |
|---|---|
| Severity | Critical: Must scenario blocked or wrong result, no workaround · Major: Must/NFR fails for a common case or a gate blocks · Minor: wrong message, rare case, Should feature · Trivial: cosmetic |
| Type | product · test · environment (runner, secret, base image, host) · documentation (spec contradicts system) |
| Stage | `pre-merge` (suite or static analysis of the branch) · `post-merge` (CI on `main`) · `system` (manual system test) · `production` (none) |
| Risk | risk id of [01](01-test-plan.md) §6 |
| Retest | cycle-2 result ([05](05-execution-report.md) §6); `-` = closed earlier, covered by regression |

## Log

| Id | Title | Severity | Type | Risk | Found | Found by | Stage | Status | Fixed by | Retest |
|---|---|---|---|---|---|---|---|---|---|---|
| DEF-01 | E2E-1: every N+1 suggestion written by the worker answers 500 in qopt-api (`orm_changes` shape) | Critical | product | R01 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 224, ADR 0033, V19 | PASS (Newman, UI retest) |
| DEF-02 | E2E-2: replay refuses `fetch first ? rows only` and `= any (?)` | Major | product | R02 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 225 | PASS (automated: `ReplayIT`, `ParameterSynthesizerPlanTest`) |
| DEF-03 | E2E-3: replay takes the parameter shape of the latest execution only | Major | product | R02 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 226 | PASS (Newman, evidence `shapes`) |
| DEF-04 | E2E-4: failed problem or suggestion load leaves an empty pane, no reference | Minor | product | R11 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 227 | PASS (UI retest) |
| DEF-05 | E2E-5: result header says "Workload: null" | Minor | product | R12 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 227 | PASS (UI retest) |
| DEF-06 | E2E-6: the same index is offered once per statement form and endpoint | Minor | product | R08 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 228, ADR 0034, V20 | PASS (Newman, UI retest) |
| DEF-07 | E2E-7: I-05 mentions a plan that is not shown; breadcrumb "the application"; speedup of medians next to an interval of geometric means | Minor | product | R12 | 2026-11-27, cycle 0 | exploratory system test | system | Closed | PR 227 | PASS (UI retest; I-05 text by `ProblemTextsTest`) |
| DEF-08 | `QOPT_SNAPSHOT_DIR=.` gives HTTP 500 (NullPointerException) instead of V-16 | Minor | product | R09 | 2026-11-24 | SpotBugs; `SnapshotServiceFolderTest` | pre-merge | Closed | d716590 (PR 135) | - |
| DEF-09 | Mock API answers `GET /roles` and `DELETE /session` to a guest | Minor | product | R04 | 2026-11-24 | SPA contract test | pre-merge | Closed | 5211861 (PR 134) | - |
| DEF-10 | A dialog opened within 50 ms after navigation loses focus to the page title | Minor | product | R13 | 2026-11-24 | `VerificationPage.test.tsx` in a loaded run | pre-merge | Closed | daf5c8d (PR 130) | - |
| DEF-11 | Accessibility faults: invalid `autocomplete`, unnamed forms, targets under 24 px, lost focus, mislabelled landmark | Major | product | R13 | 2026-11-24 | `AccessibilityTest` (axe) | pre-merge | Closed | 3a6a0fb | - |
| DEF-12 | `StackOverflowError` when fingerprinting long `IN (?, ...)` lists, long constants and identifiers | Major | product | R07 | 2026-11-25 | SonarQube java:S5998 | pre-merge | Closed | step B15 (strategy 9.1-5) | - |
| DEF-13 | `VerificationRepository.claimNext()` ran without a transaction (self-invocation) | Major | product | R09 | 2026-11-25 | SonarQube java:S2229 | pre-merge | Closed | step B15 (strategy 9.1-6) | - |
| DEF-14 | HIGH CVEs in `lz4-java` 1.11.2 and `snappy-java` 1.1.10.7 in the ingest and worker images | Major | product | R15 | 2026-11-25 | Trivy | pre-merge | Closed | step B15 (strategy 9.1-7) | - |
| DEF-15 | Collector privacy check matched "4111" inside timestamps | Minor | test | R05 | 2026-11-24 | one failed `verify` | pre-merge | Closed | 263906b | - |
| DEF-16 | A component test relied on `GET /roles` working without a session | Minor | test | R04 | 2026-11-24 | failed only with PRs 130 and 134 combined | pre-merge | Closed | 46a0509 | - |
| DEF-17 | Problems table test pressed a key before focus moved (flaky, 2 of 3 runs) | Minor | test | R11 | 2026-11-24 | rerun next to the Java build | pre-merge | Closed | 14005a1 | - |
| DEF-18 | Assistant rewrite check throws `StackOverflowError` for a literal within the allowed 10,000 characters | Minor | product | R09 | 2026-12-03, cycle 1 | SonarQube java:S5998 on `main` (CI run 47006614567); reproduced by a new unit test | post-merge | Closed | b03bcc0 (PR 258, merged into `main` while this work ran); the same fix in 2687c38 here, superseded in the merge; its test kept | PASS (both unit tests) |
| DEF-19 | `AssistantRepository.store` unboxes a nullable `Long` id | Trivial | product | R09 | 2026-12-03, cycle 1 | SonarQube java:S2259 on `main` (CI run 47006614567) | post-merge | Closed | b03bcc0 (PR 258); 2687c38 here, superseded | PASS (`AssistantIT`) |
| DEF-20 | Visual reference images of SCR-07 and SCR-09 are outdated (14 failures: iphone-15, ipad, and SCR-07 on desktop-1440) after the scenario and E2E-5 changes | Minor | test | R13 | 2026-11-30 (LOG), 2026-12-03 cycle 1 | nightly adaptive visual test (CI runs 46414451810, 47006614567) | post-merge | Closed | 3975617 (this branch): references remade in the Playwright container | PASS (42 of 42 in the container; CI nightly after merge) |
| DEF-21 | All five images carry HIGH CVEs with a fix in Alpine packages (openssl CVE-2026-107494, CVE-2026-124709; busybox CVE-2026-140044) and `httpcore5-h2` 5.3.6 (CVE-2026-54428) | Major | environment | R15 | 2026-12-03, cycle 1 | Trivy (nightly `image-scan`, CI run 47006614567) | post-merge | Open | needs a base image update; owner decision | NOT EXECUTED |
| DEF-22 | `dependency-scan` fails: the secret `NVD_API_KEY` is empty ("Invalid API Key, length of 0") | Major | environment | R15 | 2026-12-03, cycle 1 | Dependency-Check (CI run 47006614567) | post-merge | Open | owner sets the repository secret | NOT EXECUTED |
| DEF-23 | SonarQube server not reachable on the runner (`no SonarQube server at http://127.0.0.1:9001 and SONAR_START=never`) | Major | environment | R15 | 2026-12-01 | CI runs 46678024443, 46687486514 | post-merge | Closed | runner side; the gate ran again in CI run 47006614567 | - |
| DEF-24 | UX specification shows "Cancel verification" for a RUNNING job (SCR-08 table, status diagram), but the contract, API and SPA allow cancelling a QUEUED job only | Minor | documentation | R09 | 2026-12-03, cycle 2 | state-transition design ([04](04-test-design.md) 4.2) | system | Open | writing role: align `docs/ux` with ADR 0021 | NOT EXECUTED |
| DEF-25 | `scripts/system/system-test.sh` cannot run on macOS with colima: the copy folder is made by `mktemp -d` under `/var/folders` (not shared with the VM), and a folder under `$HOME` (mode 750) is not readable by the services (uid 10001) | Minor | environment | R15 | 2026-12-03, cycle 1 | system test of cycle 1 (3 passed, 1 failed `SNAPSHOT_NOT_IN_FOLDER`, 3 not run; same on rerun and with `TMPDIR` under `$HOME`) | system | Open | run on Linux (CI job `system`); `run-newman.sh` writes its copy on the Docker host instead | NOT EXECUTED |
| DEF-26 | Verification progress says "1 verification ahead" for the next job in the queue: the SPA prints `queuePosition` (1 = next, contract) as the number of jobs ahead | Minor | product | R12 | 2026-12-03, cycle 2 | SC2 walkthrough ([09](09-exploratory-and-heuristic.md), screenshot `h05-progress.png`) | system | Closed | d945579 (this branch) | PASS (`VerificationPage.test.tsx`; the stack not rerun after the fix) |
| DEF-27 | Full scan reason says an existing index covers the column although the filter casts the column ([#366](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/366)) | Major | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `IndexAdvisorTest`) |
| DEF-28 | Mapping checks always show 0% of endpoint time ([#367](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/367)) | Major | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `DatabaseRulesIT`, `ProblemsTable.test.tsx`) |
| DEF-29 | False "pagination in memory" findings for queries by a list of ids ([#368](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/368)) | Major | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `MappingChecksTest`) |
| DEF-30 | Eager-load findings cite unrelated queries ([#369](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/369)) | Major | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `MappingChecksTest`) |
| DEF-31 | No clear verdict for a change with no real effect ([#370](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/370)) | Major | product | R03 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `VerdictRuleTest`, `SimulationTest`) |
| DEF-32 | The first administrator cannot verify anything and is not told why ([#371](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/371)) | Major | product | R04 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `AdminBootstrapIT`) |
| DEF-33 | Index suggested for a column with two values ([#372](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/372)) | Minor | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `IndexAdvisorTest`) |
| DEF-34 | Titles of findings name the wrong table ([#373](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/373)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ProblemTextsTest`) |
| DEF-35 | One cause is reported as several findings ([#374](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/374)) | Minor | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `DatabaseRulesIT`, `filter.test.ts`) |
| DEF-36 | Checks run on another PostgreSQL version than the database copy, without a warning ([#375](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/375)) | Minor | product | R02 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ContainerSettingsTest`, `ReplayIT`) |
| DEF-37 | A fix and "No suggestion could be generated" are shown together ([#376](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/376)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ProblemDetails.test.tsx`) |
| DEF-38 | Internal text and a double full stop in a message to the user ([#377](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/377)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ProblemDetails.test.tsx`) |
| DEF-39 | "Before / after" suggests that a fix was made ([#378](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/378)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `npm test`) |
| DEF-40 | Findings look the same in the list ([#379](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/379)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ProblemTextsTest`, `ProblemsTable.test.tsx`) |
| DEF-41 | One check has several names in the UI ([#380](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/380)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `npm test`) |
| DEF-42 | "Verify" is active without a database copy and leads to a dead end ([#381](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/381)) | Minor | product | R11 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `npm test`) |
| DEF-43 | Misleading labels: "No data", "Rows returned", "Without a copy, full table scans are not checked" ([#382](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/382)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ConnectionPage.test.tsx`) |
| DEF-44 | Smaller UI points: query of a setting, cut property names, technical titles, first password ([#383](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/383)) | Trivial | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `ProblemDetails.test.tsx`) |
| DEF-45 | The time of a whole batch is shown as the time of one query ([#384](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/384)) | Major | product | R03 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `VerificationIT`, `VerificationMapperTest`) |
| DEF-46 | The headless runner and the UI give different speedups for the same index ([#385](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/385)) | Minor | product | R03 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `RoundTripNoteTest`, `ReplayIT`) |
| DEF-47 | A check cannot be repeated from the UI because the seed is rounded ([#386](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/386)) | Minor | product | R03 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `npm test`, `VerificationIT`) |
| DEF-48 | Smaller points of a check: name of the copy file, rounded range, hidden note ([#387](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/387)) | Minor | product | R12 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 390](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/390), ADR 0074 | PASS (automated: `DumpFileTest`, `SnapshotsPage.test.tsx`) |
| DEF-49 | SQL from background work has no source and cannot be verified ([#393](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/393)) | Major | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 406](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/406), ADR 0086 | PASS (automated: `QoptStarterIT`, `QoptTemporalInterceptorTest`, `VerificationApiIT`) |
| DEF-50 | No index is suggested for a table that is read because of a join ([#399](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/399)) | Major | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 405](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/405), ADR 0085 | PASS (automated: `AnalysisServiceScenarioTest`, `PetClinicAnalysisIT`) |
| DEF-51 | One missing index is reported as several unrelated findings ([#400](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/400)) | Minor | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 405](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/405), ADR 0085 | PASS (automated: `DatabaseRulesIT`) |
| DEF-52 | An index on the wrong table is not connected with the missing index ([#401](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/401)) | Minor | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 405](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/405), ADR 0085 | PASS (automated: `AnalysisServiceScenarioTest`, `PlanAndCatalogChecksTest`) |
| DEF-53 | An eager association that is only joined is reported as a problem ([#402](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/402)) | Minor | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 405](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/405), ADR 0085 | PASS (automated: `MappingChecksTest`) |
| DEF-54 | An unbounded result is reported for a query with a constant condition ([#403](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/403)) | Minor | product | R08 | 2026-12-25 | manual system test by the owner | system | Closed | [PR 405](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/405), ADR 0085 | PASS (automated: `PlanAndCatalogChecksTest`) |
| DEF-55 | A suggestion for a query that locks rows cannot be verified ([#442](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/442)) | Major | product | R02 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `ColumnInferenceTest`, `VerificationApiIT`) |
| DEF-56 | Rows loaded by id in a loop get a suggestion for a collection ([#443](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/443)) | Major | product | R08 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `NPlusOneVerificationIT`) |
| DEF-57 | Temporal activities are not recorded with an older Temporal starter ([#444](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/444)) | Major | product | R08 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `QoptTemporalInterceptorTest` with starter 1.22.3 and 1.42.0) |
| DEF-58 | SQL that a job gives to a thread pool is shown as OTHER ([#445](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/445)) | Minor | product | R08 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `BackgroundRunsTest`, `QoptWorkPostProcessorTest`) |
| DEF-59 | The held time of a connection is shown as a number of queries ([#446](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/446)) | Trivial | product | R12 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `MeasureValue.test.tsx`) |
| DEF-60 | Open Session in View counts background work ([#447](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/447)) | Minor | product | R08 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `MappingChecksTest`) |
| DEF-61 | Only one service of a project is checked against its mapping ([#448](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/448)) | Major | product | R08 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `AnalysisServiceTest`, `MappingChecksTest`) |
| DEF-62 | A fix for a held connection is marked as done without a measurement ([#449](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/449)) | Major | product | R12 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `LiveCheckTest`, `FixPlanApiIT`, `AgentMcpIT`) |
| DEF-63 | The local script prints the agent key of another project ([#450](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/450)) | Minor | product | R09 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (script run by hand) |
| DEF-64 | A held connection does not name Open Session in View as its cause ([#451](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/451)) | Minor | product | R08 | 2026-12-27 | manual system test by the owner | system | Closed | [PR 453](https://github.com/akulebyakin/bsc-diploma-query-optimizer/pull/453), ADR 0098 | PASS (automated: `RunChecksTest`, `HeldConnectionsTest`, `ProblemsApiIT`) |

## Details of the defects DEF-18 to DEF-64
| Id | Cause | Fix / state |
|---|---|---|
| DEF-18 | `'(?:[^']\|'')*'` in `AssistantAnswer` recurses per character; a 9,940-char literal (limit 10,000) overflows the stack | possessive quantifier (PR 258); test `aRewriteWithALiteralOfTheMaximumLengthIsCheckedWithoutStackOverflow` kept. Minor: assistant is off by default |
| DEF-19 | id of `INSERT ... RETURNING id` unboxed from `Long` | `Objects.requireNonNull`; not reproducible (PostgreSQL always returns it) |
| DEF-20 | references of SCR-07/SCR-09 made 2026-11-24, screens changed by PRs 227, 245 ([diagnosis](evidence/cycle-1/ci-main-diagnosis.txt)) | 14 references remade in the Playwright container; 42 of 42 pass ([log](evidence/cycle-2/visual-snapshots.txt)) |
| DEF-21 | base image packages | owner's; Alpine patched and CVE-2026-54428 accepted to 2027-02-28 (PR 261); `image-scan` green 2026-12-06 |
| DEF-22 | empty secret | key set 2026-12-07; Dependency-Check now runs and fails on CVSS ≥ 7.0 findings (not triaged) |
| DEF-23 | runner's SonarQube down | recovered on the next nightly |
| DEF-24 | spec 5.8 and `status-lifecycle.mmd` offer cancel for RUNNING; API answers 409 `VERIFICATION_NOT_CANCELLABLE` | system consistent; spec belongs to the writing role |
| DEF-25 | `mktemp -d` under `/var/folders` not shared with colima; `$HOME` is mode 750, unreadable by uid 10001 → 422 `SNAPSHOT_NOT_IN_FOLDER` | runs on Linux in CI job `system` |
| DEF-26 | SPA printed `queuePosition` (1 = next) as "jobs ahead"; tests encoded the same reading | shows position − 1; tests for positions 1, 2, 3 |
| DEF-27 | the reason was chosen by column name; the cast in the plan filter was dropped | the reason names the cast and the advice says how to bind the parameter |
| DEF-28 | mapping checks stored a fixed 0 | share of the attached query, or "Not measured" (V32) |
| DEF-29 | any count on the table was accepted as the count of the page | the count needs the same table and filter; a query for a list of ids is not a page |
| DEF-30 | any read of the associated table counted as evidence | only a join from the owner or a read right after the owner |
| DEF-31 | the interval was compared with 1, after a gate on the baseline variation | the interval is compared with the neutral zone; no gate |
| DEF-32 | the first account had only `ADMINISTRATOR`; the UI hid the reason | the first account gets all roles; the disabled button says which role is missing |
| DEF-33 | selectivity was not checked | no index when about a quarter of the table or more matches |
| DEF-34 | the title was built from the first table of the statement | the title names the subject of the finding |
| DEF-35 | findings of one query were not linked | the finding closest to the cause leads, the others are grouped under it |
| DEF-36 | one fixed image, PostgreSQL 18.0 | image of the major version of the copy (16-18); both versions are shown |
| DEF-37 | one text for two situations | the text says that the fix cannot be tested automatically, and the advice stays |
| DEF-38 | internal wording stored as the reason; the UI added a full stop | reworded; one full stop |
| DEF-39 | label chosen for the case with a fix | "First / latest analysis" |
| DEF-40 | the endpoint was missing in the row; titles were alike | endpoint under the title; the title names the filter |
| DEF-41 | labels were written per screen | one name per check |
| DEF-42 | the button did not look at the copies | disabled with the reason and a link; setup steps on Problems |
| DEF-43 | labels | "Not connected" with the last contact, "estimated rows", corrected text about copies |
| DEF-44 | several small ones | no query for a setting, names wrap, plain titles, hint about the temporary password. **The cause of the one failed sign-in was not found** |
| DEF-45 | a run repeats the request, and the time of the run was shown | time of one request; requests per run are shown |
| DEF-46 | two PostgreSQL versions and a round trip that was not shown | same image rule in both; time of an empty query and a note |
| DEF-47 | a 64-bit seed does not fit into a JavaScript number | seeds below 2^53 |
| DEF-48 | several small ones | file list, two decimals near 1x, visible note |
| DEF-49 | the collector opened a context for HTTP requests only; the workload counted requests of one endpoint | each run of a job, listener, async method or activity has an id and a name; every execution counts as workload |
| DEF-50 | only the filter of the scan was read | the nearest join condition gives the index columns when the join needs a small part of the table |
| DEF-51 | findings were grouped by query only | findings of the same missing index have one lead (V39) |
| DEF-52 | the check looked only at the table that has the index | the finding names the missing index and shares its suggestion |
| DEF-53 | a join from the owner counted as evidence | only a separate read right after the owner counts |
| DEF-54 | the planner's estimate was trusted although the condition is a constant | the estimate is not used for such a query |
| DEF-55 | the replay used the statement with its lock clause; the workload counted every execution | the clause is left out; only executions that can be replayed count |
| DEF-56 | a table read by its own id was taken for a parent and a child | one query for all ids (`FIND_ALL_BY_ID`) |
| DEF-57 | the interceptor was offered only as a bean, which older starters ignore | it is added through the options customizer; a worker without it gives a warning |
| DEF-58 | the run of a job was bound to its thread | a pool task is a run under the name of its job |
| DEF-59 | the list always formatted the measure as a number of queries | the unit of the measure decides |
| DEF-60 | every traced endpoint counted | only HTTP endpoints count |
| DEF-61 | one mapping report was read per project | one per service (V44) |
| DEF-62 | what the plan could not measure counted as done | held time before and after is compared (V45) |
| DEF-63 | the script checked that the key is active, not its project; `up` could not give the project key to another project | the project is part of the check; the project key moves with the name |
| DEF-64 | the collector did not tell whether the wait was inside a transaction | it does (V46), and the finding names the setting |

For DEF-18 to DEF-26 the log keeps the state of cycle 2; later updates are in the last column here.

## Observations that are not defects
- The first state-changing call of a new script client without the `XSRF-TOKEN` cookie answers 403 `FORBIDDEN` without
  saying that CSRF is the cause (PetClinic report, section 6). The contract documents it (`Forbidden` response).
- `scripts/testing/test-summary.py` and `coverage-summary.py` also count reports left in a local `qopt-platform/target`
  folder of the removed module (cycle 1: 402 unit and 165 integration tests that do not exist any more). CI uses a
  fresh checkout and is not affected; `qa-metrics.py` reads only the modules of the root `pom.xml`.

## Leakage
Defined per stage as the share of defects of a type that the stage was meant to catch but that were found later:

`leakage(pre-merge) = product defects found post-merge or in the system test / all product defects`

With the log above: see [07-metrics.md](07-metrics.md) section 3 for the computed value. The set is small (55 product
defects, 38 of them from two system tests), so a single test moves the figure a lot; the
value describes this project, not a rate to compare with other projects.
