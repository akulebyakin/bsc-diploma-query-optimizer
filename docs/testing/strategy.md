# Testing strategy

Scope: the whole repository: collector (`qopt-protocol`, `qopt-collector-core`, Spring Boot 3 and 4 starters),
statistics (`qopt-verdict`), replay (`qopt-replay`), services (`qopt-api`, `qopt-ingest`, `qopt-worker`,
`qopt-service-commons`), migration job (`qopt-migrate`) with PostgreSQL, and the SPA (`qopt-web`). `qopt-platform`,
which the services replaced, was removed in step B11; sections 6 to 13 keep its measurements as dated records.
How to run the tests: [`README.md`](README.md). Every number here comes from a run recorded in section 8 or 13.

## 1. Goals
The tests have to show three things the thesis relies on:
1. **Core logic is correct**: N+1 and missing-index detection, suggestion generation, statistical validation
   (minimum runs, interval, verdict rules) and the replay protocol. A wrong verdict would invalidate the evaluation.
2. **The system works end to end**: database rules, the roles of UX spec 3.3 in the API, asynchronous verification
   reaching a final status, and scenarios SC1-SC3 in the SPA.
3. **The suite is trustworthy**: no flaky or skipped tests, coverage and static analysis enforced by the build, test
   strength measured by mutation testing.

## 2. Test types and the pyramid

| Level | What | Tool | Count (section 8) | Runs in |
|---|---|---|---|---|
| Unit | pure logic, external boundaries mocked | JUnit 5 (Jupiter 6.0), AssertJ, Mockito | 997 Java | `./mvnw test`, CI `java` |
| Property-based | invariants of verdict, detectors, fingerprints, index advisor, replay | jqwik 1.9.3 | 7 `*PropertiesTest` classes | `./mvnw test` |
| Component | SPA forms, tables, guards, interceptor, loading and error states with the mock API | Vitest 3, Testing Library, MSW | 500 | `npm run test:coverage`, CI `web` |
| Contract | mock API and backend against `docs/api/openapi.yaml` | Vitest + Ajv; JUnit + own schema check | 92 checks (SPA) + 2 tests | both suites |
| Integration | PostgreSQL via Testcontainers: migrations, constraints, triggers, views, roles, masking; ingest, analysis, verification | JUnit 5, Testcontainers 2.0, Spring Boot test | 687 `*IT` | `./mvnw verify`, CI `java` |
| API (web layer) | 401/403 per role and action, validation, error format | `@WebMvcTest`, MockMvc | in the unit count | `./mvnw test` |
| End-to-end | SC1-SC3, error paths, accessibility, adaptive layout against the demo build | Playwright 1.65, page objects | 202 run on macOS (415 visual and device cases skipped there) | `npm run test:e2e`, CI `web` |
| Mutation | strength of the core unit tests | PIT 1.30.2 | section 6 | on demand, CI `mutation` (nightly) |
| Load | ingest and API reads, 20 clients, stress up to 400, virtual threads on/off | k6 1.0.0 | one run per mode | locally, `docs/testing/load/` |
| Static analysis | style and defect patterns | Checkstyle 12.3.1, SpotBugs 4.9.3, ESLint 9 | 0 findings | `./mvnw verify`, `npm run lint` |
| Quality gates | code quality, vulnerabilities, licences | SonarQube 26.10, Dependency-Check 13.0.0, npm audit, Trivy 0.76.1, license-maven-plugin 2.9.0 | section 13 | CI `java` (SonarQube step on `main`), `dependency-scan`, `image-scan` |

About 1,500 fast tests (997 Java unit, 500 component), 687 integration tests with Docker, 202 browser tests (counts of
the run of 2026-12-03, cycle 2 of [`qa/05-execution-report.md`](qa/05-execution-report.md); the counts of 2026-11-24
were 745, 372, 170 and 27). Unit tests check the rules, integration tests the database and wiring, end-to-end tests
the user's path. The API collection (Postman/Newman, 58 requests) and the system test run on the compose stack.

