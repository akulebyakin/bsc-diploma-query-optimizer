# 01. Test plan

Scope of this document: how the platform (the `qopt-*` modules and the SPA `qopt-web`) was tested for the EHU
criterion "Qualitative or Quantitative Testing". It is not about the thesis experiments Exp.1-Exp.3
(`docs/experiments/`), which measure the research effect; this plan tests the software that produces those
measurements.

Existing documents are linked, not repeated: test levels and tools in [`../strategy.md`](../strategy.md), commands in
[`../README.md`](../README.md), the PetClinic system test in
[`../e2e-petclinic-2026-11-27/README.md`](../e2e-petclinic-2026-11-27/README.md), load in
[`../load/README.md`](../load/README.md).

## 1. Framing: combined, with a quantitative focus

| Part | Kind | What it produces | Where |
|---|---|---|---|
| Automated suites (unit, property, component, integration, contract, e2e, system, API collection, static checks) | quantitative | counts, pass rate, coverage, mutation score, run time, CI history | [05](05-execution-report.md), [07](07-metrics.md) |
| Load and stress test (k6) | quantitative | latency percentiles, error rate, break point | [`../load/README.md`](../load/README.md), [07](07-metrics.md) |
| Manual test cases (catalogue) | quantitative (pass/fail per case) with qualitative notes | result per case, defects | [03](03-test-cases/index.md) |
| Exploratory system test on PetClinic (2026-11-27) and the retest of its defects | qualitative | defects with evidence, screenshots | cycle 0 and 2 in [05](05-execution-report.md) |
| Heuristic evaluation and walkthrough | qualitative | usability findings with evidence | [09](09-exploratory-and-heuristic.md) |

The quantitative part carries the conclusions; the qualitative part explains defects and usability findings that the
numbers do not show. Every number in this folder comes from a run of this session (commit and date in
[05](05-execution-report.md)) or from a cited artifact (CI run id, commit, file).

**Not done, and why** (also in [`CRITERIA_MAPPING.md`](CRITERIA_MAPPING.md)):
- No usability test with participants and no SUS score: the sessions of UX specification section 9 have not taken
  place. The placeholders there stay placeholders; nothing here replaces them.
- No test on browsers other than Chromium; no screen-reader session (strategy section 11).
- No load test on the production VM; the k6 numbers are from one local host.
- The 2026-11-27 PetClinic scenario (D1-D3 with the scaled 900,000-row data) was not rerun in full; the retest of its
  defects in cycle 2 uses the compose stack of the system test (section 6 of [05](05-execution-report.md)).

## 2. Workflow

```mermaid
flowchart LR
    A[Requirements and risks<br/>backlog, NFR, UX spec, ADRs] --> B[Risk analysis<br/>P x I, priorities P1-P4]
    B --> C[Test design<br/>EP, BVA, decision tables,<br/>state transitions]
    C --> D[Test cases<br/>03-test-cases]
    C --> E[Automated tests<br/>JUnit, jqwik, Vitest,<br/>Playwright, Newman, k6]
    D --> F[Entry criteria met?]
    E --> F
    F -->|yes| G[Cycle 1: run everything<br/>on main]
    G --> H[Defects logged<br/>06-defect-log]
    H --> I[Fixes on branches,<br/>tests added]
    I --> J[Cycle 2: rerun,<br/>retest E2E-1..7, regression]
    J --> K{Exit criteria met?}
    K -->|no| H
    K -->|yes| L[Execution report and metrics<br/>05, 07; technical report]
```

Cycle 0 is the recorded PetClinic run of 2026-11-27 (commit `00b68ef`); it found E2E-1 to E2E-7. Cycle 1 runs the whole
suite on `main` as it is. Cycle 2 runs it again after the fixes of this branch and retests every open or newly fixed
defect.

## 3. Scope

In scope:

