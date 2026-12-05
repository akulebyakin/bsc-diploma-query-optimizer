# 05. Test execution report

Three cycles: cycle 0 is the recorded PetClinic system test of 2026-11-27; cycle 1 runs every suite on `main` as it
is; cycle 2 runs them again on this branch after the fixes and retests every defect of cycle 0. Numbers and charts:
[07](07-metrics.md); defects: [06](06-defect-log.md).

## 1. Summary

| | Cycle 0 | Cycle 1 | Cycle 2 |
|---|---|---|---|
| Date | 2026-11-27 | 2026-12-03 | 2026-12-03 |
| Commit | `00b68ef` (branch `feat/self-hosted-ci-runner`) | `main` 4ac0a48 | branch `docs/testing-evidence`: Java at b3d1c8e, SPA at d945579 |
| What ran | manual exploratory system test on PetClinic (4 runs, 7 verifications) | Maven `verify`, SPA suites, system test, Newman, Trivy, visual check | the same, plus PIT, the UI retest and the heuristic walkthrough |
| Checks executed / failed | 19 cases mapped / 8 | 2,605 / 1 | 2,677 / 1 |
| Product defects found | 7 (DEF-01-07) | 2 (DEF-18, DEF-19, from CI on `main`) | 1 (DEF-26) |
| Other defects found | - | 1 test (DEF-20), 3 environment (DEF-21, DEF-22, DEF-25), 1 earlier environment (DEF-23) | 1 documentation (DEF-24) |
| Failures in the cycle | 8 cases | system test on this host (DEF-25) | TC-NFR-02 Trivy (DEF-21) |

**Conclusion.** No product test failed in cycles 1 and 2. The seven defects of cycle 0 are fixed and their retest
passed. The red `main` has four causes: two code findings of SonarQube (fixed here, DEF-18 and DEF-19), outdated
visual references (fixed here, DEF-20), and two environment causes the owner must fix (base images DEF-21, NVD key
DEF-22). The exit criteria are met except EX4 for two open Major environment defects, which do not affect a Must
story (section 8).

## 2. Environment

| Item | Value |
|---|---|
| Host | Apple M4 (10 cores, 32 GB), macOS 26.6.2 |
| Docker | colima 0.10.3, VM aarch64, 4 CPU, 8 GiB, Docker Engine 29.5.2 (client 29.8.0) |
| Java | Temurin 25.0.5.1, Maven 3.9.16 (wrapper) |
| Node.js | 26.8.2, npm 11.19.1; Playwright 1.65.1 (Chromium; container `mcr.microsoft.com/playwright:v1.65.1-noble` for visual references) |
| Python | 3.9.6 (scripts use the standard library only) |
| Other tools | Newman 6.2.1 (npx), Trivy 0.76.1 (container), gitleaks 8.30.1, gh 2.102.0 |
| Database | PostgreSQL 18.0 (Testcontainers and the compose stack) |
| Images | cycle 1: `qopt-*:4ac0a480c3a9` built from a clean worktree of `main`; cycle 2: `qopt-*:b3d1c8e5327f-dirty` (the tree had uncommitted documentation only) |
| CI | GitHub Actions, self-hosted runners `hetzner-ci`, `hetzner-ci-2` (ADR 0013) |

