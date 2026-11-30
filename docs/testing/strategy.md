# Testing strategy

Scope: the whole repository: the collector (`qopt-protocol`, `qopt-collector-core`, the Spring Boot 3 and 4
starters), the statistics (`qopt-verdict`), the replay engine (`qopt-replay`), the services (`qopt-api`,
`qopt-ingest`, `qopt-worker`, with `qopt-service-commons`) and the migration job (`qopt-migrate`) with their
PostgreSQL database, and the React SPA (`qopt-web`). `qopt-platform`, the single application the services replaced,
was removed in step B11; sections 6 to 13 keep its measurements as dated records. How to run each kind of test: [`README.md`](README.md). Every
number in this document comes from a run recorded in section 8; nothing is estimated.

## 1. Goals
The tests have to show three things that the thesis relies on:
1. The **core logic is correct**: N+1 and missing-index detection, suggestion generation, the statistical validation
   of a suggestion (minimum runs, interval, verdict rules) and the replay protocol. A wrong verdict here would make
   the evaluation of the research question meaningless.
2. The **system works end to end**: the database enforces its rules, the API enforces the roles of UX specification
   section 3.3, a requested verification is executed asynchronously and reaches a final status, and the SPA lets
   the three user scenarios SC1-SC3 be completed.
3. The suite is **trustworthy**: no flaky tests, no skipped tests, coverage and static analysis enforced by the
   build, and the strength of the core tests measured by mutation testing rather than assumed from coverage.

## 2. Test types and the pyramid

| Level | What | Tool | Count (section 8) | Runs in |
|---|---|---|---|---|
| Unit | pure logic of every module, with external boundaries mocked | JUnit 5 (Jupiter 6.0), AssertJ, Mockito | 745 Java tests, of which property-based below | `./mvnw test`, CI `java` |
| Property-based | invariants of the verdict, the detectors, fingerprints, the index advisor and the replay protocol | jqwik 1.9.3 | 8 `*PropertiesTest` classes | `./mvnw test` |
| Component | SPA forms, tables, guards, interceptor, loading and error states, rendered with the real query client and the mock API at the network boundary | Vitest 3, Testing Library, MSW | 372 | `npm run test:coverage`, CI `web` |
| Contract | the mock API and the backend against `docs/api/openapi.yaml` | Vitest + Ajv (SPA), JUnit + own schema check (backend) | 92 checks (SPA) + 2 tests (backend) | both suites |
| Integration | PostgreSQL through Testcontainers: migrations, constraints, triggers, procedure, views, roles, masking; ingest, analysis, verification and the asynchronous workflow | JUnit 5, Testcontainers 2.0, Spring Boot test | 170 Java `*IT` | `./mvnw verify`, CI `java` |
| API (web layer) | 401/403 for every role and action, validation errors, error format | Spring `@WebMvcTest`, MockMvc | part of the unit count | `./mvnw test` |
| End-to-end | SC1, SC2, SC3, error paths, accessibility in a real browser against the demo build | Playwright 1.65, page objects | 27 | `npm run test:e2e`, CI `web` |
| Mutation | strength of the core unit tests | PIT 1.30.2 | section 6 | on demand, CI `mutation` on `main` |
| Load | ingest and API reads through the proxy under 20 concurrent clients, stress up to 400, virtual threads on and off | k6 1.0.0 | one run per mode | locally, `docs/testing/load/` |
| Static analysis | style and defect patterns | Checkstyle 12.3.1, SpotBugs 4.9.3, ESLint 9 (zero warnings) | 0 findings | `./mvnw verify`, `npm run lint` |
| Quality gates | overall code quality, dependency and image vulnerabilities, licences | SonarQube Community 26.10, OWASP Dependency-Check 13.0.0, npm audit, Trivy 0.76.1, license-maven-plugin 2.9.0 | section 13 | CI `sonar`, `dependency-scan`, `image-scan` |

The shape is a pyramid: about 1 100 fast tests without Docker or a browser (745 Java unit, 372 component), 170
integration tests that need Docker, and 27 browser tests. Each layer checks what the layer below cannot: the unit
tests the rules, the integration tests the database and the wiring, the end-to-end tests the user's path through
the screens.

