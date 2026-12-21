# 06. Defect log

Sources: PetClinic system test (E2E-1..7, [report §6](../e2e-petclinic-2026-11-27/README.md#6-defects-and-observations)),
[`strategy.md` §9](../strategy.md#9-real-defects-found-by-the-tests), cycle 1 (2026-12-03). Every row has evidence.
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

## Details of the defects found in this session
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

The table above keeps the state of cycle 2; later updates are in the last column here.

## Observations that are not defects
- The first state-changing call of a new script client without the `XSRF-TOKEN` cookie answers 403 `FORBIDDEN` without
  saying that CSRF is the cause (PetClinic report, section 6). The contract documents it (`Forbidden` response).
- `scripts/testing/test-summary.py` and `coverage-summary.py` also count reports left in a local `qopt-platform/target`
  folder of the removed module (cycle 1: 402 unit and 165 integration tests that do not exist any more). CI uses a
  fresh checkout and is not affected; `qa-metrics.py` reads only the modules of the root `pom.xml`.

## Leakage
Defined per stage as the share of defects of a type that the stage was meant to catch but that were found later:

`leakage(pre-merge) = product defects found post-merge or in the system test / all product defects`

With the log above: see [07-metrics.md](07-metrics.md) section 3 for the computed value. The set is small (17 product
defects over about two weeks of one developer), so a single defect moves the figure by about 6 percentage points; the
value describes this project, not a rate to compare with other projects.