## 3. Tools and why they were chosen
- **JUnit 5, AssertJ, Mockito**: standard of the Spring Boot stack (ADR 0007); Mockito only at boundaries.
- **jqwik**: runs on the JUnit Platform in the same Surefire run. Pinned to 1.9.3: 1.10 prints a message addressed
  to automated agents into every test log (reason in the root `pom.xml`). Every property has a fixed seed.
- **PIT**: standard JVM mutation tool (`pitest-junit5-plugin`); not bound to the build lifecycle because of run time.
- **Testcontainers, PostgreSQL 18.0**: same version and role setup as production (`docs/database/security.md`):
  the superuser only runs `01_roles.sql`, Flyway migrates as `app_admin`, each service uses its own role. An
  in-memory database would lack the triggers, procedure, masking functions and column rights under test.
- **`@WebMvcTest`**: the real security configuration without a database, so the role matrix runs in seconds.
- **Vitest, Testing Library, MSW**: shares the Vite config; queries by role and name like a screen reader; MSW
  mocks at the network level, so the real API client and query client are tested.
- **Playwright with page objects** (`qopt-web/e2e/pages/`): Chromium against the production build.
- **k6**: small script in a container, JSON summary committed.
- **JaCoCo and V8**: JaCoCo fails below 80 % of lines per module (70 % until step B11), V8 below 70 %.
- **Checkstyle, SpotBugs, ESLint**: defect patterns and consistency without reformatting the code base.

## 4. What is mocked and why
| Mocked | Where | Why |
|---|---|---|
| JDBC (`Connection`, `JdbcTemplate`, repositories) | unit tests of parameter synthesis, `AnalysisService`, `SnapshotService`, verification worker | external boundary; real behaviour checked by `*IT` |
| Services behind controllers | `@WebMvcTest` tests | these tests check security, validation, status codes, error format |
| Replay runner, spec loader, copy folder | `VerificationWorkerTest` | the real replay runs in `VerificationWorkflowIT` |
| HTTP API of the SPA | component and e2e tests (MSW) | the mock itself is checked against the contract |
| Time and randomness | fixed seeds (bootstrap, replay order and parameters, jqwik), no wall clock in assertions | repeatability |

Never mocked: the class under test, the security configuration, the database in integration tests, Flyway.

## 5. Fixtures and test data
- **Java**: `AbstractPostgresIT` starts one container per JVM, set up like production, and truncates tables before
  every test. Fixtures: `TestBatches` and `SpikeBatches` (PetClinic-shaped ingest batches), `TestPlatformUsers` (one
  user per role), `AbstractVerificationIT`, `verification/owners-copy.sql` (20,000 rows), `petclinic-shaped.sql`.
- **Database copies** for replay are made in the test with `pg_dump -Fc` from a throwaway database.
- **SPA**: synthetic PetClinic data in `qopt-web/src/mocks/`; stores reset after each test (`src/test/setup.ts`);
  `renderApp(route, { as })` renders the app as a given demo user.
- **Credentials**: random Testcontainers passwords, test-only user passwords in test code, no `.env` read by any
  test; gitleaks scans the history in CI.

## 6. Mutation testing
PIT 1.30.2, default mutators, 4 threads, `*IT` excluded. Targets: all of `qopt-verdict`; the measurement, parameter
and workload-SQL classes of `qopt-replay` (not `snapshot` and `Verifier`, which need Docker); the analysis logic of
`qopt-worker` (in `qopt-platform` until step B5, where these results were measured), not JDBC, repositories and
controllers.

```bash
./mvnw -B -ntp -pl qopt-verdict,qopt-replay,qopt-worker -am test-compile org.pitest:pitest-maven:mutationCoverage
python3 scripts/testing/mutation-summary.py
```