## 3. Tools and why they were chosen
- **JUnit 5 Jupiter, AssertJ, Mockito**: already the standard of the Spring Boot stack (ADR 0007); AssertJ gives
  readable failure messages; Mockito only at boundaries (section 4).
- **jqwik**: property-based testing on the JUnit Platform, so it runs in the same Surefire run and reports. 1.9.3
  and not 1.10.x: the 1.10 line prints a message addressed to automated agents into every test log; the reason is
  in the root `pom.xml`. Every property declares a fixed seed so a failure reproduces.
- **PIT**: the standard mutation tool for the JVM, works with JUnit 5 through `pitest-junit5-plugin`, not bound to
  the build lifecycle because of its run time.
- **Testcontainers with PostgreSQL 18.0**: the same database version and the same role setup as production
  (`docs/database/security.md`): the container superuser only runs `01_roles.sql`, Flyway migrates as `app_admin`,
  each service connects with its own role (`qopt_api`, `qopt_ingest`, `qopt_worker`). An in-memory database would not have the triggers, the procedure, the
  masking functions or the column rights that these tests check.
- **Spring `@WebMvcTest` and MockMvc**: the web layer with the real security configuration but without a database,
  so the role matrix runs in seconds.
- **Vitest, Testing Library, MSW**: Vitest shares the Vite configuration of the SPA; Testing Library queries by role
  and name, as a user and a screen reader would; MSW mocks at the network level, so the API client, interceptor and
  query client under test are the real ones.
- **Playwright with page objects**: one browser engine (Chromium) against the production build with the mock API;
  page objects (`qopt-web/e2e/pages/`) keep the scenarios readable and the selectors in one place.
- **k6**: a small script, runs in a container, exports a JSON summary that can be committed.
- **JaCoCo and V8 coverage**: the native coverage of each runtime; JaCoCo fails the build below 80% of lines per
  module (raised from 70% in step B11), V8 below 70%.
- **Checkstyle, SpotBugs, ESLint**: defect patterns and consistency without reformatting the code base.

## 4. What is mocked and why
| Mocked | Where | Why |
|---|---|---|
| JDBC (`Connection`, `JdbcTemplate`, repositories) | unit tests of the replay parameter synthesis, `AnalysisService`, `SnapshotService`, the verification worker | the database is an external boundary; its real behaviour is checked by the `*IT` classes |
| Services behind the controllers | `@WebMvcTest` tests (role matrix, validation, contract) | these tests check the web layer: security, validation, status codes, error format |
| The replay runner, spec loader and copy folder | `VerificationWorkerTest` | boundaries of the worker; the real replay runs in `VerificationWorkflowIT` |
| The HTTP API of the SPA | component and e2e tests (MSW) | the platform does not serve the SPA contract yet (ADR 0011); the mock is itself checked against the contract |
| Time and randomness | fixed seeds (verdict bootstrap, replay order and parameters, jqwik), no wall clock in assertions | determinism (FIRST: repeatable) |

Never mocked: the class under test; the security configuration; the database in integration tests; Flyway.

## 5. Fixtures and test data
- **Java**: `AbstractPostgresIT` starts one PostgreSQL container per JVM, sets it up like production and truncates
  the tables before every test, so tests share no state. Builders and fixture classes: `TestBatches` (ingest
  batches shaped like Spring PetClinic), `SpikeBatches`, `TestPlatformUsers` (one user per role, test-only
  password), `AbstractVerificationIT` (a project with a recommendation and a snapshot, a replay-shaped result),
  `verification/owners-copy.sql` (20 000 generated rows for the real replay), `petclinic-shaped.sql` (replay).
- **Database copies** for the replay are made in the test with `pg_dump -Fc` from a throwaway database.
- **SPA**: the mock API serves synthetic Spring PetClinic data (`qopt-web/src/mocks/`); every store is reset after
  each test (`src/test/setup.ts`); `renderApp(route, { as })` renders the whole app as a given demo user.
- **Credentials**: Testcontainers passwords are random per run; test users have test-only passwords written in the
  test code and marked as such; no `.env` or real key is read by any test; gitleaks scans the history in CI.

## 6. Mutation testing
PIT 1.30.2 with the default mutators, 4 threads, `*IT` excluded. Targets: all of `qopt-verdict`; in `qopt-replay`
the measurement, parameter and workload-SQL classes (not `snapshot` and `Verifier`, which need Docker); in
`qopt-worker` the analysis logic (detector, advisors, SQL rewriting, predicates, plan parser, service), not the
JDBC, repository and controller classes; until step B5 the same classes lived in `qopt-platform`, where the results
below were measured. Command:

