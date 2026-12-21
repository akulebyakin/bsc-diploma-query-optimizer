# PLAN

Mirror of the GitHub Project (https://github.com/users/akulebyakin/projects/5). Update both. Dates are proposals; agree them with the supervisor.

## Phase 0 - BA block (due 2026-10-30)
- [x] Template with instructions (Google Doc)
- [x] Filled example for the chosen topic (Google Doc, compact version)
- [x] Diagrams: AS-IS, TO-BE, context, sequence; mockups (`docs/diagrams/`)
- [ ] Interviews (6-8) + consent forms (owner) -> fill 1.1, 2.2, 2.5
- [ ] Short survey (n >= 30) (owner)
- [ ] Hands-on trial of >= 3 analogs (Dexter, Hypersistence Optimizer, Digma), screenshots for Appendix B.6
- [ ] Verify all sources in `docs/literature.md` (open every primary page)
- [ ] Cut main text to 15-20 pages after page setup (A4, margins 25/10/20/20 mm)
- [ ] Insert 7 images, TOC, page numbers; fill AI-use statement truthfully
- [ ] Confirm with supervisor: English spelling of his name and degree on the title page, citation style for the final thesis (BA block: IEEE, allowed by the BA requirements), scope, KPI targets. Level resolved: bachelor project (`docs/university/requirements-and-deadlines.md`)
- [ ] Export DOCX `BA_Kulebiakin_Andrei.docx`, send by 2026-10-30 (inclusive) to the experts Katsiaryna.Shylina@esdc.lt and Elena.Nekrash@esdc.lt, subject `Diplom [BA] Kulebiakin Andrei`, single attachment, body: full name, topic, supervisor

## Phase 1 - Defense of BA (2026-11-09..17, date not in the university documents; confirm)
- [ ] Slides: title + 8 (map: 1 Intro, 2 Intro, 3 §1.1/2.2, 4 §1.3/1.4, 5 §2.1/2.3, 6 §2.5/2.6, 7 §2.7/2.8, 8 §2.4/2.9)
- [ ] English talk, 5-7 min per the defense requirements (aim for 5); backup slides: full analog table, backlog, risk table, use case text
- [ ] Each slide cites its thesis section at the bottom; at most 30 words per slide
- [ ] Q&A preparation: likely committee questions per slide

## Phase 2 - Thesis development (after BA)
Each step: what, why, result, dependencies, done-criterion are in the ADR/issue.
1. [ ] Literature review (wider search; novelty check of the "replay verification for Spring/PostgreSQL" claim)
2. [ ] Problem definition and requirements freeze (Must stories)
3. [ ] System design (components in `docs/diagrams/`, ADRs for agent technique, replay design)
4. [ ] Dataset: >= 3 open-source Spring/Hibernate apps (check licenses), snapshot + workload, defect injection (>= 30 defects) as ground truth
5. [ ] Baselines B1, B2, B3 implemented
6. [ ] MVP: agent -> collector -> analyzer (E1, E2)
7. [ ] Recommenders (index, ORM) (E3)
8. [ ] Verification service: Docker replay, >= 10 runs, CI, verdicts (E4)
9. [ ] Web UI: problem list, comparison view (E5)
10. [ ] Experiments 1-3 + usability study (KPI1-KPI4), analysis with confidence intervals and failure cases
11. [ ] Should/Could stories only if time remains
12. [ ] Reproducibility: README, scripts, seeds, Docker Compose
13. [ ] Thesis writing (structure: Introduction, Problem, Background, Related Work, Methodology, System Design, Implementation, Experimental Setup, Results, Discussion, Limitations, Conclusion, Future Work; follow official EHU guidelines when they differ)
14. [ ] Presentation and defense preparation

## Phase 2a - MVP vertical slice (agreed 2026-10-28)
Goal: one end-to-end run on Spring PetClinic (PostgreSQL) that produces a verified verdict for one index recommendation and one N+1 fix. Decisions: ADR 0004-0007. Code starts after 2026-10-30.

Components and data flow:
```
 Target app (PetClinic, source unchanged)                Platform (Spring Boot monolith)
 qopt-starter: request filter (endpoint, request id)     ingest API (project token, 401)
   DataSource proxy -> SQL, duration, app frame,  -----> metadata PostgreSQL (Flyway)
   value shapes only (no bind values)          HTTPS     analyzer: fingerprint, N+1 per request,
   per-request Sampler, bounded async queue,   JSON        full scan via EXPLAIN on snapshot copy
   fail-open                                              recommender: CREATE INDEX, N+1 fix + SQL after-variant
        | JDBC                                            verifier: container per job, replay before/after,
        v                                                   >= 10 runs, Welch-log CI, verdict
 Target PostgreSQL --pg_dump (scaled, seeded)--> snapshot --> isolated PostgreSQL containers
                                                          web UI: problem list, before/after comparison
```

Layout (Maven multi-module at repo root, ADR 0008): `qopt-protocol/` (event records), `qopt-collector-core/` (no Spring), `qopt-spring-boot3-starter/`, `qopt-spring-boot4-starter/`, `qopt-verdict/` (pure statistics), all Java 17; `qopt-platform/` (Spring Boot 4, Java 21); `bench/petclinic/` (pinned app, scaler, seeded workload, snapshot, `run-e2e.sh`), `docker-compose.yml`, `.env.example`.

Steps (each: design note -> code -> tests -> run -> results; update PLAN, LOG, ADRs after each module):
1. [x] ADR 0004-0007, backlog/KPI updates (2026-10-28)
2. [x] Spike: PetClinic `66747e34` (Boot 3.5.6) on PostgreSQL 18.0; natural N+1 (`Pet.visits`) and natural missing-index candidate (`owners.last_name` prefix LIKE) found with seeded scaled data; no injection needed (2026-10-28, `bench/petclinic/README.md`)
3. [x] Skeleton: parent POM with pinned versions, modules, event contract (`qopt-protocol`), docker-compose, Flyway baseline, Maven wrapper, CI (compile + unit tests), README run section; ADR 0008 (2026-11-01)
4. [x] US7.1 project registration and token (401 on invalid token, nothing stored) (2026-11-01, `qopt-platform/README.md`)
5. [x] Collector core + Boot 3 and Boot 4 starters (ADR 0008): US1.1 (adjusted), US1.2, US1.4, US1.3 hook; tests: masking, code location, fault injection (collector down, network cut), one test app per Boot line (2026-11-01)
6. [x] Ingest and storage; NFR4 scan test (no raw bind value in logs or metadata DB) (2026-11-01; platform-level scan and NFR5 endpoint test; end-to-end NFR4 test with the starter still open)
7. [x] Detection US2.1 (N+1, threshold 10; known miss: PetClinic `pets` N+1 repeats 5 times per page) and US2.2 (EXPLAIN on snapshot copy, row threshold) (2026-11-01; generic plans per ADR 0005 amendment; analysis copy configured by `qopt.analysis.*` until wave 3)
8. [x] Recommendations US3.1 (CREATE INDEX) and US3.2 (N+1 fix + SQL after-variant), status `unverified` (2026-11-01, `qopt-platform/README.md`)
9. [ ] Verification US4.1, US4.2: snapshot manager, replay (warm-up 3, n >= 10, interleaved seeded order, statement counts, configurable per-statement latency), pure verdict module with NFR3 synthetic tests (partial 2026-11-01: `qopt-verdict` and the `qopt-replay` engine done; platform verification job done for index suggestions 2026-11-24 (ADR 0012, PR #131), mapping of N+1 suggestions to replay specs open; snapshot registration and storage of verification results done with the database epic, 2026-11-23)
10. [x] UI US5.1, US5.2: built with Thymeleaf + htmx (#59-#63), then replaced by the React SPA `qopt-web` (ADR 0011, 2026-11-24); real data in the SPA need the JSON API of `docs/api/openapi.yaml` in the platform (open)

Database stage (university OLTP rubric, design in `docs/database/`): [x] GitHub issues #41-#51 done 2026-11-23: no default passwords and secret scan in CI, two database accounts (`app_admin` migrates, `qopt_app` runs the platform), migrations V5-V12 reaching the documented 32-table structure in third normal form, users and roles with bcrypt hashes, triggers, procedure, views, masking, grants with default privileges, demo test data (profile `demo`), integration tests comparing migrations with `docs/database/sql`.
11. [ ] One-script defense demo: slow endpoint -> problem with code location -> recommendation -> replay -> before/after with CI (`bench/petclinic/run-e2e.sh`); pilot record `docs/experiments/E0-mvp-pilot.md`

Parallel tracks (each in its own session, branch and PR; PRs reviewed against the ADRs and merged after the owner's OK):
- Wave 1, after step 3: A = step 5 (collector modules only); B = steps 4 and 6 (`qopt-platform` project, auth, ingest, storage); C = statistics part of step 9 (`qopt-verdict` only, NFR3).
- Wave 2, after A and B: D = steps 7 and 8 (detection, recommendations); E = rest of step 9 (snapshot manager, replay, verification job).
- Wave 3: F = step 10 (UI); then step 11 (demo script, pilot record).

Quality rules for the MVP: fail-open starter with fault-injection test (NFR6); raw bind values never logged or stored, with automated test (NFR4); verdict logic pure and unit-tested with synthetic data of known effect (NFR3); measured numbers always carry command, commit and date; no invented results.

MVP risks: PetClinic defects found by the spike depend on the seeded scaled data and the pinned commit (`bench/petclinic/README.md`); the `pets` N+1 is a known detector miss; `schema.sql` adds a duplicate index on every restart, so snapshots must come from a freshly initialised database; synthetic parameters unrealistic; laptop noise -> many `inconclusive`; SQL-level N+1 after-variant differs from real ORM behaviour; Docker socket in platform; starter destabilizes target app.

Cut order for the MVP if time is short: Hibernate metamodel export (name table/FK instead of entity association), bootstrap sensitivity check, UI polish, separate analysis copy (reuse verification container), Docker Compose for the platform itself. Never cut: isolated replay, >= 10 runs, CI, verdict rule, NFR3 test, masking, fail-open.

## Front-end criterion (materials due 2026-11-25; issues with label `frontend`, #93-#106)
- [x] ADR 0011 and draft OpenAPI contract (#93, #94; PR #107)
- [x] `qopt-web` scaffold, shared layer, mock API, app shell, guards, all screens, unit tests (#95-#102; PR #108)
- [x] Playwright e2e SC1, SC2, error paths, axe; CI job `web` (PR #108)
- [x] Lighthouse 95+ desktop and mobile, bundle report (#103; PR #109)
- [x] Documentation `docs/frontend/` (#104)
- [x] Deployment of the static demo (#105): Cloudflare Pages, https://qopt-demo.pages.dev (2026-11-24, `npm run deploy:cloudflare`)
- [x] Retire the Thymeleaf pages (#106): off by default (`qopt.web.server-pages.enabled`), deleted with the JSON API work because their tests still check analysis and verification end to end
- [x] Platform: implement the JSON API of `docs/api/openapi.yaml` (done in the back-end waves B6-B12: all 26 contract operations, SPA on the real API since PR #191)
- [ ] CI: GitHub Actions does not start jobs (account billing, since 2026-11-23); owner

## Front-end review follow-up (review received 2026-12-02)
- [x] R1 Long plan lines no longer widen the page (branch `fix/plan-overflow`): the before/after plan columns were `1fr 1fr`, which never shrink below the longest line; now `minmax(0, 1fr)`, and the plan scrolls in its own block. Reproduced first by `e2e/plans.spec.ts` (page 2303 px wide at 1440 px), which now passes at 1440, 1024 and 390 px
- [x] R2 Plans before and after as trees (branch `feat/plan-trees`, ADR 0043, contract 0.8.0): `VerificationResult.plans` pairs every recorded plan before with the one at the same position after, so an N+1 result shows the child statement against the batch (before, only the unchanged parent plan was sent); the SPA parses `EXPLAIN (FORMAT JSON)`, matches nodes by position and marks "Changed", "Only before", "Only after" in text, with estimated cost and rows per node; actual time is shown only when a plan has `ANALYZE`, which the replay does not run (open: needs a change of the replay protocol). Mock plans are now JSON like the API's
- [x] R2b Actual time per node (branch `feat/explain-analyze`, ADR 0044, owner's decision 2026-12-03): the replay records `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` after the measured runs, in a rolled-back transaction (only SELECT statements are replayed); a failure there leaves the plans out with a note and keeps the measurement. The plan tree shows actual time, rows, loops and shared buffers, and says these come from one instrumented execution, not from the measured runs
- [x] R3 Report per project and period (branch `feat/project-report`, ADR 0045, owner: "a simple form"): page "Project report" from the Verifications page, period 24 h / 7 d / 30 d, totals and tables of problems, suggestions and verifications, CSV download and print (PDF through the browser). Built in the SPA from the existing list operations; no API change; lists are cut at 200 like the screens

## Automated tests criterion (materials due 2026-11-25; issues with label `testing`, #112-#126)
- [x] Baseline coverage measured, strategy, README, defects, criterion map in `docs/testing/` (#112)
- [x] JaCoCo per module with a 70% line gate, aggregate report, `*Test`/`*IT` naming check (#113; PR #127)
- [x] Unit tests of detection, suggestions, verdict, replay (#114; PR #138); jqwik properties (#115; PR #139); PIT (#116; PR #140)
- [x] Database integration tests (#117; PR #128); API role matrix and validation (#118; PR #129)
- [x] Starter conditions and the asynchronous verification workflow with the verification job (#119; PR #131, ADR 0012)
- [x] Contract tests: mock API (PR #134) and backend (PR #133) (#120)
- [x] Load test with saved results (#121; PR #136); Checkstyle and SpotBugs (#122; PR #135)
- [x] SPA component tests with a 70% line gate (#123; PR #130); Playwright page objects SC1-SC3 and error paths (#124; PR #132)
- [x] One CI workflow for all test types, summaries, artifacts (#125; PR #137, ADR 0013); badges in README
- [x] Three full runs in a row without failures (#126; `docs/testing/strategy.md` section 8)
- [ ] Owner: merge the testing pull requests; resolve GitHub Actions billing so CI runs on GitHub

## Testing criterion "Qualitative or Quantitative Testing" (materials to the expert by 2026-12-04; `docs/testing/qa/`)
- [x] Step 0: red `main` diagnosed with run ids; Sonar findings fixed (DEF-18, DEF-19), visual references remade (DEF-20); environment causes recorded (DEF-21 base images, DEF-22 NVD key)
- [x] Test plan with risks and entry/exit criteria, traceability, 60 test cases with a validator, test design (EP, BVA, decision tables, state transitions; 17 test inputs added)
- [x] Cycles 1 and 2 run and reported; retest of E2E-1..7 on `main` (7 of 7 passed); defect log DEF-01..DEF-26; metrics script, charts, dashboard
- [x] Postman/Newman collection of the API on the compose stack (58 requests, 232 assertions per pass)
- [x] Heuristic evaluation and SC2 walkthrough (DEF-26 fixed, UX-01..UX-07 proposed); methods comparison; technical report; criterion mapping
- [ ] Owner (pull request merged 2026-12-05, `NVD_API_KEY` set 2026-12-07; Dependency-Check not yet rerun, DEF-22): decide on the base image update (DEF-21); writing role aligns `docs/ux` with ADR 0021 (DEF-24); decide on UX-06
- [ ] Not done: usability test with participants (UX spec section 9), a chartered exploratory session, load test rerun, NFR1 measurement

## Adaptive UI criterion (materials due 2026-11-25; issues with label `adaptive-ui`, #142-#149)
- [x] ADR 0014, breakpoints shared by Figma and code (#142)
- [x] Relative units, fluid type, container queries (#143); useDevice and SCR-16 Display settings (#144)
- [x] Navigation and panes per device class, watch, 4K, ultrawide, foldable (#145); touch targets, keyboard safety, responsive images (#146)
- [x] 11 device projects: layout, overlap, target, axe Light and Dark, zoom, visual snapshots; in CI (#147)
- [x] Figma pages 08 and 09, fixes, PDF (#148); documentation `docs/adaptive-ui/` (#149)
- [ ] Owner: merge the adaptive pull requests; check the phone layout on a real iPhone (Safari) and Android phone

## Back-end criterion (review 2026-12-02..10; design `docs/backend/`, ADR 0016-0027)
- [x] Architecture, ADRs 0016-0027, implementation plan (`docs/backend/architecture.md`, `docs/backend/implementation-plan.md`) (2026-11-25)
- [x] Wave 1: B1 contract update (PR #160)
- [x] Wave 1: B2 module skeleton, Java 25, `qopt-service-commons`, `qopt-migrate` (PR #159)
- [x] Wave 2: B3 service roles, grants, migrations V14-V17 (PR #161)
- [x] Wave 3: B4 `qopt-ingest` (PR #163); B5 `qopt-worker` (PR #165); B6 `qopt-api` foundation (PR #164)
- [x] Wave 4: B7 Keycloak security (realm PR #158, code PR #167); B13 images (PR #162) and compose stack (PR #170)
- [x] Wave 5: B8 projects, copies, users (PR #174); B9 problems, suggestions (PR #173); B10 verifications, analyses (PR #172); B14 observability (configuration PR #157, code PR #169); all 26 contract operations implemented
- [x] Wave 6: B11 remove `qopt-platform` (PR #188: role `qopt_app` retired by V18, fingerprint in `qopt-service-commons` (ADR 0029), contract diff empty, JaCoCo gate 80% in every module); B12 SPA on the real API, Keycloak back channel, system test, CI job `system` (PR #191)
- [x] Wave 7: B15 quality gates (PR #171: jobs `sonar`, `dependency-scan`, `image-scan`, Dependabot, licence report; Dependency-Check still to be observed in CI with the `NVD_API_KEY` secret; the `system` job of the plan comes with B12/B13)
- [ ] Wave 8: B16 continuous deployment (PR #168: `deploy.yml`, `rollback.yml`, runbook `docs/backend/deployment.md` section 11; not run, waits for the owner's tasks); B17 load and stress test (PR #194: run 2026-11-25 on the local compose stack, virtual threads on and off, results in `docs/testing/load/README.md` section 1; memory limits raised after qopt-api was killed at 512 MB; flaky `VerificationApiIT` fixed; not yet repeated on the Hetzner VM); B18 final documentation (`docs/backend/criterion-status.md`, PRs #189, #192 and the closing pull request); worker resilience and ESCAPE parameter shape (PR #193, ADR 0030)
- [x] B12 follow-up (PR #193, merged 2026-11-25): an `Error` in one worker job no longer stops a listener container (ADR 0030); the collector keeps the placeholder after Hibernate's `escape '\'`, so each JDBC parameter of the PetClinic owner list has one `?` (the list statement is then refused only for its page size, which the worker does not supply)
- [x] Defects of the manual end-to-end test on Spring PetClinic (2026-11-27, report on branch `docs/e2e-petclinic-test`, section 6): [x] E2E-1 N+1 suggestions written by the worker answered 500 in qopt-api (branch `fix/n-plus-one-orm-changes`, ADR 0033, migration V19; owner: check problem 3 and suggestion 3 on the local stack and rerun D1); [x] E2E-2 replay of `fetch first ?` and `= any (?)` (branch `fix/replay-fetch-first-and-any`, ADR 0005 amendment of 2026-11-28: configured row limit 20, offset 0, 16 array elements); [x] E2E-3 parameter shape from the latest execution only (branch `fix/replay-shapes-most-frequent`, ADR 0012 amendment: most frequent shape combination, share in the evidence); [x] E2E-4 empty pane and Verify page on a failed load, E2E-5 "Workload: null", E2E-7 texts and speedup (branch `fix/ui-error-state-and-texts`); [x] E2E-6 duplicate index suggestions (PR #228, ADR 0034, migration V20, API contract 0.5.0)
- [ ] CI/CD criterion (materials to the expert by 2026-12-04): [x] `docs/cicd/README.md` with run evidence and criterion map; [x] Sonar step on `main` fixed (container restart, profiles pinned, 3 bugs fixed; branch `docs/cicd-criterion`); [x] first green `ci` run on `main` (47728993333, 2026-12-07); [x] `docs/cicd/README.md` rewritten for the state of 2026-12-07 with screenshots; [ ] rollback workflow never run; [ ] owner: Pages source "GitHub Actions"; optional: Coolify settings, review rule
- [x] First deployment on `diploma-prod-1` (2026-12-07, by hand through the Coolify API): https://qopt.kulebiakin.com, `docs/backend/deployment.md` section 11.8
- [x] Deployment by the pipeline: [x] GitHub secrets and `PUBLIC_HOST` set; [x] first run deployed but failed its smoke check (Traefik network, fixed by label); [x] a green run from merge to smoke check (`deploy.yml` 47778424212, 2026-12-07)
- [ ] Owner: first sign-in and password change, Keycloak `master` administrator; Telegram bot (placeholder token on the VM); rotate the Coolify API token
- [ ] Owner: manual recheck of the E2E fixes on the local stack (2026-11-30): E2E-1 confirmed (problem and suggestion 3 answer 200, the N+1 change is code); N+1 detected again on a new project from PetClinic run in IntelliJ; the N+1 verification is REFUSED (T1)

## Real-time analytics criterion (materials due 2026-12-04; `docs/realtime/`, ADR 0047)
- [x] Live ingest telemetry (branch `feat/realtime-analytics`, contract 0.10.0): consumer group `qopt-api-live` on `qopt.ingest.batch-received`, 1- and 5-minute windows in Redis, `getLiveIngest` and SSE `streamLiveIngest`, Traefik router without buffering, "Live ingest" card on the Connection page with backoff and the "Live data is unavailable" banner; latency measured 2026-12-03 on the local stack (median 26 ms, p95 40 ms, n = 250)
- [ ] Owner (pull request merged 2026-12-05): review ADR 0047 (proposed); send `docs/realtime/README.md` to the expert
- [x] US6.1 live execution time and p95 per endpoint (branch `feat/live-endpoint-latency`, 2026-12-07): `LiveIngest.slowestEndpoints` (statements, requests, mean and p95 of the statement time over the last 5 minutes, five endpoints) in the snapshot and the stream, table in the "Live ingest" card; ADR 0047 amended
- [x] Live demonstration in production (2026-12-08): synthetic batches for the project `live-demo` from the container `qopt-live-demo` outside Coolify (`scripts/demo/`); card and table checked signed in, two screenshots (`docs/realtime/README.md` section 7)
- [ ] Not done: delay to the browser through the production TLS route and with two `qopt-api` replicas not measured; local latency run not repeated with the per-endpoint query; three small defects of the card (section 7); stop `qopt-live-demo` after the review

## Next engineering phase (decided 2026-11-30; T1-T4 were "after the review")
Order: T1 and T4 first, because they close the central claim of the thesis (a suggestion is verified by replay, not only proposed); then the small defects; T2 and T3 last (T3 is a Could story).
- [x] T1 N+1 replay specs (branch `feat/n-plus-one-replay`, ADR 0035, contract 0.5.1): the worker maps an `N_PLUS_ONE_FIX` (parent statement of the latest detection, child statement, foreign key resolved on the copy, `= any (?)` batches of the fix's batch size) to `Verifier.verifyNPlusOne`; evidence `nPlusOne` (batch form and size, latency per statement, statements per request); `verification_run.latency_ms` is now applied (setting `QOPT_VERIFICATION_N_PLUS_ONE_LATENCY_MS`, default 0); "Queries per request" is per replayed request. Tested with the PetClinic pets/visits N+1 detected by the worker (`NPlusOneVerificationIT`). Owner: rerun the N+1 verification of D1 on the local stack and record verdict and latency
- [x] T4 loop-closing evidence (branch `feat/loop-closing-evidence`, `docs/experiments/loop-closing/`, 2026-11-30): scripted on PetClinic `500158f` with the scaled data. Full scan: detected, IMPROVES (ratio 0.019), accepted, index applied, NOT_DETECTED. N+1: INCONCLUSIVE three times at latency 0 (baseline variation 13.7-42.2 % on the shared container), IMPROVES at the 0.2 ms latency model (ratio 0.56), accepted, batch size applied, NOT_DETECTED. Needed the analysis window (ADR 0036) and the scripts-account fix (ADR 0037)
- [x] T2 scenario documents, stage 1 (ADR 0026 amendment, branch `feat/scenario-documents`): module `qopt-scenario` with the JSON Schema (version 1), reader and headless runner (`validate`, `run`), every verification stores its scenario in the evidence; examples in `docs/scenarios/`
- [x] T2 stage 2 (ADR 0042, migration V23, contract 0.7.0, branch `feat/scenario-versions`): scenario versions per suggestion, `listScenarios`/`createScenario`, `startVerification.scenarioVersionId`, the worker replays a stored version after checking that its change is the suggestion's; JSON editor in the Verify form, prefilled from the scenario of the last verification
- [ ] T2 stage 3 (Could): parameter rules per column (list, distribution, prefix pattern), a scenario generated from the captured workload without a verification, a form generated from the schema
- [x] T3 AI assistant, stage 1 against a recorded provider (ADR 0027 amendment, migration V22, branch `feat/assistant-stub`): answers checked and stored with model, prompt hash and tokens; candidates stored as "Generated, unverified" recommendations (origin ASSISTANT) that go through the same verification
- [ ] T3 stage 2: a real provider (key as a secret, owner's choice), token budget, result-equivalence check for rewrites in `qopt-replay`, origin in the API and the web interface
- [x] Roles of an existing user can be changed (branch `feat/change-user-roles`, ADR 0038, contract 0.6.0): `PUT /users/{userId}/roles` (`setUserRoles`), the own account keeps ADMINISTRATOR, the user's sessions end when the roles change; SCR-13 "Change roles" dialog (US7.2)
- [x] No-suggestion reason for a full scan (branch `fix/no-suggestion-reason`, ADR 0040, migration V21, contract 0.6.1): the worker names a leading-wildcard `LIKE` ("a pattern with a leading wildcard (LIKE '%...') on <column> cannot use a B-tree index") and stores the reason of every full scan without an index in `full_scan_evidence.no_suggestion_reason`; `GET /problems/{id}` serves it as `noSuggestionReason`, which the UI shows in I-05
- [x] Scripts account added by an administrator was refused (found 2026-11-30 while running T4): the qopt-scripts token answered 401 because `addUser` links every account to its Keycloak user; the configured account is now used whatever its link (ADR 0037, branch `fix/scripts-account-created-by-api`)
- [x] Connection status (ADR 0060, migration V26, 2026-12-21): collector heartbeat, states LIVE/IDLE/SILENT/REJECTED/WAITING, dot + word in the switcher, Projects list, Problems header and Connection page
- [ ] Clean up `PLAN.md` and `docs/backend/criterion-status.md` after each of the items above

## AI assistant / chatbot criterion (materials due 2026-12-04; ADR 0046, `docs/ai-assistant/`)
- [x] Back end in qopt-api (branch `feat/ai-assistant`, contract 0.10.0): chat with 5 read-only tools, OpenAI-compatible client with retry and fallback, input guard with EN/RU injection patterns, per-user rate limit and daily token budget, Redis history, `ASK_ASSISTANT`, meters, logs with ids only; tested with a scripted test double
- [x] SPA: "Explain with AI assistant" on the problem screen, chat panel (typing indicator, error with retry, new conversation, label, feedback), hidden when off, "unavailable in the static demo"; Vitest (Cyrillic), axe, Playwright
- [x] Dashboard `assistant.json`, alert group `qopt-assistant` with promtool tests; docs `docs/ai-assistant/` (README table, 01-09, deployment, dialogs)
- [ ] Owner: provide the provider keys; verify model ids and prices on the provider pages (UNVERIFIED on 2026-12-03); the platform is deployed on diploma-prod-1 since 2026-12-07 with the assistant off; production has no project data and the expert has no account (steps in `docs/ai-assistant/README.md`)
- [x] Capture the dialogs with the real model: 14 of 15 cases in production on 2026-12-16, reviewed in `docs/ai-assistant/dialogs/review.md`; 1-user latency and tokens in `08-benchmarks.md`
- [x] Fallback of a second vendor in production: OpenAI `gpt-4.1-mini` behind Gemini, six cases answered by it with the primary unreachable (2026-12-17, `docs/ai-assistant/dialogs/fallback/`)
- [ ] Still open: k6 run with 10 users (`scripts/testing/load/assistant.js`, needs the `qopt-scripts` secret), forced provider failure (case 8), Grafana and chat screenshots
- [ ] Decide whether empty and too long messages should answer `ASSISTANT_INPUT_REFUSED` (design) or keep `VALIDATION_FAILED` (observed)
- [ ] Could: summarization of long conversations, SSE streaming

## Containerization criterion (materials to the expert by 2026-12-04; `docs/containerization/`)
- [x] Trivy fix: `apk upgrade` in the runtime stages (busybox, openssl; nightly run 47006614567); CVE-2026-54428 accepted with reason and expiry; local `scan-images.sh` passes for all five images
- [x] `docs/containerization/`: criterion map, images, containers, variables, diagrams, minimum RAM/CPU; one link in the root README
- [x] `scripts/docker/measure-images.sh` run on `2ced2dc`: build times, sizes before and after, cold start, `docker stats` (`metrics.md`)
- [x] Compose: CPU limits, `json-file` rotation, `stop_grace_period`, Alloy health check, named networks (none `internal:`); `docker-compose.debug.yml`; `scripts/docker/cleanup-ghcr.sh`; stack smoke test and system test pass
- [ ] Owner: decide whether the repository stays public (it is public on 2026-12-07, so `id23cat` needs no grant; before making it private check the demo first)
- [x] Pull request merged; nightly `image-scan` green in run 47639759288 (2026-12-06), recorded in `metrics.md` section 6
- [ ] Later: measure on the Hetzner VM after the first deployment; memory of a replay container during a verification

## Check catalog (owner's request 2026-12-16; `docs/checks/`, ADR 0050)
- [x] Catalog C01-C18 with sources, defense scenario, ADR 0050 (proposed)
- [x] Batch 1 (C03-C09) in worker, API, SPA and assistant, advice only (PR 295)
- [ ] Owner: accept or change ADR 0050
- [ ] Run the defense scenario on PetClinic and keep the records (`docs/checks/defense-scenario.md` section 4)
- [ ] Batch 2 (C10-C15), suggestions for the rewrite checks; ground-truth defects per check id for Exp.1

## Scope tiers
- **MVP / core thesis:** Must stories (12) - collection with code link, N+1 and full-scan detection, index and ORM recommendations, replay verification with verdict, problem list and comparison view, project token.
- **Extended:** Should stories (10) - sampling, missing-index ranking, query rewrite, LLM assistant, write-overhead report, plans view, live metrics, roles.
- **Nice-to-have:** Could (US5.4 report export).
- **Won't:** US5.5 automatic application of changes.
Cut order when time is short: Could, then US6.1, US3.4, US3.3, then other Should.