Result on tree 15a77b7 (2026-11-24, 2:12 min); "before" is `main` 47e2a1c (PR #140):

| Module | Mutations | Killed | Score before | Score after | Line coverage of mutated classes |
|---|---|---|---|---|---|
| qopt-verdict | 200 | 198 | 90% | **99.0%** | 97% |
| qopt-replay (pure classes) | 602 | 590 | 56% | **98.0%** | 97% |
| qopt-platform (analysis logic) | 339 | 326 | 76% | **96.2%** | 98% |

No mutant was left without coverage, so test strength equals the score. The 27 survivors are equivalent or
unobservable (e.g. negating both means in `BcaBootstrap.resampledMean` keeps their ratio; initial-capacity mutants);
full list in PR #140. Reports: `qopt-*/target/pit-reports/index.html`.

## 7. Coverage per module
Before: `main` 47e2a1c (JaCoCo 0.8.13 from the command line, `npx vitest run --coverage`). After: the combined tree
of section 8 (`./mvnw verify`, `npm run test:coverage`).

| Module | Lines before | Lines after | Branches after |
|---|---|---|---|
| qopt-protocol | 95.3% | 95.3% (41/43) | 88.9% |
| qopt-collector-core | 91.0% | 91.0% (534/587) | 80.1% |
| qopt-spring-boot3-starter | 80.3% | 80.3% (102/127) | 70.8% |
| qopt-spring-boot4-starter | 80.3% | 80.3% (102/127) | 70.8% |
| qopt-verdict | 97.2% | 100.0% (181/181) | 98.9% |
| qopt-replay | 88.6% | 94.0% (1052/1119) | 91.0% |
| qopt-platform | 95.0% | 95.6% (2525/2642) | 82.7% |
| **Java, all modules** | 92.3% | **94.1% (4543/4826)** | 84.7% |
| **qopt-web (SPA)** | 27.9% | **98.88% (4800/4854)** | 93.29% |

The platform grew with the verification job (ADR 0012). The SPA no longer counts `src/test/**` and `src/main.tsx`;
its line figure varies between 98.88% and 98.94% because a few branches depend on timing. The gates are floors,
not targets.

## 8. Runs behind the numbers and stability
One machine (Apple M4, macOS, Temurin 21.0.5, Node.js 26, colima 4 CPU / 8 GiB), 2026-11-24, tree 15a77b7. GitHub
Actions did not run that day (billing), so the CI commands were run locally.

| Run | Java (`./mvnw verify`) | SPA |
|---|---|---|
| 1 | 915 tests, 0 failed, 0 skipped, 2:11 min | 372 component + 27 e2e passed |
| 2 | 915, 0, 0, 2:12 min | 372 + 27 passed |
| 3 | 915, 0, 0, 2:11 min | 372 + 27 passed |

| Module (run 3) | Unit | Integration |
|---|---|---|
| qopt-collector-core | 48 | 0 |
| qopt-platform | 402 | 165 |
| qopt-protocol | 3 | 0 |
| qopt-replay | 157 | 3 |
| qopt-spring-boot3-starter | 23 | 1 |
| qopt-spring-boot4-starter | 23 | 1 |
| qopt-verdict | 89 | 0 |
| **Total** | **745** | **170** |

Run of 2026-12-03 (cycles 1 and 2 of [`qa/05-execution-report.md`](qa/05-execution-report.md), Temurin 25.0.5.1,
Node.js 26.8.2): `main` at 4ac0a48 gave 996 unit and 671 integration tests, 0 failed, 0 skipped (15:34 min, next to
the web suite); this branch with the tests added in `qa/04-test-design.md` gave 997 and 687, 0 failed (11:12 min);
500 component and 202 end-to-end tests passed in both.

Instability found and fixed before these runs is listed in 9.2. No test is skipped or marked to fail (`@Disabled`,
`.skip`, `.only`, `fixme`: none).

## 9. Real defects found by the tests
Only defects with a failing test or recorded finding and a fixing commit. All defects, including those of the
PetClinic system test and of 2026-12-03, are in [`qa/06-defect-log.md`](qa/06-defect-log.md) (DEF-08 to DEF-17 are
the rows below).

### 9.1 Defects in the product
| # | Defect | Found by | Fix |
|---|---|---|---|
| 1 | `QOPT_SNAPSHOT_DIR=.` gave HTTP 500 (`NullPointerException`) instead of V-16 | SpotBugs; `SnapshotServiceFolderTest` | d716590 (PR #135) |
| 2 | Mock API answered `GET /roles` and `DELETE /session` to a guest | SPA contract test | 5211861 (PR #134) |
| 3 | A dialog opened within 50 ms after navigation lost focus to the page title | `VerificationPage.test.tsx` in a loaded run; cause in `AppShell.useFocusOnNavigate` (not reproduced in isolation) | daf5c8d (PR #130) |
| 4 | Accessibility faults: invalid `autocomplete`, unnamed forms, targets under 24 px, lost focus, mislabelled landmark | `AccessibilityTest` (removed with the retired pages, ADR 0015) | 3a6a0fb |
| 5 | `StackOverflowError` when fingerprinting long `IN (?, ...)` lists (from 1,000 placeholders), long constants and identifiers | SonarQube S5998; reproduced by `StatementFingerprintsTest`, `FingerprintsTest`, `FilterPredicatesTest` | possessive quantifiers (step B15) |
| 6 | `VerificationRepository.claimNext()` called its `@Transactional` overload on `this`, so it ran without a transaction | SonarQube S2229 | `@Transactional` on the overload (step B15) |
| 7 | HIGH CVEs in `lz4-java` 1.11.2 and `snappy-java` 1.1.10.7 in the ingest and worker images (via `kafka-clients`) | Trivy | versions pinned in root `pom.xml` (step B15) |

### 9.2 Defects in the tests themselves
| # | Defect | How it showed | Fix |
|---|---|---|---|
| 1 | Collector privacy check matched "4111" in timestamps | one failed `verify` | 263906b |
| 2 | A component test relied on `GET /roles` working without a session | failed only with PRs #130 and #134 combined | 46a0509 |
| 3 | Problems table test pressed a key before focus moved (next animation frame) | 2 of 3 runs next to the Java build | 14005a1 |

The core-logic work (PRs #138-#140) found no product defect: every failure was a wrong expectation, checked against
code and ADRs. One property documents an asymmetry of the ADR 0006 rule: swapping before and after mirrors IMPROVES
and REGRESSES, but NEUTRAL can become INCONCLUSIVE, because [0.95, 1.05] is not symmetric on the log scale.

## 10. Criterion map
University criterion "Automated tests: unit and integration tests, coverage control"
(`docs/university/diploma-application.md`), issues #112-#126. Paths under `qopt-worker/.../analysis/` unless noted.

| Requirement | Implemented in | Issue / PR |
|---|---|---|
| Unit: N+1 detection | `NPlusOneDetectorTest`, `NPlusOneDetectorPropertiesTest` | #114, #115 / #138, #139 |
| Unit: missing index, index advice | `IndexAdvisorTest`, `IndexAdvisorPropertiesTest`, `FilterPredicatesTest`, `PlanParserTest` | #114, #115 |
| Unit: suggestion generation | `NPlusOneAdvisorTest`, `IndexAdvisorTest`, `AnalysisServiceTest`, `FingerprintsTest`, `FingerprintsPropertiesTest`; `StatementFingerprintTest` (commons) | #114, #115 |
| Unit: statistical validation | `qopt-verdict/src/test/.../verdict/` (`VerdictRuleTest`, `InputValidationTest`, `StatsTest`, `BcaBootstrapTest`, `WorkedExamplesTest`, `SimulationTest`, `DeterminismTest`, two `*PropertiesTest`) | #114, #115 |
| Unit: replay logic | `qopt-replay/src/test/.../replay/` (`MeasurementProtocolTest`, `MeasurementPropertiesTest`, `ColumnInferenceTest`, `ParameterInferencePropertiesTest`, `ParameterSynthesizerPlanTest`, `LikePatternsTest`, `NPlusOneSqlTest`, …) | #114, #115 |
| Edge cases, FIRST, no shared state, mocks at boundaries | the classes above; sections 4, 5 | #114 |
| Integration: migrations from empty database | `DatabaseRulesIT.everyMigrationFileIsAppliedFromAnEmptyDatabase`, `SchemaMatchesDocumentationIT`, `PlatformApplicationIT` | #117 / #128 |
| Integration: constraints, triggers, `complete_analysis_run`, views, masking | `ConstraintsIT`, `DatabaseLogicIT`, `DatabaseRulesIT` | #117 |
| Integration: roles and column privileges | `DatabasePrivilegesIT`, `DatabaseAccountIT`, `DatabaseRulesIT` | #117 |
| API: validation and error format | `ProjectApiValidationTest`, `AnalysisApiValidationTest`, `IngestControllerTest` | #118 / #129 |
| API: 401/403 per role (UX spec 3.3) | `ActionTest`, `MethodSecurityIT` (10 actions x 4 roles), `ProjectAndUserRoleMatrixIT` in `qopt-api` (before step B11: `RoleAccessMatrixTest`, 18 actions x 5 roles, in `qopt-platform`) | #118 / #129 |
| Starter configuration | `QoptAutoConfigurationTest`, `QoptAutoConfigurationConditionsTest`, `QoptStarterIT` | #119 / #131 |
| Asynchronous workflow | `VerificationWorkflowIT`, `VerificationWorkerTest` (ADR 0012) | #119 / #131 |
| UI component tests | `qopt-web/src/**/*.test.ts(x)` (32 files) | #123 / #130 |
| Playwright e2e SC1-SC3, errors, page objects | `qopt-web/e2e/*.spec.ts`, `e2e/pages/` | #124 / #132 |
| Contract tests | `qopt-web/src/mocks/contract.test.ts` (36 operations); `OpenApiContractIT` (`qopt-api`) | #120 / #134, #133 |
| Mutation testing | PIT in the `pom.xml` files; section 6; CI `mutation` | #116 / #140, #137 |
| Property-based testing | 8 `*PropertiesTest` classes | #115 / #139 |
| Load test with saved results | `scripts/testing/load/`, `docs/testing/load/` | #121 / #136 |
| JaCoCo ≥ 80 % per module, CI fails below | root `pom.xml` (`jacoco-check`), `qopt-coverage/pom.xml` | #113 / #127 |
| Vitest ≥ 70 % lines | `qopt-web/vite.config.ts` | #123 / #130 |
| Coverage reports as CI artifacts and summaries | `ci.yml`, `scripts/testing/*-summary.py` | #125 / #137 |
| Linting and static analysis in CI | `config/checkstyle/`, `config/spotbugs/`, `qopt-web/eslint.config.js` | #122 / #135 |
| CI and coverage badges | `README.md`, `docs/testing/badges/` | #125 |
| One CI workflow on a clean runner | `.github/workflows/ci.yml`, ADR 0013 | #125 / #137 |
| No flaky tests: three runs in a row | section 8 | #126 |
| Naming `*Test` / `*IT`; SPA tests next to code, e2e in `e2e/` | `check-test-names.sh`, root `pom.xml`, `vite.config.ts`, `playwright.config.ts` | #113, #123, #124 |
| Documentation; real defects | `docs/testing/README.md`, this file; section 9 | #112 |

## 11. Known gaps and why
- **SPA end-to-end tests run against the mock API**; the real API is covered by the system test (step B12,
  `qopt-web/e2e/system/`) and `OpenApiContractIT`, which allows no difference from the contract.
- **N+1 replay**: since ADR 0035 the verification job replays N+1 suggestions (`NPlusOneVerificationIT`); the
  measurements of sections 6-8 predate it.
- **Not unit-tested**: `SnapshotDatabase`, the `Verifier` orchestration (need Docker; covered by `ReplayIT` and
  `VerificationWorkflowIT`), JDBC repositories (integration tests).
- **Starters at 80.3 %**: the uncovered lines are servlet wiring; `QoptStarterIT` covers one application per Boot line.
- **Quality gates**: Dependency-Check did not run locally (no NVD access; runs in CI with `NVD_API_KEY`). Development
  tools of `qopt-web` have advisories fixed only in new major versions (13.1). SonarQube keeps no history (ADR 0024).
- **Load test**: one run on one host; not a capacity statement (`docs/testing/load/README.md`).
- **Browsers**: Chromium only. **Screen reader and usability checks** are manual (issue #64).

## 12. Recommendations for future work
1. Run PIT in CI on pull requests that touch the core modules, with a score threshold.
2. Add Firefox and WebKit projects to Playwright.
3. Unify the API error format on Problem Details (RFC 9457), as the contract specifies.
4. Repeat the load test with a session cookie, more data and a separate client machine.

## 13. Quality gates
ADR 0024, step B15. How to run: [`README.md`, "Quality gates"](README.md#quality-gates). Thresholds are proposals.

### 13.1 Measured on the clean branch
2026-11-25, Docker 29.9.3, Temurin 25.0.5.1, base 9625df2 plus the step B15 changes.

| Gate | Result |
|---|---|
| SonarQube `qopt-overall` | **OK**: coverage 90.1 % (lines 93.2 %, branches 83.7 %), duplication 0.3 %, 0 bugs, 0 vulnerabilities (both A), 13 code smells, 14,651 lines |
| Licence report | **passed**: 404 artifacts, all open source (Apache-2.0 318, MIT 23, EPL-2.0 19, BSD-3 16, dual-licensed 22, others 6) |
| npm audit, production | **passed**: 0 vulnerabilities |
| npm audit, all (report only) | 10 high, 2 critical, 24 moderate, all in development tools |
| Trivy, 5 images | **passed** after defect 9.1-7 (before: ingest and worker 3 HIGH each) |
| Dependency-Check | **not run**: no NVD access in this container; runs in CI |

Sonar's coverage combines lines and branches, so it is lower than JaCoCo's line figure of the same run (94.4 %).

### 13.2 Each gate fails on a broken state
Each breakage was made in the working tree and reverted, never committed.

| Gate | Breakage | Result |
|---|---|---|
| SonarQube | copied class, `==` on strings, build without tests | ERROR on all four conditions (12 bugs, 4 vulnerabilities, 0 % coverage, 3.2 % duplication) |
| SonarQube | unchanged base 9625df2 | ERROR: 34 bugs, 13 vulnerabilities, 3.4 % duplication; fixed by 9.1-5, 9.1-6 and 13.3 |
| Licence report | `ojdbc11` added | exit 1: Oracle FUTC licence |
| npm audit | `lodash@4.17.20` as production dependency | exit 1: 1 high |
| Trivy | base images | exit 1: 3 HIGH in ingest and worker |
| Checkstyle | unused import | exit 1: 1 violation |
| Unit tests | `coefficientOfVariation` off by 0.01 | exit 1: 5 failures |

### 13.3 Findings accepted after review
Each entry in the root `pom.xml` (`sonar.issue.ignore.multicriteria`) is one rule on one file, so the same rule
elsewhere still fails the gate.

| Rule | Files | Reason |
|---|---|---|
| S2077 formatted SQL | `ParameterSynthesizer`, `SnapshotDatabase`, `FocusedWorkload`, `JdbcAnalysisDatabase` | replay and EXPLAIN of captured SQL on a read-only or disposable connection; identifiers quoted or checked, values bound |
| S4502 CSRF, S5804 user enumeration | `qopt-ingest` `SecurityConfig` | stateless API-key service, no sessions or accounts (ADR 0017) |
| S2077 formatted SQL | `ProblemSearchImpl`, `SuggestionSearchImpl` | JPQL from fixed fragments; values bound, ORDER BY from the enum `ProblemSort` |
| S4502 CSRF, S3330 cookie without HttpOnly | `qopt-api` `SecurityConfig` | CSRF off only in the stateless bearer-token chain; `XSRF-TOKEN` must be readable by JavaScript (double-submit), Secure, SameSite=Lax |
| S2259 null dereference | `ColumnInference`, `ProblemSecurityHandlers`, `CurrentUserJpaTransactionManager` | false positives |
| S3518 division by zero | `Stats`, `BcaBootstrap` | floating-point; inputs validated positive |
| S2142 swallowed interrupt | `BatchSender` | interrupt means flush; stops only when `running` is false |
| S2095 resource not closed | `SnapshotDatabase` | owned and closed by the returned object |
| S5998 regex recursion | `V7_1__normalize_workload_data` | applied migration, never edited; fixed where it runs on new data |
| S5783 several throwing calls | `ReplayIT` | test code |
| S5845 dissimilar types in an assertion | `ParameterSynthesizerSamplingTest` | checks that `SqlArray.equals` rejects another type |
| duplication | `qopt-spring-boot3-starter` | ADR 0008: deliberate copy per Spring Boot line |
