# 06. Defect log

One row per defect. Sources: the PetClinic system test of 2026-11-27 (E2E-1 to E2E-7,
[report section 6](../e2e-petclinic-2026-11-27/README.md#6-defects-and-observations)), the defects already recorded in
[`strategy.md` section 9](../strategy.md#9-real-defects-found-by-the-tests), and the defects found in this session
(cycle 1, 2026-12-03). Nothing is added without evidence; observations that are not defects are listed at the end.
`scripts/testing/qa-metrics.py` reads the table below; keep its columns.

## Fields
- **Severity**: Critical = a Must scenario is blocked or a result is wrong, no workaround; Major = a Must or NFR
  feature fails for a common case, or a quality gate blocks the pipeline; Minor = wrong message, rare edge case or a
  Should feature; Trivial = cosmetic.
- **Type**: product (code or configuration that ships), test (a defect in a test or test data), environment (runner,
  secret, external service, base image, the test host), documentation (a specification that contradicts the system).
- **Stage**: where it was found. `pre-merge` = by the automated suite or static analysis of the branch before it was
  merged; `post-merge` = by CI on `main` (SonarQube on `main`, nightly jobs); `system` = by the manual system test;
  `production` = by a user (none so far).
- **Risk**: the risk of [01-test-plan.md](01-test-plan.md) section 6 the defect belongs to.
- **Retest**: result of the retest in cycle 2 ([05](05-execution-report.md) section 6); `-` for defects closed before
  this session that cycle 2 covers only by regression.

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

**DEF-18.** SonarQube (gate `qopt-overall`, reliability rating C, 3 bugs) failed the `java` job of the nightly run
47006614567 on `main` (6a38ace). Rule java:S5998 at `AssistantAnswer.java:131`: the pattern `'(?:[^']|'')*'` that
blanks string literals before the check for writing keywords recurses once per character. The new test
`AssistantAnswerTest.aRewriteWithALiteralOfTheMaximumLengthIsCheckedWithoutStackOverflow` failed with
`java.lang.StackOverflowError` on the unchanged code (a 9,940-character literal, below `MAX_SQL` = 10,000) and passes
with possessive quantifiers `'(?:[^']++|'')*+'`. While this work ran, PR 258 fixed the same three findings on
`main` with `'(?:[^']|'')*+'` (b03bcc0); in the merge of `main` into this branch that version was kept, and the test
of this branch (one run of 9,940 characters, unlike the shorter runs of the test of PR 258) passes with it. Severity Minor: the assistant (US3.4, Should) is off by default; a
long answer would fail the assistant step of one analysis. The fix also keeps a writing keyword after a long literal
detectable (second assertion of the test).

**DEF-19.** Same run, rule java:S2259 at `AssistantRepository.java:53` and `:63`: the id of `INSERT ... RETURNING id`
is a `Long` that is unboxed on return. PostgreSQL always returns the id, so the defect cannot be reproduced; the fix
(`Objects.requireNonNull` with a message) turns a theoretical `NullPointerException` into a clear error. No new test;
`AssistantIT` covers the path.

**DEF-20.** The nightly step "Adaptive UI on 11 emulated devices" fails 14 visual comparisons: SCR-07 Verify
suggestion, SCR-09 Verification result and SCR-09 Decision, Light and Dark, on iphone-15 and ipad, and SCR-07 on
desktop-1440 ("Expected an image 393px by 1255px, received 393px by 1435px";
[evidence/cycle-1/ci-main-diagnosis.txt](evidence/cycle-1/ci-main-diagnosis.txt)). The reference images were made on
2026-11-24 (fe29a17); the Verify form and the result page changed since (scenario select, PR 245; workload text,
PR 227). The nightly runs of 2026-11-28 and 2026-11-29 passed. A test defect: the product changed as intended, the
references did not. The same 14 comparisons failed, and the other 28 passed, when the suite ran in the Playwright
container on this arm64 host against the same references, so the CI (x64) and this host render within the 1 %
threshold; the 14 references were remade there (`--update-snapshots=changed`) and the suite then passed 42 of 42
([evidence/cycle-2/visual-snapshots.txt](evidence/cycle-2/visual-snapshots.txt)).

**DEF-21, DEF-22.** Not fixable in the repository within the rules of this work (base images and repository secrets
belong to the owner). They make `main` red independently of the code.

*Update 2026-12-05.* After cycle 2, `main` patched the Alpine packages of the runtime images and accepted
CVE-2026-54428 in `.trivyignore.yaml` until 2027-02-28 (PR 261, commits f240526 and 2ced2dc; merged into this branch).
The table keeps the state of cycle 2; DEF-21 is not retested here, because `image-scan` runs only on `main` and the
nightly schedule.

*Update 2026-12-07.* The table still keeps the state of cycle 2. DEF-21: `image-scan` passed in the nightly run
47639759288 on `main` (2026-12-06, a974747). DEF-22: the secret `NVD_API_KEY` is set (2026-12-07); in the nightly
run 47814542451 (2026-12-07) Dependency-Check completes and fails on dependencies with CVSS 7.0 or higher, so the
environment cause is gone and the findings themselves are open (not triaged). DEF-24 and DEF-25 are unchanged.

**DEF-24.** Found while drawing the state-transition table of the verification job: `CancelVerificationButton`
renders only for QUEUED, `cancelVerification` answers 409 `VERIFICATION_NOT_CANCELLABLE` for a started job, and the
reference data describe CANCELLED as "cancelled by a user while it was queued; never started". The UX specification
(section 5.8, Running row; `docs/ux/diagrams/status-lifecycle.mmd`) still offers cancelling a running job. The system
is consistent; the specification is not. `docs/ux` belongs to the writing role, so this work does not change it.

**DEF-25.** The system test failed in cycle 1 on this host with `POST /projects/1/snapshots` → 422
`SNAPSHOT_NOT_IN_FOLDER`. A rerun gave the same result; a second rerun with `TMPDIR` under `$HOME` too, because
`/Users/andrei` has mode 750 inside the colima VM. The CI job `system` runs the same script on Linux, where it
passed on `main` in the nightly run 47006614567 (failed jobs of that run: java, web, image-scan, dependency-scan).
Changing the permissions of the home folder was not an option (a security setting of the owner's machine).

**DEF-26.** Found in the SC2 walkthrough on the compose stack: right after the start, with no other job in the
queue, the progress page said "Waiting for a free worker. 1 verification ahead." The contract defines
`queuePosition` as "position in the worker queue of all projects, 1 = next", and `qopt-api` computes it as the
number of earlier queued jobs plus one; `VerificationProgress.tsx` printed the position itself. The component tests
encoded the same reading (position 1 asserted as "1 verification ahead"). Fix: the page shows position − 1 jobs
ahead; the tests now expect "0 verifications ahead." for position 1 and "2 verifications ahead." for position 3, and
a new test checks position 2 → "1 verification ahead." (which the old code rendered as "2 verifications ahead.").

**DEF-23.** Recorded as an environment defect because it made two runs on `main` red without a code cause; the next
nightly run reached the gate, so the runner recovered.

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
