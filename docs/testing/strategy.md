# Testing strategy

Scope: every module and the SPA. How to run: [`README.md`](README.md). Every number comes from a run in section 8
or 13; measurements before step B11 name the removed `qopt-platform`.

## 1. Goals
| Goal | Shown by |
|---|---|
| Core logic is correct (detection, suggestions, verdict, replay) | unit and property tests, mutation score |
| The system works end to end (database rules, roles, async verification, SC1-SC3) | integration, e2e, system test |
| The suite is trustworthy | no flaky or skipped tests, coverage and static analysis in the build |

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

Counts are from cycle 2 (2026-12-03, [`qa/05-execution-report.md`](qa/05-execution-report.md)). The API collection
(Newman, 58 requests) and the system test run on the compose stack.

## 3. Tools and why they were chosen
| Tool | Why |
|---|---|
| JUnit 5, AssertJ, Mockito | Spring Boot standard (ADR 0007); Mockito only at boundaries |
| jqwik 1.9.3 | runs in the same Surefire run; fixed seeds; 1.10 prints agent-addressed text into logs (see `pom.xml`) |
| PIT | standard JVM mutation tool; not in the lifecycle because of run time |
| Testcontainers, PostgreSQL 18.0 | same version and roles as production; an in-memory DB lacks the triggers, masking and column rights under test |
| `@WebMvcTest` | real security configuration without a database: role matrix in seconds |
| Vitest, Testing Library, MSW | shares the Vite config; queries by role; mocks at network level |
| Playwright + page objects | Chromium against the production build |
| k6 | small script in a container, JSON summary committed |
| JaCoCo / V8 | build fails below 80 % (Java, per module) / 70 % (SPA) lines |
| Checkstyle, SpotBugs, ESLint | defect patterns without reformatting |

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
| Area | Fixtures |
|---|---|
| Java | `AbstractPostgresIT` (one container per JVM, set up like production, tables truncated per test); `TestBatches`, `SpikeBatches`, `TestPlatformUsers`, `AbstractVerificationIT`, `owners-copy.sql` (20,000 rows) |
| Database copies | made in the test with `pg_dump -Fc` |
| SPA | synthetic PetClinic data in `src/mocks/`; stores reset per test; `renderApp(route, { as })` |
| Credentials | random container passwords, test-only user passwords, no `.env` read; gitleaks in CI |

## 6. Mutation testing
PIT 1.30.2, default mutators, `*IT` excluded. Targets: `qopt-verdict`; pure classes of `qopt-replay`; analysis logic
of `qopt-worker` (not JDBC, repositories, controllers).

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

No mutant was uncovered; the 27 survivors are equivalent or unobservable (list in PR #140). Cycle 2 (2026-12-03):
verdict 99.0 %, replay 97.7 %, worker 95.4 %.

## 7. Coverage per module
Before: `main` 47e2a1c; after: the tree of section 8. The gates are floors, not targets.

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

## 8. Runs behind the numbers and stability
| Date, tree | Java (`./mvnw verify`) | SPA | Note |
|---|---|---|---|
| 2026-11-24, 15a77b7, runs 1-3 | 745 unit + 170 IT, 0 failed, ~2:11 min each | 372 component + 27 e2e passed | Apple M4, local (CI billing) |
| 2026-12-03, `main` 4ac0a48 | 996 + 671, 0 failed, 15:34 min | 500 + 202 passed | cycle 1 |
| 2026-12-03, test-design branch | 997 + 687, 0 failed, 11:12 min | 500 + 202 passed | cycle 2 |

No test is skipped or marked to fail (`@Disabled`, `.skip`, `.only`, `fixme`: none).

## 9. Real defects found by the tests
Defects with a failing test or finding and a fixing commit. Full log: [`qa/06-defect-log.md`](qa/06-defect-log.md).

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

Note: swapping before and after mirrors IMPROVES and REGRESSES, but NEUTRAL can become INCONCLUSIVE, because
[0.95, 1.05] is not symmetric on the log scale (ADR 0006).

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
| Gap | Mitigation |
|---|---|
| SPA e2e tests use the mock API | system test and `OpenApiContractIT` cover the real API |
| `SnapshotDatabase`, `Verifier`, JDBC repositories not unit-tested | `ReplayIT`, `VerificationWorkflowIT`, integration tests |
| Starters at 80.3 % (servlet wiring) | `QoptStarterIT`, one app per Boot line |
| Dependency-Check not run locally | runs in CI with `NVD_API_KEY` |
| Load test: one run, one host | not a capacity statement |
| Chromium only; screen reader checks manual | issue #64 |

## 12. Recommendations for future work
PIT on core pull requests with a threshold; Firefox and WebKit in Playwright; load test with a session cookie, more
data and a separate client.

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


### 13.2 Each gate fails on a broken state
Breakages made in the working tree and reverted.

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
One rule on one file per entry in `pom.xml`; the same rule elsewhere still fails.

| Rule | Files | Reason |
|---|---|---|
| S2077 formatted SQL | `ParameterSynthesizer`, `SnapshotDatabase`, `DatabaseState`, `FocusedWorkload`, `JdbcAnalysisDatabase` | replay and EXPLAIN of captured SQL on a read-only or disposable connection; identifiers quoted or checked, values bound |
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
