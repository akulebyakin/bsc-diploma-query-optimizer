# 02. Traceability

Requirement → test cases → automated tests → result in cycle 2 → defects. Requirements: the 24 stories of
[`backlog.md`](../../requirements/backlog.md) (grouped by epic E1-E7), NFR1-NFR7 of
[`nfr-and-kpi.md`](../../requirements/nfr-and-kpi.md) and the scenarios SC1-SC3 of
[`user-flows.md`](../../frontend/user-flows.md). The test cases column is derived from the "Requirements" field of the
catalogue ([03-test-cases](03-test-cases/index.md)); "Cycle 2" summarises the last results of those cases;
automated tests are one to three representative classes (paths exist; the full list per case is in the catalogue).
`scripts/testing/qa-metrics.py` reads this table.

## 1. Matrix

| Requirement | Priority | Title | Test cases | Automated tests | Cycle 2 | Defects |
|---|---|---|---|---|---|---|
| US1.1 | Must | Connect an application with the starter | ING-01, ING-07 | `QoptStarterIT.java`<br>`QoptStarterIT.java` | PASS (2/2) | DEF-25 |
| US1.2 | Must | Statement linked to class, method, endpoint | ING-05 | `CodeLocatorTest.java` | PASS (1/1) | - |
| US1.3 | Should | Sampling and duration threshold | - | - | - | - |
| US1.4 | Must | Bind values masked before leaving the application | ING-04 | `CollectorTest.java`<br>`IngestIT.java` | PASS (1/1) | DEF-15 |
| US2.1 | Must | N+1 detection, threshold 10 | DET-01, DET-02 | `NPlusOneDetectorTest.java`<br>`NPlusOneDetectorPropertiesTest.java` | PASS (2/2) | DEF-12 |
| US2.2 | Must | Full scan detection on a copy | DET-03, DET-04 | `PetClinicAnalysisIT.java`<br>`AnalysisCopyIT.java` | PASS (2/2) | - |
| US2.3 | Should | Missing-index candidates ranked | - | `IndexAdvisorTest.java` | - | - |
| US2.4 | Should | Problems ranked by share of time per endpoint | DET-05 | `ProblemsApiIT.java` | PASS (1/1) | - |
| US3.1 | Must | Index recommendation (CREATE INDEX) | SUG-01, SUG-02, SUG-03 | `IndexAdvisorTest.java`<br>`OneIndexSuggestionApiIT.java` | PASS (3/3) | DEF-06 |
| US3.2 | Must | N+1 recommendation (ORM change) | SUG-04 | `NPlusOneAdvisorTest.java`<br>`WorkerWrittenNPlusOneIT.java` | PASS (1/1) | DEF-01 |
| US3.3 | Should | Query rewrite suggestion | - | - | - | - |
| US3.4 | Should | LLM assistant, generated and unverified | - | `AssistantAnswerTest.java`<br>`AssistantIT.java` | - | DEF-18, DEF-19 |
| US4.1 | Must | Verification by replay on an isolated copy | DEC-04, VER-01, VER-03, VER-04, VER-05, VER-06, VER-07, VER-08 | `VerificationWorkflowIT.java`<br>`ReplayIT.java`<br>`VerificationApiIT.java` | PASS (8/8) | DEF-02, DEF-03, DEF-08, DEF-13, DEF-24 |
| US4.2 | Must | Verdict from repeated runs and an interval | VER-01, VER-02, VER-09, VER-10 | `VerdictRuleTest.java`<br>`SimulationTest.java`<br>`InputValidationTest.java` | PASS (4/4) | - |
| US4.3 | Should | Rewrite checked for the same result | - | - | - | - |
| US4.4 | Should | Write overhead of a new index | - | - | - | - |
| US5.1 | Must | Problem list per endpoint with filters | API-01, API-03, DET-05 | `ProblemsApiIT.java`<br>`ProblemsPage.test.tsx`<br>`sc2-problem-to-result.spec.ts` | PASS (3/3) | DEF-04 |
| US5.2 | Must | Before and after comparison of a verified suggestion | DEC-01, SUG-05, VER-11, VER-12 | `VerificationPage.test.tsx`<br>`VerificationApiIT.java` | PASS (4/4) | DEF-05, DEF-07 |
| US5.3 | Should | Execution plans before and after as trees | VER-13 | `PlansTest.java`<br>`PlanComparison.test.tsx`<br>`plans.spec.ts` | PASS (1/1) | - |
| US5.4 | Could | Report of a project and period | - | `ReportPage.test.tsx` | - | - |
| US5.5 | Could | Fix plan and pull requests | - | `FixPlanApiIT.java`<br>`PullRequestApiIT.java`<br>`FixPlanPage.test.tsx` | - | - |
| US6.1 | Should | Live metrics per endpoint | - | `EndpointAnalyticsIT.java`<br>`LivePage.test.tsx` | - | - |
| US7.1 | Must | Register a project and obtain a key | ING-01, ING-02, ING-03, PRJ-01, PRJ-02, PRJ-03, PRJ-04, PRJ-06 | `ProjectsApiIT.java`<br>`IngestIT.java` | PASS (8/8) | - |
| US7.2 | Should | Roles; 403 without the role | AUTH-01, AUTH-02, AUTH-03, AUTH-04, AUTH-05, AUTH-06, AUTH-07, DEC-06, PRJ-05 | `ActionTest.java`<br>`MethodSecurityIT.java`<br>`ProjectAndUserRoleMatrixIT.java` | PARTIAL (8/9 passed, 1 not executed) | DEF-09, DEF-16 |
| NFR1 | NFR | Collector overhead (p95 +5 %, CPU +3 %) | - | - | - | - |
| NFR2 | NFR | Results and verification in acceptable time | NFR-01 | `run.sh` | PARTIAL (0/1 passed, 1 not executed) | - |
| NFR3 | NFR | Statistically sound verdicts | VER-02, VER-09, VER-10 | `VerdictRuleTest.java`<br>`SimulationTest.java`<br>`VerdictPropertiesTest.java` | PASS (3/3) | - |
| NFR4 | NFR | No raw parameter values leave the application | ING-04 | `IngestIT.java`<br>`CollectorTest.java` | PASS (1/1) | DEF-15 |
| NFR5 | NFR | Authenticated access, no high-severity dependency | API-02, API-04, AUTH-04, AUTH-05, AUTH-07, ING-02, NFR-02, PRJ-06 | `MethodSecurityIT.java`<br>`OpenApiContractIT.java`<br>`scan-images.sh` | FAIL (1/8) | DEF-14, DEF-21, DEF-22 |
| NFR6 | NFR | Collector fails safe | ING-06 | `FaultInjectionTest.java` | PASS (1/1) | - |
| NFR7 | NFR | Usable without training; WCAG 2.1 AA | UI-03, UI-04 | `accessibility.spec.ts`<br>`accessibility.spec.ts` | PASS (2/2) | DEF-10, DEF-11, DEF-20 |
| SC1 | Scenario | Connect an application | AUTH-01, AUTH-02, PRJ-01, UI-05 | `sc1-connect-application.spec.ts`<br>`system.spec.ts` | PARTIAL (3/4 passed, 1 not executed) | DEF-07, DEF-25 |
| SC2 | Scenario | Investigate and verify a suggestion | DET-05, SUG-04, UI-01, UI-02, UI-05, VER-01 | `sc2-problem-to-result.spec.ts`<br>`system.spec.ts` | PASS (6/6) | DEF-04, DEF-05 |
| SC3 | Scenario | Decide on a tested suggestion | DEC-01, DEC-02, DEC-03, DEC-04, DEC-05, DEC-06, SUG-05, VER-11 | `sc3-decision.spec.ts` | PASS (8/8) | - |