Cycle 0 environment: [PetClinic report section 2](../e2e-petclinic-2026-11-27/README.md#2-setup).

## 3. Step 0: the red `main`
`gh run list --workflow ci --branch main` and `gh run view <id> --log-failed`, read before cycle 1; excerpts in
[evidence/cycle-1/ci-main-diagnosis.txt](evidence/cycle-1/ci-main-diagnosis.txt).

| | Run | Notes |
|---|---|---|
| Last green run on `main` | 46486622580 (push, 2026-11-30 18:39, 816aa08) | |
| Last red run on `main` | 47006614567 (nightly, 2026-12-03 00:50, 6a38ace) | failed jobs: java, web, image-scan, dependency-scan; `system` passed |
| Runs on `main` while this work started | 47129410452, 47129413570 (merges of PRs 256, 257) | queued and pending; not part of the analysis |

| Cause (run 47006614567 unless noted) | Kind | Action |
|---|---|---|
| SonarQube gate `qopt-overall`: reliability C, 3 bugs (java:S5998 `AssistantAnswer.java:131`, java:S2259 `AssistantRepository.java:53, 63`) | code | fixed in a separate commit, 2687c38 (DEF-18, DEF-19); the new unit test failed with `StackOverflowError` before the fix. PR 258 fixed the same findings on `main` meanwhile (b03bcc0); the merge kept that version, and both tests pass with it |
| 14 visual comparisons of SCR-07 and SCR-09 (adaptive suite, nightly) | test references | remade in a separate commit, 3975617 (DEF-20) |
| Trivy: HIGH findings with a fix in all 5 images (Alpine `openssl`, `busybox`; `httpcore5-h2`) | environment (base images) | recorded, not changed (DEF-21); reproduced locally on `main` and on this branch |
| Dependency-Check: `Invalid API Key, length of 0` | environment (secret) | recorded (DEF-22); the owner sets `NVD_API_KEY` |
| Runs 46678024443, 46687486514: `no SonarQube server at http://127.0.0.1:9001` (Maven build succeeded) | environment (runner) | recorded (DEF-23); recovered by run 47006614567 |

Not changed, as required: runner speed, caches, job parallelism. The only edit of `ci.yml` is its header comment
(80 % JaCoCo gate, as in `pom.xml`).

## 4. Cycle 0: PetClinic system test (2026-11-27, recorded)
Not rerun. The report records 4 runs (baseline, D1-D3), 7 verification attempts (2 IMPROVES, 2 INCONCLUSIVE,
3 REFUSED) and 7 defects. Its results are mapped onto 19 catalogue cases where the report shows them: 11 PASS
(capture, masking, code location, N+1 and full-scan detection, index suggestions, verification, accept), 8 FAIL
(E2E-1 to E2E-7). Field "Cycle 0" of each case cites the report section.

## 5. Cycles 1 and 2

| Suite and command | Cycle 1 (`main`) | Cycle 2 (branch) |
|---|---|---|
| `./mvnw -B -ntp verify` (unit, property, integration, JaCoCo gate, Checkstyle, SpotBugs) | 996 unit + 671 integration, 0 failed, 0 skipped; 15:34 min ([summary](evidence/cycle-1/maven-summary.txt)) | 997 + 687, 0 failed, 0 skipped; 11:12 min ([summary](evidence/cycle-2/maven-summary.txt)) |
| JaCoCo aggregate, lines / branches | 95.3 % / 86.6 % | 95.3 % / 86.6 % |
| `npm run verify` (format, lint, types, contract types, Vitest, production check, demo build, Playwright) | passed: 500 component, 202 e2e, 415 skipped on macOS ([summary](evidence/cycle-1/web-summary.txt)) | passed after the DEF-26 fix: 501 component, 202 e2e ([summary](evidence/cycle-2/web-summary.txt)) |
| `npm run test:coverage` lines / branches | 98.40 % / 92.95 % | 98.38 % / 93.04 % |
| `npm run build:demo && npx playwright test` (JSON report) | 202 passed, 0 flaky, 122.8 s | 202 passed, 0 flaky, 121.7 s |
| `scripts/docker/build-images.sh && scripts/system/system-test.sh` | build 193 s; test: 3 passed, 1 failed, 3 not run; rerun: same; rerun with `TMPDIR` under `$HOME`: same ([log](evidence/cycle-1/system-test.txt)) → environment (DEF-25); the CI job `system` passed on `main` (run 47006614567) | CI job `system` of the pull request (section 3 of the pull request description) |
| Newman (`scripts/testing/api/run-newman.sh`) | 64 requests, 232 assertions, 0 failed, 18.8 s; repeated: 63 requests, 231 assertions, 0 failed | 64 requests, 232 assertions, 0 failed, 19.2 s |
| Trivy (`scripts/ci/scan-images.sh <images>`) | 5 of 5 images with HIGH findings that have a fix, 0 CRITICAL ([summary](evidence/cycle-1/trivy-summary.txt)) | same ([summary](evidence/cycle-2/trivy-summary.txt)) |
| Visual references in the Playwright container | 14 failed, 28 passed (DEF-20) | 42 passed after the update ([log](evidence/cycle-2/visual-snapshots.txt)) |
| PIT (verdict, replay, worker) | - | 1,230 mutations, 1,196 killed; 99.0 %, 97.7 %, 95.4 %; 2:43 min ([summary](evidence/cycle-2/pit-summary.txt)) |
| Catalogue (60 cases) | - | 57 PASS, 1 FAIL (TC-NFR-02, DEF-21), 2 NOT EXECUTED (TC-AUTH-01: system test on CI; TC-NFR-01: k6 not rerun) |

**Failures and their classification.** Each failure was recorded, run once more, and classified:
- System test, cycle 1: real failure of the script on this host, reproduced twice; cause environment (DEF-25).
- Visual references: real, deterministic (same 14 in CI and locally); cause outdated references (test, DEF-20).
- Trivy: real, deterministic; cause base images (environment, DEF-21).
- No flaky test in either cycle (Playwright reports 0 flaky; no Maven test failed).

**A stale report seen and excluded.** In cycle 2 the Surefire folder of `qopt-worker` held a report of `AssistantIT`
from a targeted run made during the DEF-18 fix (without the Docker variables, so it errored). Maven's own run had
`AssistantIT` pass under Failsafe; the stale file was left out of the cycle data. The same mechanism explains the
`qopt-platform` counts in `test-summary.py` (observation in [06](06-defect-log.md)).

**Tests added in cycle 2** ([04](04-test-design.md)): `DatabaseRulesIT.recommendationStatusFollowsOnlyTheAllowedTransitions`
(12), `SuggestionsApiIT.rejectReasonBoundariesCountTheTrimmedText`, `ProjectsApiIT.aNameOfExactly100CharactersIsAccepted`,
`ProblemsApiIT.pageSizeAtTheLimitsIsAccepted` (2), `AssistantAnswerTest.aRewriteWithALiteralOfTheMaximumLengthIsCheckedWithoutStackOverflow`,
and one component test for DEF-26 in `VerificationPage.test.tsx`. All passed in cycle 2.

## 6. Retest of E2E-1 to E2E-7 on `main`
Following [`manual-check-2026-11-30.md`](../e2e-petclinic-2026-11-27/manual-check-2026-11-30.md) section 3, on the
compose stack of the `main` images (4ac0a480c3a9) seeded by the Newman collection (PetClinic-shaped batches, the
20,000-owner copy). The PetClinic D1-D3 scenario with the 900,000-row data was not rerun; the checks that need it are
covered by the automated tests named in the last column.

| Defect | Check (manual-check section 3) | Result | Evidence |
|---|---|---|---|
| E2E-1 | N+1 problem and suggestion answer 200; the change is code; the pane shows the suggestion | PASS | Newman "N+1 problem/suggestion written by the worker (E2E-1)"; UI `e2e-1-n-plus-one-problem.png` ("@BatchSize(size = 32)"); `WorkerWrittenNPlusOneIT` |
| E2E-2 | `fetch first ?` and `= any (?)` are replayed | PASS (automated) | `ReplayIT.indexVariantWithPaginationAndAnyArrayNeedsNoValuesFromTheCaller`, `ParameterSynthesizerPlanTest`, `ColumnInferenceEdgeCasesTest` in cycles 1 and 2; not on the stack (its batches have no paged query) |
| E2E-3 | the stored evidence has `shapes`; an atypical last execution does not refuse the run | PASS | the collection sends a match-all search last; verification 1 ended DONE / IMPROVES; evidence `shapes` = prefix shape, `executions` 2 of `recordedExecutions` 3 (read from `verification_run.evidence`) |
| E2E-4 | an unknown problem and an unknown suggestion's Verify page show an error, not an empty pane | PASS | UI `e2e-4-unknown-problem.png`, `e2e-4-unknown-suggestion-verify.png` ("Page not found ... Back to Problems"); 5xx with reference: `VerifyPage.test.tsx`, `VerificationPage.test.tsx` |
| E2E-5 | header "Workload: recorded requests of the query on database copy ..." | PASS | UI `e2e-5-7-verification-result.png` |
| E2E-6 | one index suggestion per DDL, "and 1 more" | PASS | Newman "Index suggestions: one per index (E2E-6)"; UI `e2e-6-7-suggestions.png` (listed once, problems 3 and 2) |
| E2E-7 | "Speedup (geometric mean)" = 1 / ratio = the list's speedup; breadcrumb without "the application"; I-05 without "plan" | PASS | UI: 10.1x shown, 1 / ratio = 10.13, the list shows 10.1x; breadcrumb "retest-… › Project settings"; I-05 text: `ProblemTextsTest` |

UI evidence: [evidence/cycle-2/retest/](evidence/cycle-2/retest/) (`results.json`: 10 of 10 checks passed, the
script `retest-ui.mjs` and 6 screenshots). The first attempt of the script failed 2 of 9 checks because of the
script, not the product: the administrator lacks the Developer role for the Verify page (the page correctly showed
"Access denied"), and a breadcrumb selector was wrong; both were fixed in the script and the run repeated on a fresh
stack.

## 7. Execution order by risk
Cycle 2 ran in the order of [01](01-test-plan.md) section 6.1: the smoke cases and P1 areas first (verdict,
replay, shared contracts, access control; Maven `verify` and the Newman collection), then P2 (detection, job life
cycle, scans), then P3/P4 (texts, accessibility, layout; Playwright suites, visual references, walkthrough). Time by
priority is not separable in automated suites that run together; the number of cases per priority and the defects
found are in [07](07-metrics.md) section 7.

## 8. Entry and exit criteria

| Criterion | Met | Evidence |
|---|---|---|
| EN1 commit recorded | yes | section 1 |
| EN2 compile and `npm ci` | yes | first steps of every run |
| EN3 Docker, versions | yes | section 2 |
| EN4 cases reviewed, validator passes | yes | `check-test-cases.py`: 60 cases, 0 problems; expected results checked against OpenAPI (two corrections: `startVerification` answers 201, the suggestion has `change`/`diff`, not `ormChanges`) |
| EN5 red CI diagnosed | yes | section 3 |
| EX1 all P1 and smoke cases executed and passed | yes, with one exception | 23 P1 cases: 22 PASS; TC-AUTH-01 (smoke, system test) is NOT EXECUTED on this host and taken from the CI job `system` of the pull request |
| EX2 0 failed automated tests, flaky ones classified | yes | section 5 |
| EX3 coverage gates | yes | Java 95.3 % (every module ≥ 80.6 %), SPA 98.4 % |
| EX4 no open Critical or Major defect in a Must story | yes for Must stories; 2 Major environment defects open | DEF-21, DEF-22 (NFR5 scans), owner decision |
| EX5 every E2E defect retested | yes | section 6 |
| EX6 every Must story and NFR traced | yes, NFR1 without a case | [02](02-traceability.md) section 3 |

## 9. Reproduction and artifacts

Commands of the recorded cycles (`S` = a local folder with the copied reports; the cycle files are committed):

```bash
python3 scripts/testing/qa-metrics.py collect --cycle 0 --label "PetClinic exploratory system test (recorded)" \
  --commit 00b68ef --date 2026-11-27 --manual executed=19,failed=8,notExecuted=41 --extra '{...}'
python3 scripts/testing/qa-metrics.py collect --cycle 1 --label "main as is" --commit 4ac0a48 --date 2026-12-03 \
  --durations java=934,vitest=17,playwright=123,systemTest=89,imageBuild=193,newman=19 \
  --java-root $S/c1raw --jacoco $S/c1raw/jacoco.csv --web-coverage $S/c1raw/web-coverage-summary-c1.json \
  --vitest files=43,tests=500,failed=0 --playwright $S/c1raw/playwright-c1.json --system passed=3,failed=1 \
  --newman docs/testing/qa/metrics/newman-cycle-1.json
python3 scripts/testing/qa-metrics.py collect --cycle 2 --label "this branch after fixes" --commit d945579 \
  --date 2026-12-03 --durations java=672,vitest=17,playwright=122,newman=19,pit=164,imageBuild=51 \
  --java-root $S/c2raw --jacoco $S/c2raw/jacoco.csv --web-coverage $S/web-coverage-summary-c2b.json \
  --vitest files=43,tests=501,failed=0 --playwright $S/playwright-c2.json \
  --newman docs/testing/qa/metrics/newman-cycle-2.json --pit $S/pit/qopt-*/target/pit-reports/mutations.xml \
  --manual executed=58,failed=1,notExecuted=2
python3 scripts/testing/qa-metrics.py ci --limit 30
python3 scripts/testing/qa-metrics.py report
```

Artifacts: [evidence/cycle-1/](evidence/cycle-1/) (Maven and web summaries, system test log, Trivy summary, CI
diagnosis), [evidence/cycle-2/](evidence/cycle-2/) (summaries, PIT, Trivy, visual references, the UI retest, the
heuristic screens), [metrics/](metrics/) (cycle files, CI history, Newman summaries, charts). Raw Surefire/Failsafe
XML (about 67 MB per cycle) are not committed; the counts per module are in the cycle files. In CI the HTML reports
are kept as artifacts of each run (`java-test-reports`, `web-coverage-html`, `playwright-report`).

Checks before the pull request: `python3 -m unittest discover -s scripts/testing -p 'test_*.py'` (all pass),
`check-test-cases.py` (0 problems), relative links of `docs/testing/` checked by a script (0 broken), gitleaks with
`.gitleaks.toml` on the branch (0 findings), `python3 scripts/ci/check_attribution.py --pr <number>` (passed).

## 10. Limitations
- One host; the system test could not run on it (DEF-25), so its cycle-2 result comes from CI.
- The PetClinic scenario of cycle 0 was not rerun with its 900,000-row data; E2E-2 was retested by automated tests
  only.
- The load test was not rerun (TC-NFR-01).
- The UI retest and the walkthrough are scripted; a person would see more (and differently).