```bash
./mvnw -B -ntp -pl qopt-verdict,qopt-replay,qopt-worker -am test-compile org.pitest:pitest-maven:mutationCoverage
python3 scripts/testing/mutation-summary.py
```

Result on the combined tree 15a77b7 (2026-11-24, run time 2:12 min); "before" is the same configuration on `main`
47e2a1c, run by the coding role for PR #140:

| Module | Mutations | Killed after | Score before | Score after | No coverage after | Test strength after | Line coverage of mutated classes after |
|---|---|---|---|---|---|---|---|
| qopt-verdict | 200 | 198 | 90% | **99.0%** | 0 | 99.0% | 175/181 (97%) |
| qopt-replay (pure classes) | 602 | 590 | 56% | **98.0%** | 0 | 98.0% | 760/780 (97%) |
| qopt-platform (analysis logic) | 339 | 326 | 76% | **96.2%** | 0 | 96.2% | 559/571 (98%) |

The 27 surviving mutants were inspected and are equivalent or unobservable, for example: negating both resampled
means in `BcaBootstrap.resampledMean` leaves their ratio unchanged; the mean check in
`VerdictCalculator.requireNoOverflow` is redundant because an infinite mean always makes the variance non-finite;
removing the park or spin in `RoundTripMeter` changes how time is spent, not the computed values; initial-capacity
mutants; `end < 0` against `end <= 0` where the index can never be 0. The full list is in PR #140. HTML reports:
`qopt-*/target/pit-reports/index.html`.

## 7. Coverage per module
Baseline: `main` at 47e2a1c before this work, measured with JaCoCo 0.8.13 started from the command line (unit and
integration tests) and `npx vitest run --coverage`. After: the combined tree of all testing pull requests (section
8), from the reports written by `./mvnw verify` and `npm run test:coverage`.

| Module | Lines before | Lines after | Branches after |
|---|---|---|---|
| qopt-protocol | 95.3% (41/43) | 95.3% (41/43) | 88.9% (16/18) |
| qopt-collector-core | 91.0% (534/587) | 91.0% (534/587) | 80.1% (346/432) |
| qopt-spring-boot3-starter | 80.3% (102/127) | 80.3% (102/127) | 70.8% (34/48) |
| qopt-spring-boot4-starter | 80.3% (102/127) | 80.3% (102/127) | 70.8% (34/48) |
| qopt-verdict | 97.2% (176/181) | 100.0% (181/181) | 98.9% (91/92) |
| qopt-replay | 88.6% (991/1119) | 94.0% (1052/1119) | 91.0% (598/657) |
| qopt-platform | 95.0% (2439/2568) | 95.6% (2525/2642) | 82.7% (1124/1359) |
| **Java, all modules** | 92.3% (4385/4752) | **94.1% (4543/4826)** | 84.7% (2249/2654) |
| **qopt-web (SPA)** | 27.9% (1377/4935) | **98.88% (4800/4854)** | 93.29% (1335/1431) |

Notes: the platform has more lines after because of the verification job (ADR 0012). The SPA denominator changed
because `src/test/**` (helpers) and `src/main.tsx` (starts the service worker, runs in every e2e test) are no longer
counted; `src/mocks/**` and generated `*.gen.ts` were excluded before and still are. The SPA line figure varies
between 98.88% and 98.94% across runs because a few branches depend on timing (whether a loading skeleton
appears). Both gates (70% of lines) pass with a wide margin; the gate is a floor, not the target.

## 8. Runs behind the numbers and stability
All on one machine (Apple M4, macOS, Temurin 21.0.5, Node.js 26, Docker through colima 4 CPU / 8 GiB), 2026-11-24.
GitHub Actions did not start any job on the repository that day (billing message on every run, also on `main`),
so the CI workflow was checked by running its commands locally.

| Run | Tree | Java (`./mvnw verify`) | SPA (`npm run verify` + `npm run test:coverage`) |
|---|---|---|---|
| Stability 1 | 15a77b7 (all testing branches merged) | 915 tests, 0 failed, 0 skipped, 2:11 min | 372 component + 27 e2e passed |
| Stability 2 | same | 915 tests, 0 failed, 0 skipped, 2:12 min | 372 + 27 passed |
| Stability 3 | same | 915 tests, 0 failed, 0 skipped, 2:11 min | 372 + 27 passed |