## 2. Coverage

| Set | Requirements | With test cases | With automated tests | All cases passed in cycle 2 |
|---|---|---|---|---|
| Must stories | 12 | 12 (100 %) | 12 (100 %) | 12 (100 %) |
| All stories | 24 | 15 (62 %) | 20 (83 %) | 14 (58 %) |
| NFR1-NFR7 | 7 | 6 (86 %) | 6 (86 %) | 4 (57 %) |
| Scenarios SC1-SC3 | 3 | 3 (100 %) | 3 (100 %) | 2 (67 %) |
| All | 34 | 24 (71 %) | 29 (85 %) | 20 (59 %) |

Test cases ids are shown without the prefix `TC-`.

## 3. Requirements without a test case, and why

| Requirement | Reason |
|---|---|
| US1.3 (Should) | sampling implemented (`qopt.sample-rate`, ADR 0094), duration threshold not; [no gain on ordinary pages shown](../../experiments/collector-overhead/README.md) |
| US2.3 (Should) | ranking by share of time is checked with US2.4 (TC-DET-05); no case of its own |
| US3.3 (Should) | rewrites come only from the assistant (US3.4); no rule-based rewrite in this release |
| US3.4 (Should) | off by default and against a recorded provider (ADR 0027); covered by automated tests only |
| US4.3 (Should) | not implemented (PLAN.md T3 stage 2) |
| US4.4 (Should) | not implemented |
| US5.4 (Could) | Could story (ADR 0045); automated tests only |
| US5.5 (Could) | added 2026-12-26 (ADR 0091, 0092); automated tests and one [run by hand](../fix-plan-2026-12-26.md) |
| US6.1 (Should) | built after the test cycles: page Live (ADR 0076); automated tests only |
| NFR1 (NFR) | measured 2026-12-27 outside the test cycles: p95 +3.5%, limit 15% **met**, goal 5% met; CPU +4.2%, goal 3% not met: [collector overhead](../../experiments/collector-overhead/README.md) |

## 4. Epics

| Epic | Stories | Must stories with passing cases |
|---|---|---|
| E1 Connect and collect | US1.1, US1.2, US1.3, US1.4 | 3 of 3 |
| E2 Detect | US2.1, US2.2, US2.3, US2.4 | 2 of 2 |
| E3 Recommend | US3.1, US3.2, US3.3, US3.4 | 2 of 2 |
| E4 Verify by replay | US4.1, US4.2, US4.3, US4.4 | 2 of 2 |
| E5 Explore and report | US5.1, US5.2, US5.3, US5.4, US5.5 | 2 of 2 |
| E6 Live metrics | US6.1 | 0 of 0 |
| E7 Administration | US7.1, US7.2 | 1 of 1 |