| Area | Requirement sources | Levels |
|---|---|---|
| Collector and starters (capture, masking, code location, fail-open) | US1.1, US1.2, US1.4, NFR4, NFR6 | unit, integration, system |
| Ingest (keys, validation, storage) | US7.1, NFR5 | unit, integration, API collection, load |
| Analysis (N+1, full scan, index and ORM suggestions) | US2.1, US2.2, US3.1, US3.2, ADR 0034, 0040, 0041 | unit, property, integration, system |
| Verification (replay, verdict, job life cycle, refusals) | US4.1, US4.2, NFR3, ADR 0005, 0006, 0012, 0032, 0035 | unit, property, mutation, integration, system |
| API (roles, validation, paging, error format, contract) | US7.1, US7.2, NFR5, ADR 0021, 0038 | web layer, integration, contract, API collection |
| SPA (SC1-SC3, states, messages, accessibility, adaptive layout) | E5, NFR7, UX spec sections 3-5, 7, 12 | component, e2e, accessibility, visual |
| Build quality (static analysis, dependencies, images, secrets) | NFR5, ADR 0013, 0024 | CI gates |

Out of scope: the thesis effect sizes (Exp.1-Exp.3), the deployment on Hetzner (`deploy.yml` has not run), the LLM
assistant beyond its refusal rules (US3.4 is Should and off by default), US5.5 (Won't), US6.1 live view (not built).

## 4. Goals
1. Show with numbers that every Must story and every NFR with an automated method has passing tests, and name the
   ones that do not.
2. Retest the seven defects of the PetClinic run and show whether each fix holds on `main`.
3. Find new defects in the areas with the highest risk and record them with evidence.
4. Measure the process: pass rate, defect density, leakage, run time, coverage, CI stability across cycles.

## 5. Entry and exit criteria

| # | Entry criterion (before a cycle starts) | How checked |
|---|---|---|
| EN1 | The commit under test is on `main` (cycle 1) or on this branch based on `main` (cycle 2); SHA recorded | `git rev-parse HEAD` in [05](05-execution-report.md) |
| EN2 | `./mvnw -B -ntp compile` and `npm ci` succeed | first step of each run |
| EN3 | Docker available (Testcontainers, compose stack); tool versions recorded | [05](05-execution-report.md) section 2 |
| EN4 | Test cases reviewed against OpenAPI, UX catalogue or ADR; the validator passes | `python3 scripts/testing/check-test-cases.py` |
| EN5 | Known red CI causes diagnosed before cycle 1 | [05](05-execution-report.md) section 3 |

| # | Exit criterion (cycle 2) | Threshold (a proposal, AGENTS.md) |
|---|---|---|
| EX1 | All P1 and smoke cases executed | 100 % executed, 100 % passed, or a defect is open with a reason |
| EX2 | Automated suites | 0 failed tests; a flaky test is classified and recorded, not hidden |
| EX3 | Coverage gates | JaCoCo ≥ 80 % lines per module, Vitest ≥ 70 % lines (the build gates) |
| EX4 | Defects | no open Critical or Major defect in a Must story; every other open defect has a decision |
| EX5 | Retest | every E2E-1..7 defect retested; result recorded with evidence |
| EX6 | Traceability | every Must story and every NFR has at least one test case or a stated reason |

Exit evaluation is in [05](05-execution-report.md) section 8.

## 6. Risk analysis

Probability (P) and impact (I) on a 1-5 scale; score = P × I. P1: score ≥ 15 or impact 5 with P ≥ 2; P2: 9-14;
P3: 5-8; P4: ≤ 4. Probability is a judgement from the defect history (strategy section 9, the PetClinic report) and
code complexity, not a measurement; impact is judged against the thesis (a wrong verdict invalidates Exp.2 and Exp.3)
and against users (a broken page blocks a scenario).

| Id | Feature or quality | Failure mode | P | I | Score | Priority | Evidence behind P | Main mitigation |
|---|---|---|---|---|---|---|---|---|
| R01 | Shared JSON between worker and API | One service writes a shape the other cannot read | 4 | 5 | 20 | P1 | E2E-1 (critical, cycle 0) | `WorkerWrittenNPlusOneIT`, system test, ADR 0033 |
| R02 | Replay of Hibernate statement shapes | Verification refused for common statements | 4 | 4 | 16 | P1 | E2E-2, E2E-3 (cycle 0) | `ReplaySpecsIT`, `ParameterSynthesizer*Test`, ADR 0005, 0012 amendments |
| R03 | Verdict rule (ADR 0006) | Wrong verdict, wrong interval | 2 | 5 | 10 | P1 | 0 product defects since PR #138; PIT 99 % | `VerdictRuleTest`, property tests, PIT |
| R04 | Access control | A role gets an action it must not have, or a guest gets data | 2 | 5 | 10 | P1 | defect 9.1-2 (mock API) | `ActionTest`, `MethodSecurityIT`, `ProjectAndUserRoleMatrixIT`, Newman |
| R05 | Privacy of bind values | Raw values reach the platform | 2 | 5 | 10 | P1 | defect 9.2-1 (test) only | collector masking tests, PetClinic dump check |
| R06 | Collector fail-open | The host application fails because of the collector | 2 | 5 | 10 | P1 | none | `FaultInjectionTest`, `QoptStarterIT` |
| R07 | N+1 detection | Missed or false N+1 at the threshold | 3 | 4 | 12 | P2 | spike finding 1 (pets N+1 below threshold, by design) | `NPlusOneDetectorTest` boundary, property tests |
| R08 | Full-scan detection and index suggestion | Wrong or duplicate index | 3 | 4 | 12 | P2 | E2E-6 | `IndexAdvisorTest`, `OneIndexSuggestionApiIT`, ADR 0034 |
| R09 | Verification job life cycle | Job stuck, wrong final status, data-changing statement replayed | 3 | 4 | 12 | P2 | defect 9.1-6 (transaction) | `VerificationWorkflowIT`, `VerificationWorkerTest`, ADR 0032 |
| R10 | Decision workflow | Illegal status change, lost concurrent decision | 2 | 4 | 8 | P3 | none | trigger, `DecisionConcurrencyIT`, `SuggestionsApiIT` |
| R11 | Error and empty states in the SPA | Blank page, no reference on failure | 3 | 3 | 9 | P2 | E2E-4 | `errors.spec.ts`, component tests |
| R12 | Texts and labels | Wrong or misleading message | 4 | 1 | 4 | P4 | E2E-5, E2E-7 | component tests, catalogue in UX spec 5.11 |
| R13 | Accessibility (WCAG 2.2 AA) | Violations on main screens | 2 | 3 | 6 | P3 | defect 9.1-4 | axe in `accessibility.spec.ts`, adaptive suite |
| R14 | Performance of ingest and reads | Errors or high latency under load | 2 | 3 | 6 | P3 | qopt-api killed at 512 MB (load run, LOG) | k6 load and stress |
| R15 | Dependencies and images | Known vulnerability shipped | 4 | 3 | 12 | P2 | defect 9.1-7; Trivy on `main` (cycle 1) | Dependency-Check, Trivy, npm audit |

### 6.1 How priority drives the work

| Priority | Test cases | Test design | Cycle order | Retest |
|---|---|---|---|---|
| P1 | every failure mode has negative and boundary cases; smoke cases come from here | decision tables and state transitions | first | always |
| P2 | main paths and the boundaries named in the ADR | EP and BVA | second | when the area changed |
| P3 | main path | EP | third | regression suite only |
| P4 | one case | none | last | regression suite only |

The measured result of this prioritisation (defects per priority, cases per priority, time) is in
[05](05-execution-report.md) section 7 and [07](07-metrics.md).

## 7. Environment and roles
- One machine: Apple M4, macOS 26.6.2, colima 0.10.3 (4 CPU, 8 GiB for Docker); details and versions in
  [05](05-execution-report.md) section 2. CI: self-hosted runners `hetzner-ci`, `hetzner-ci-2` (ADR 0013).
- Roles (AGENTS.md): the review role wrote the plan, cases and reports and ran the tests; the coding role made the
  fixes. The owner reviews the pull request.

## 8. Schedule (actual)
| Date | Activity |
|---|---|
| 2026-11-24..25 | Automated test criterion (strategy sections 6-8, 13); load test |
| 2026-11-27 | Cycle 0: PetClinic exploratory system test |
| 2026-11-28..30 | Fixes of E2E-1..7 (PRs 224-228) |
| 2026-12-03 | Cycle 1 on `main`, defect analysis, fixes, cycle 2, reports (this folder) |