Java tests per module (run 3):

| Module | Unit tests (*Test) | Integration tests (*IT) | Failed | Skipped |
|---|---|---|---|---|
| qopt-collector-core | 48 | 0 | 0 | 0 |
| qopt-platform | 402 | 165 | 0 | 0 |
| qopt-protocol | 3 | 0 | 0 | 0 |
| qopt-replay | 157 | 3 | 0 | 0 |
| qopt-spring-boot3-starter | 23 | 1 | 0 | 0 |
| qopt-spring-boot4-starter | 23 | 1 | 0 | 0 |
| qopt-verdict | 89 | 0 | 0 | 0 |
| **Total** | **745** | **170** | **0** | **0** |

Instability found and fixed before these runs (section 9.2): one test of the SPA depended on another pull
request's mock rules; two SPA tests failed in two of three earlier runs when the Java build ran at the same time.
No test is skipped, ignored or marked as expected to fail (`@Disabled`, `.skip`, `.only`, `fixme`: none).

## 9. Real defects found by the tests
Only defects with a failing test or a recorded finding and a fixing commit are listed.

### 9.1 Defects in the product
| # | Defect | Found by | Fix |
|---|---|---|---|
| 1 | Registering a database copy with `QOPT_SNAPSHOT_DIR=.` (or `./`, `dumps/..`) ended in a `NullPointerException` (HTTP 500) instead of V-16, because the resolved file had no parent | SpotBugs `NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE`; reproduced by `SnapshotServiceFolderTest` (3 failures) | d716590 (PR #135) |
| 2 | The mock API answered `GET /roles` and `DELETE /session` to a guest, although the contract requires a session | SPA contract test, guest check (`contract.test.ts`) | 5211861 (PR #134) |
| 3 | A dialog opened within 50 ms after navigation lost its focus to the page title (keyboard and screen reader users would be moved out of the dialog) | `VerificationPage.test.tsx` failed in a loaded full run; cause found in `AppShell.useFocusOnNavigate`. Not reproduced in isolation (0 of 12 stressed runs), so the fix rests on the failure output and the code | daf5c8d (PR #130) |
| 4 | Accessibility faults: invalid `autocomplete` on the e-mail field, forms without unique names, targets under 24 px, focus lost on a fast Escape after opening the problem pane, a mislabelled landmark | `AccessibilityTest` (IBM Equal Access engine, issue #63; removed with the retired pages' check, ADR 0015) | 3a6a0fb |
| 5 | Fingerprinting a statement with a long `IN (?, ?, ...)` list threw `StackOverflowError` (from 1 000 placeholders with the default thread stack; 20 000 with `-Xss8m`) in `qopt-ingest` and `qopt-worker`; the same recursion for long string constants and quoted identifiers in `FilterPredicates` and `NPlusOneAdvisor` | SonarQube rule S5998 (step B15); reproduced by `StatementFingerprintsTest`, `FingerprintsTest` and `FilterPredicatesTest` (50 000 placeholders, 100 000 characters), which failed before the fix | possessive quantifiers (step B15 pull request) |
| 6 | `VerificationRepository.claimNext()` called the `@Transactional` overload on `this`, so it ran without the transaction (and without the row lock lasting until the status update) | SonarQube rule S2229 (step B15) | `@Transactional` on the overload (step B15 pull request) |
| 7 | `lz4-java` 1.11.2 (CVE-2026-106451) and `snappy-java` 1.1.10.7 (CVE-2026-108106, CVE-2026-93451), HIGH, in the `qopt-ingest` and `qopt-worker` images through `kafka-clients` | Trivy image scan (step B15) | versions pinned in the root `pom.xml` (step B15 pull request) |

### 9.2 Defects in the tests themselves
| # | Defect | How it showed | Fix |
|---|---|---|---|
| 1 | The privacy check of the collector looked for "4111" anywhere in the output and matched timestamps | one failed full `verify` (issue #63 session) | 263906b |
| 2 | A component test used `GET /roles` as "a call that always succeeds"; after defect 9.1-2 it needed a session | failed only when PRs #130 and #134 were combined | 46a0509 |
| 3 | The problems table test pressed the next arrow key before the focus moved (the table moves it in the next animation frame) | failed in 2 of 3 full runs next to the Java build | 14005a1 |

The unit, property and mutation work on the core logic (PRs #138-#140) found no defect: every failure while writing
those tests was a wrong expectation, checked against the code and the ADRs before the test was changed. One
property documents a real asymmetry of the ADR 0006 rule: swapping before and after mirrors IMPROVES and REGRESSES,
but NEUTRAL can become INCONCLUSIVE, because the neutral zone [0.95, 1.05] is not symmetric on the log scale
(1/0.95 = 1.0526).

## 10. Criterion map
The university criterion "Automated tests: unit and integration tests, coverage control"
(`docs/university/diploma-application.md`), broken into the parts the owner asked for (issues #112-#126).

| Requirement | Implemented in | Issue / PR |
|---|---|---|
| Unit tests: N+1 detection | `qopt-worker/src/test/java/.../analysis/NPlusOneDetectorTest.java`, `NPlusOneDetectorPropertiesTest.java` | #114, #115 / #138, #139 |
| Unit tests: missing index detection and index advice | `.../analysis/IndexAdvisorTest.java`, `IndexAdvisorPropertiesTest.java`, `FilterPredicatesTest.java`, `PlanParserTest.java` | #114, #115 |
| Unit tests: suggestion generation | `.../analysis/NPlusOneAdvisorTest.java`, `IndexAdvisorTest.java`, `AnalysisServiceTest.java`, `FingerprintsTest.java`, `FingerprintsPropertiesTest.java`; `qopt-service-commons` `StatementFingerprintTest.java` | #114, #115 |
| Unit tests: statistical validation (minimum runs, interval, verdict rules) | `qopt-verdict/src/test/java/.../verdict/` (`VerdictRuleTest`, `InputValidationTest`, `StatsTest`, `BcaBootstrapTest`, `WorkedExamplesTest`, `SimulationTest`, `DeterminismTest`, `VerdictPropertiesTest`, `StatsPropertiesTest`) | #114, #115 |
| Unit tests: replay logic | `qopt-replay/src/test/java/.../replay/` (`MeasurementProtocolTest`, `MeasurementPropertiesTest`, `ColumnInferenceTest`, `ParameterInferencePropertiesTest`, `ParameterSynthesizerPlanTest`, `LikePatternsTest`, `NPlusOneSqlTest` and the new unit tests of #138) | #114, #115 |
| Edge cases, FIRST, no shared state, Mockito only at boundaries | the classes above; sections 4 and 5 | #114 |
| Integration: Flyway migrations from an empty database | `DatabaseRulesIT.everyMigrationFileIsAppliedFromAnEmptyDatabase`, `SchemaMatchesDocumentationIT`, `PlatformApplicationIT` | #117 / #128 |
| Integration: constraints | `ConstraintsIT`, `DatabaseLogicIT` | #117 |
| Integration: triggers | `DatabaseLogicIT`, `DatabaseRulesIT` (updated_at, fixed kind, history, audit columns) | #117 |
| Integration: `complete_analysis_run` | `DatabaseRulesIT` (normal path, other project), `DatabaseLogicIT` (unknown run) | #117 |
| Integration: views | `DatabaseRulesIT` (`v_problem_list`), `DatabaseLogicIT` (`v_verification_summary`, `v_user_account_masked`, materialized view) | #117 |
| Integration: roles and column privileges | `DatabasePrivilegesIT`, `DatabaseAccountIT`, `DatabaseRulesIT.readRoleSeesOnlyNonPersonalColumnsOfUserAccount` | #117 |
| Integration: masking | `DatabaseRulesIT` (mask functions on unusual input), `DatabaseLogicIT` | #117 |
| API tests: validation errors and error format | `ProjectApiValidationTest`, `AnalysisApiValidationTest`, `IngestControllerTest` | #118 / #129 |
| API tests: 401 and 403 for each role of UX spec 3.3 | `RoleAccessMatrixTest` (18 actions x 5 roles), `EndpointSecurityTest` | #118 / #129 |
| Configuration: starter off by default, auto-configuration conditions | `QoptAutoConfigurationTest`, `QoptAutoConfigurationConditionsTest` (both Boot lines), `QoptStarterIT` | #119 / #131 |
| Asynchronous workflow: start a verification, reach a final status | `VerificationWorkflowIT` (DONE with verdict; REFUSED), `VerificationWorkerTest`; job: `VerificationWorker` (ADR 0012) | #119 / #131 |
| UI component tests (forms, problems table filter and sort, interceptor, role guards, loading and error states) | `qopt-web/src/**/*.test.ts(x)` (32 files), e.g. `SignInForm.test.tsx`, `FilterBar.test.tsx`, `ProblemsTable.test.tsx`, `interceptor.test.ts`, `guards.test.tsx`, `ProblemsPage.test.tsx` | #123 / #130 |
| Playwright e2e SC1, SC2, SC3, error path, page objects | `qopt-web/e2e/sc1-connect-application.spec.ts`, `sc2-problem-to-result.spec.ts`, `sc3-decision.spec.ts`, `errors.spec.ts`, `e2e/pages/` | #124 / #132 |
| Contract tests against `docs/api/openapi.yaml` | `qopt-web/src/mocks/contract.test.ts` (mock API, 27 operations); `OpenApiContractIT` (`qopt-api`, no difference allowed since step B11) | #120 / #134, #133 |
| Mutation testing with PIT, score reported | PIT configuration in the root and module `pom.xml`; section 6; CI job `mutation` | #116 / #140, #137 |
| Property-based testing with jqwik | 8 `*PropertiesTest` classes (verdict, stats, detector, advisor, fingerprints, measurement, parameter inference) | #115 / #139 |
| Load test with saved results | `scripts/testing/load/`, `docs/testing/load/` | #121 / #136 |
| JaCoCo >= 80% lines per module (70% until step B11), CI fails below | root `pom.xml` (`jacoco-check`, `coverage.line.minimum`), `qopt-coverage/pom.xml` | #113 / #127 |
| Vitest V8 >= 70% lines, CI fails below | `qopt-web/vite.config.ts` (`thresholds.lines: 70`) | #123 / #130 |
| HTML coverage reports as CI artifacts, summary in the job output | `.github/workflows/ci.yml` (`java-coverage-html`, `web-coverage-html`, job summaries), `scripts/testing/coverage-summary.py`, `test-summary.py`, `mutation-summary.py` | #125 / #137 |
| Linting and static analysis in CI | `config/checkstyle/checkstyle.xml`, `config/spotbugs/exclude.xml`, root `pom.xml`; `qopt-web/eslint.config.js` (`npm run lint`) | #122 / #135 |
| CI and coverage badges in the root README | `README.md`, `docs/testing/badges/` | #125 / this PR |
| One workflow: unit, integration, component, e2e on a clean runner | `.github/workflows/ci.yml`, ADR 0013 | #125 / #137 |
| No flaky tests: three runs in a row | section 8 | #126 |
| Naming `*Test` / `*IT`, Surefire and Failsafe | `scripts/testing/check-test-names.sh`, root `pom.xml` | #113 |
| SPA `*.test.ts(x)` next to the code, e2e in `e2e/` | `qopt-web/vite.config.ts` (`include`), `qopt-web/playwright.config.ts` (`testDir`) | #123, #124 |
| Documentation | `docs/testing/README.md`, this file | #112 |
| Real defects with fixing commits | section 9 | #112 |

## 11. Known gaps and why
- **Backend JSON API of the SPA contract**: `qopt-api` implements all 27 operations; since step B11
  `OpenApiContractIT` allows no difference between the served contract and `docs/api/openapi.yaml`. The end-to-end
  tests of the SPA still run against the mock API until step B12 adds the system test on the real API.
- **N+1 suggestions are not replayed by the verification job**; they end as REFUSED with a reason (ADR 0012). The
  N+1 replay itself is tested in `ReplayIT`.
- **Not unit-tested**: `SnapshotDatabase` and the `Verifier` orchestration (need Docker; covered by `ReplayIT` and
  `VerificationWorkflowIT`), JDBC repositories (covered by integration tests).
- **Starters at 80.3% lines**: the uncovered lines are servlet and MVC wiring that only runs inside a real web
  application; `QoptStarterIT` covers one such application per Boot line.
- **CI not observed on GitHub**: billing blocked every job on 2026-11-24.
- **Quality gates (step B15)**: Dependency-Check has not run yet (no NVD access in the build container; runs in CI
  with the `NVD_API_KEY` secret). The development tooling of `qopt-web` has high and critical advisories fixed only in
  new major versions of Vitest, Lighthouse and Puppeteer; the npm audit gate covers the production dependencies and
  reports the rest (section 13.1). SonarQube keeps no history between CI runs (ADR 0024).
- **Load test**: one run on one machine, everything on one host; not a capacity statement
  (`docs/testing/load/README.md`).
- **Browsers**: e2e and accessibility tests run in Chromium only.
- **Screen reader and usability checks** are manual (UX issue #64, accessibility report).

## 12. Recommendations for future work
1. Run the e2e scenarios against the real services (step B12) instead of the mock API.
2. Map N+1 suggestions to `NPlusOneChange` in the verification job and extend `VerificationWorkflowIT`.
3. Unify the API error format on Problem Details (RFC 9457), as the contract already specifies.
4. Run PIT in CI on pull requests that touch the core modules (incremental analysis), with a score threshold.
5. Add Firefox and WebKit projects to Playwright once the SPA is stable.
6. Repeat the load test with a session cookie and a larger data set, on a separate client machine.

## 13. Quality gates
ADR 0024, step B15. How to run each gate: [`README.md`, "Quality gates"](README.md#quality-gates). Thresholds are
proposals of ADR 0024, not measured targets.

### 13.1 Measured on the clean branch
2026-11-25, this container (Docker 29.9.3, Temurin 25.0.5.1), base commit 9625df2 plus the changes of the step B15
pull request.

| Gate | Command | Result |
|---|---|---|
| SonarQube gate `qopt-overall` | `./mvnw verify`, `scripts/ci/sonar-gate.sh` (SonarQube Community 26.10.0.133078, Maven Sonar plugin 5.8.0.7211) | **OK**: coverage 90.1% (lines 93.2%, branches 83.7%), duplicated lines 0.3%, 0 bugs (rating A), 0 vulnerabilities (rating A), 13 code smells, 14 651 lines of code |
| Licence report | `./mvnw org.codehaus.mojo:license-maven-plugin:aggregate-add-third-party` | **passed**: 404 third-party artifacts (all modules, test scope included), all under an allowed open-source licence: Apache-2.0 318, MIT 23, EPL-2.0 19, BSD-3-Clause 16, dual-licensed 22 (each offers Apache-2.0, EPL-2.0, BSD or CC0 as one of its licences), BSD-2-Clause 2, MPL-2.0, MIT-0, 0BSD, CC0/public domain 1 each; none paid or proprietary |
| npm audit (production dependencies) | `npm audit --audit-level=high --omit=dev` | **passed**: 0 vulnerabilities |
| npm audit (all dependencies, reported only) | `npm audit --audit-level=high` | 10 high, 2 critical, 24 moderate, all in development tools (section 11) |
| Trivy, 5 images | `scripts/ci/scan-images.sh` (Trivy 0.76.1, database of 2026-11-25 01:10 UTC) | **passed** after defect 9.1-7 was fixed: `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate`, `qopt-web` without HIGH or CRITICAL findings that have a fix; before the fix `qopt-ingest` and `qopt-worker` failed with 3 HIGH each |
| Dependency-Check | `./mvnw org.owasp:dependency-check-maven:aggregate` | **not run here**: the network of this container refuses `services.nvd.nist.gov` and `www.cisa.gov` (HTTP 403 from the proxy), no NVD key and no cached database exist; the plugin then stops with "NoDataException: No documents exist" and fails the build. It runs in CI with the `NVD_API_KEY` secret |

Coverage is above 80% on overall code with `qopt-platform` included (JaCoCo per module: `qopt-platform` 93.8% of
lines), so no module had to be left out. Sonar's coverage combines lines and branches and is therefore lower than the
JaCoCo line figure of the same run (94.4%).

### 13.2 Each gate fails on a broken state
Every breakage was made in the working tree, recorded and reverted; none was committed.

| Gate | Breakage | Result |
|---|---|---|
| SonarQube | a copy of `SnapshotDatabase` as `SnapshotDatabaseCopy`, `a == b` on two strings in `Stats`, build without tests (`verify -DskipTests -Djacoco.skip`) | exit 1, gate **ERROR** on all four conditions: reliability rating E (12 bugs), security rating C (4 vulnerabilities), coverage 0.0%, duplicated lines 3.2% |
| SonarQube | the unchanged base commit 9625df2 | exit 1, gate **ERROR**: reliability E (34 bugs), security D (13 vulnerabilities), duplicated lines 3.4%; coverage 90.1% OK. Resolved by the fixes of section 9.1 (5, 6) and the reviewed exclusions of 13.3 |
| Licence report | `com.oracle.database.jdbc:ojdbc11` added to `qopt-verdict` | exit 1: "License: 'Oracle Free Use Terms and Conditions (FUTC)' used by 1 dependencies" |
| npm audit | `lodash@4.17.20` added as a production dependency of `qopt-web` | exit 1: 1 high (GHSA-35jh-r3h4-6jhm and three more lodash advisories) |
| Trivy | the images of the base commit | exit 1: `qopt-ingest`, `qopt-worker` 3 HIGH each (defect 9.1-7) |
| Checkstyle (job `java`) | unused import in `Stats` | `./mvnw -pl qopt-verdict verify` exit 1: "You have 1 Checkstyle violation" (UnusedImports) |
| Unit tests (job `java`) | `coefficientOfVariation` returns the value plus 0.01 | `./mvnw -pl qopt-verdict verify` exit 1: 5 failures in `VerdictRuleTest` and `WorkedExamplesTest` |
| Dependency-Check | not shown here (no vulnerability data, see 13.1) | - |

### 13.3 Findings accepted after review
The root `pom.xml` lists each accepted finding as one rule on one file (`sonar.issue.ignore.multicriteria`), so a new
finding of the same rule elsewhere still fails the gate. Step B11 removed the two entries for deleted `qopt-platform`
files (S2254 on `WebAuthenticationEntryPoint`, S2077 on `ProblemBrowser`).

| Rule | Files | Reason |
|---|---|---|
| S2077 dynamically formatted SQL | `ParameterSynthesizer`, `SnapshotDatabase`, `FocusedWorkload`, `JdbcAnalysisDatabase` | by design: EXPLAIN and replay of the captured application SQL on a read-only or disposable connection; identifiers quoted or matched against a fixed pattern, values bound, ORDER BY from an enum |
| S4502 CSRF disabled, S5804 user enumeration | `qopt-ingest` `SecurityConfig` | stateless API-key service without cookies or sessions (ADR 0017); no user accounts |
| S2077 dynamically formatted SQL | `ProblemSearchImpl`, `SuggestionSearchImpl` | JPQL of the problem and suggestion lists from fixed fragments (result class names, filter clauses chosen by the set criteria); values bound, ORDER BY from the enum `ProblemSort` |
| S4502 CSRF disabled, S3330 cookie without HttpOnly | `qopt-api` `SecurityConfig` | CSRF is off only in the stateless bearer-token chain; the browser chain keeps it, and its `XSRF-TOKEN` cookie must be readable by JavaScript (Spring Security double-submit), Secure and SameSite=Lax |
| S2259 possible null dereference | `ColumnInference`, `ProblemSecurityHandlers`, `CurrentUserJpaTransactionManager` | false positives: null checked on the same pure call before, or bound by the transaction manager just before |
| S3518 division by zero | `Stats`, `BcaBootstrap` | floating-point division, no exception in Java; inputs validated positive (`InputValidationTest`) |
| S2142 swallowed interrupt | `BatchSender` | by design: an interrupt asks the sender to flush; it stops only when `running` is false |
| S2095 resource not closed | `SnapshotDatabase` | the container is stopped on failure and otherwise owned and closed by the returned object |
| S5998 regex recursion | `V7_1__normalize_workload_data` | applied migration, never edited (AGENTS.md); the same pattern was fixed where it runs on new data (defect 9.1-5) |
| S5783 several throwing calls in a lambda | `ReplayIT` | test code: one expected failure per call |
| S5845 assertion on dissimilar types | `ParameterSynthesizerSamplingTest` | deliberate: checks that `SqlArray.equals` rejects an object of another type |
| duplication | `qopt-spring-boot3-starter` (left out of duplicate detection only) | ADR 0008: one starter per Spring Boot line, a deliberate copy compiled against another Spring Boot API |

