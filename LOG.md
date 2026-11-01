# LOG

Append-only session journal. Newest entry at the bottom. Format: date - role - done - files - next - open questions.

## 2026-10-26 - planning/writing agent
- Done: studied BA and defense requirements; created Google Doc template and a filled example for the chosen topic; generated 4 diagrams and 3 mockups; set up this repository (CONTEXT, AGENTS, PLAN, ADRs, backlog, NFR, risks, literature status).
- Files: whole repository initial content.
- Next: owner collects interviews/survey/tool trial and fills yellow placeholders; verify sources; cut to 15-20 pages; then slides and talk.
- Open questions: Bachelor or Master; talk length 5 vs 5-7 min; citation style confirmation; Hibernate/Spring versions; LLM budget; which 3 open-source apps (licenses).
- Also: created GitHub issues #1-#14 (BA tasks, defense, epics E1-E7, literature, dataset). GitHub Projects v2 cannot be edited from agent sessions (GraphQL blocked), so issues must be added to the Project by hand or by an auto-add workflow.

## 2026-10-28 - architecture and coding role
- Done: MVP plan agreed with the owner (vertical slice on Spring PetClinic, PLAN.md Phase 2a). Wrote ADR 0004 (data source proxy starter, decided by owner), ADR 0005 (replay: focused trace replay, SELECT-only MVP, container per job with template databases, measurement protocol incl. statement counts and configurable per-statement latency), ADR 0006 (Welch interval on log times, ratio of geometric means, neutral margin [0.95, 1.05], harmful = CI lower bound > 1.05), ADR 0007 (Spring Boot monolith + Thymeleaf + htmx, Maven), all accepted by the owner. Updated US1.1, US2.2, US4.2 and KPI2, KPI3, NFR3 definitions; BA text not changed (each ADR notes which BA wording it refines). Spike on PetClinic: pinned commit `66747e344ec6d4ec5fce2c603c1b61eeeadda8ff` (Spring Boot 3.5.6, Hibernate 6.6.29), PostgreSQL 18.0, seeded data scaler (100k owners, ~300k pets, ~900k visits, deterministic across two runs). Found a natural N+1 (`Pet.visits` EAGER, 14-17 repeated statements per owner list page) and a natural missing-index candidate (prefix `LIKE` on `owners.last_name` cannot use the default btree under `en_US.utf8`; `text_pattern_ops` index changes the plan). No defect injected.
- Files: `docs/decisions/0004-0007`, `docs/requirements/backlog.md`, `docs/requirements/nfr-and-kpi.md`, `CONTEXT.md`, `README.md`, `PLAN.md`, `bench/petclinic/README.md`, `bench/petclinic/scale-data.sql`, `LOG.md`.
- Next: after 2026-10-30, PLAN.md Phase 2a step 3 (Maven skeleton, docker-compose, Flyway), then US7.1.
- Open questions: support Spring Boot 4 / Hibernate 7 in the starter (current PetClinic `main` is Boot 4.1)? The `pets` N+1 is capped at 5 by page size and stays below the US2.1 threshold of 10 - keep the threshold and report it as a miss, or lower it? Whether to update the BA text for US1.1, US2.2, US4.2, KPI2, KPI3 (owner decides). Docker runs through colima, which was stopped at session start and was started for the spike.

## 2026-10-28 - architecture and coding role (PR #15 review fixes)
- Done: owner review of PR #15. LOG and AGENTS.md record roles, not tools. ADR 0005: N+1 child parameters taken from the parent result within the same run, same ids for the `IN (...)` after-variant, consequence added to limitations. ADR 0006: CV gate precedes interval rules (known conservative choice, kept from BA wording); practical significance note (UI and reports show point estimate and CI). Open questions resolved: Spring Boot 4 / Hibernate 7 out of MVP scope (limitation, future work, ADR 0004); N+1 threshold stays 10, PetClinic `pets` N+1 recorded as a known detector miss.
- Files: `AGENTS.md`, `LOG.md`, `PLAN.md`, `docs/decisions/0004`, `0005`, `0006`, `bench/petclinic/README.md`.
- Next: merge PR #15; after 2026-10-30 PLAN.md Phase 2a step 3.
- Open questions: whether to update the BA text for US1.1, US2.2, US4.2, KPI2, KPI3 (owner decides).

## 2026-10-29 - documentation role (PRs #16, #21, #22, entries added afterwards)
- Done: PR #16 added the rule against AI attribution to `AGENTS.md` and changed the LOG format to record roles. PR #21 added the knowledge base with verification status per note (`docs/knowledge/`: README, finding-problems, sql-optimization, orm-vs-sql, future-work) and linked it from `README.md`. PR #22 added `docs/knowledge/learning-resources.md` (videos, articles, courses by priority, all unchecked). The three PRs had no LOG entries; added here.
- Files: `AGENTS.md`, `LOG.md`, `README.md`, `docs/knowledge/*`.
- Next: open the learning resources and update their status; turn UNVERIFIED notes into verified ones with sources in `docs/literature.md`.
- Open questions: none.

## 2026-10-29 - project management role (university documents)
- Done: added `docs/university/` with Markdown transcriptions of the BA block requirements, the defense requirements, the EHU writing rules (2025) and the topic application, plus the original PDFs and an English summary `requirements-and-deadlines.md`. Redacted the student e-mail address (contains the student ID); the application DOCX is not committed. Resolved: level (bachelor project), talk length 5-7 min, submission recipients and format, page limits, supervisor's name in Cyrillic, affiliation and degree. Updated CONTEXT, PLAN, README, AGENTS (link to the requirements; exception to the no-attribution rule for the AI-use statement). Replaced the stale PetClinic MVP risk in PLAN.md with the spike results. Backlog header no longer claims the same wording as BA Appendix A. Added two hypothetical-index resources and an UNVERIFIED HypoPG pre-screen idea to the knowledge base.
- Files: `docs/university/*`, `AGENTS.md`, `CONTEXT.md`, `PLAN.md`, `README.md`, `LOG.md`, `docs/thesis/README.md`, `docs/requirements/backlog.md`, `docs/knowledge/learning-resources.md`, `docs/knowledge/sql-optimization.md`, `docs/knowledge/future-work.md`.
- Next: owner submits the BA block by 2026-10-30; confirm the open questions in `docs/university/requirements-and-deadlines.md`.
- Open questions: English spelling of the supervisor's name; one or both expert addresses; citation style for the final thesis (IEEE vs. Chicago); defense date; deadlines after the defense.

## 2026-10-29 - coding role
- Done: turned the manual PetClinic spike into a rerunnable script `bench/petclinic/spike.sh` (pinned commit, fresh PostgreSQL container, scaled data created twice with fingerprint comparison, statements per request from the Hibernate SQL log with 3 repeats per URL, EXPLAIN ANALYZE with and without a `text_pattern_ops` index, report with date, commits, image digest and versions). Reference run from commit `8a006f0` reproduces the 2026-10-28 findings (report in `bench/petclinic/results/`).
- Files: `bench/petclinic/spike.sh`, `bench/petclinic/README.md`, `bench/petclinic/results/spike-20261029-215711.txt`, `LOG.md`.
- Next: after 2026-10-30, PLAN.md Phase 2a step 3 (Maven skeleton).
- Open questions: none new.

## 2026-10-29 - project management role (independent reproduction)
- Done: reviewed and merged #30 (`spike.sh`). Ran it unchanged on Linux and it passed. Independently reproduced the PetClinic spike on Linux, manually with PostgreSQL 18.6 Maven binaries (ICU `en-US` collation) and with `spike.sh` on Docker `postgres:18.0`. Counts, data fingerprint, statements per request and plan shapes match the 2026-10-28 README; timings differ (single runs). Small script fixes: port bound to localhost, repo digest recorded, relative log path, readiness failure check, shellcheck clean.
- Files: `bench/petclinic/repro-2026-10-29.md`, `bench/petclinic/raw/2026-10-29-linux/*`, `bench/petclinic/results/spike-20261029-220730.txt`, `bench/petclinic/results/spike-20261029-215711.txt` (path redaction), `bench/petclinic/spike.sh`, `bench/petclinic/README.md`, `LOG.md`.
- Next: the owner reruns `spike.sh` before citing the results in the BA.
- Open questions: none new.

## 2026-10-30 - design role
- Done: redesigned the three Appendix B.5 mockups in Figma in place (US2.1 problem list, US4.1 start verification, US4.2 verification result): one focal point per screen, shared sidebar and top bar components, labels of 1-4 words, minimum 20 px text in the 1440 frame, verdict colour coding. Content fixes: index suggestion uses `text_pattern_ops` (the plain btree index already exists, spike); N+1 code location `OwnerController.processFindForm()` with association `Pet.visits` (eager) instead of `Pet.getVisits()`; missing-index row removed from US2.1 (belongs to US2.2). Exported 2x PNGs.
- Files: `docs/thesis/figures/mockups/` (3 PNG, README with captions), `LOG.md`.
- Next: insert the figures into Appendix B.5 of the BA document.
- Open questions: Appendix A of the BA document still has the old US4.2 wording (mean ratio, no 0.95-1.05 zone), while the US4.2 mockup follows ADR 0006.

## 2026-10-30 - design role (mockups, second version)
- Done: owner rejected the first redesign. Read the final BA document (sections 2.1-2.6, Appendix A and B.5; not changed). Rebuilt the three B.5 mockups from scratch as a light, simple product UI at normal web sizes (Inter, 13-14 px), around one example: N+1 on `Pet.visits` -> place in code -> suggested fix `@BatchSize` -> verification with workload, database copy and number of runs -> result with verdict, median and 95th percentile before and after, speedup, 95% interval against the 0.95-1.05 zone and the 10 + 10 runs. Exported 2x PNGs, replacing the first version.
- Files: `docs/thesis/figures/mockups/` (3 PNG, README), `LOG.md`.
- Next: owner review; insert the figures into Appendix B.5.
- Open questions: the mockups now verify the N+1 fix, not the index suggestion used earlier. The question about the old US4.2 wording in the first entry is closed: the final BA document states US4.2 without the mean-ratio wording.

## 2026-10-30 - coding role (spike script follow-up)
- Done: fixed the two minor notes from the #31 review. `spike.sh` now waits for PostgreSQL through one function with a timeout (60 s, then 30 s after the image's restart) instead of an unbounded second loop; neutral wording in the 2026-10-29 LOG entry. Ran `spike.sh` end to end: passed, same fingerprint and statements per request (21 / 24 / 8); the verification report was not committed because it ran on uncommitted changes.
- Files: `bench/petclinic/spike.sh`, `LOG.md`.
- Next: after 2026-10-30, PLAN.md Phase 2a step 3 (Maven skeleton).
- Open questions: none new.

## 2026-11-01 - architecture and coding role (MVP start, skeleton)
- Done: owner decisions for the MVP start: MVP coding runs in parallel with the defense preparation (not needed for the defense); collector split into a framework-neutral core plus Spring Boot 3 and Boot 4 starters, platform on Boot 4 (ADR 0008, amends ADR 0004 and 0007); PRs reviewed by the architecture role and merged after the owner's OK; CI only compiles and runs unit tests. Built PLAN.md Phase 2a step 3: parent POM with pinned versions (Boot 3.5.16 for the Boot 3 starter, 4.1.2 for the Boot 4 starter and platform), six modules, event contract in `qopt-protocol` with README and unit tests, platform application with Flyway baseline and a Testcontainers integration test, docker-compose for the metadata database, `.env.example`, Maven wrapper, GitHub Actions workflow. Defined parallel implementation tracks in PLAN.md.
- Checked: `./mvnw verify` passes (3 unit tests, 1 integration test on `postgres:18.0`); the platform jar starts against `docker compose` and serves `/`.
- Files: `pom.xml`, `qopt-*/`, `.mvn/`, `mvnw`, `mvnw.cmd`, `docker-compose.yml`, `.env.example`, `.github/workflows/ci.yml`, `docs/decisions/0008-module-layout-and-boot-versions.md`, `docs/decisions/0004`, `0007` (status line), `AGENTS.md` (ownership table), `README.md`, `PLAN.md`, `CONTEXT.md`, `LOG.md`.
- Next: wave 1 tracks A (collector), B (platform ingest), C (verdict) in separate sessions.
- Open questions: none.

## 2026-11-01 - coding role (track C, verdict statistics)
- Done: statistics part of PLAN.md Phase 2a step 9 in `qopt-verdict` (the verdict part of step 9 is done; step 9 stays unticked because the snapshot manager and replay are a later track). Pure API `VerdictCalculator.evaluate(before, after, config)`: input validation, geometric means, ratio of geometric means, Welch interval on log times with Welch-Satterthwaite df, speedup, baseline CV (raw times, divisor n - 1), median and p95 (Hyndman-Fan type 7), ADR 0006 rule in order, `harmful` flag (KPI3), seeded BCa bootstrap of the ratio of arithmetic means as sensitivity check (BCa as named in ADR 0006, no deviation). 32 unit tests: worked examples against SciPy 1.13.1 (commands and output in the test comment), rule boundaries, validation, determinism, Monte Carlo checks.
- Observed (n = 10, seeded, 2,000 repetitions): Welch coverage 0.9595 (CV 5% / 5%) and 0.9600 (CV 3% / 12%); BCa coverage 0.914 (1,000 repetitions); ratio 0.5 at CV 3% IMPROVES 100%; ratio 1.5 DEGRADES 100%; null effect at CV 2% NEUTRAL 96.05%. Two findings: (1) with a true baseline CV of 15% the observed CV of ten runs was at most 10% in 10.6% of repetitions, so those passed the gate and got IMPROVES; all others were INCONCLUSIVE although the interval excluded 1. (2) The ADR 0006 bound (NEUTRAL needs CV <= about 5.2% at n = 10) is reproduced as a deterministic condition, but with sampling noise NEUTRAL reaches one half of repetitions only at CV about 4% (16.5% at CV 5%).
- Checked: `./mvnw verify` passes (Testcontainers needed `DOCKER_HOST` set to the colima socket).
- Files: `qopt-verdict/src/main/java/...` (`VerdictCalculator`, `VerdictConfig`, `VerdictResult`, `VariantSummary`, `BootstrapInterval`, `Verdict`, `Stats`, `BcaBootstrap`), `qopt-verdict/src/test/java/...`, `qopt-verdict/README.md`, `LOG.md`.
- Next: platform uses the module for US4.2 / US5.2 after the replay track; review of the PR by the architecture role.
- Open questions: `harmful` is computed from the interval alone, also when the CV gate gives INCONCLUSIVE (ADR 0006 states it next to rule 3); confirm this reading for KPI3. Whether ADR 0006 and US4.2 should say that about 5% is a necessary bound and that NEUTRAL is typical only up to CV about 4% at n = 10.

## 2026-11-01 - coding role (track C, PR #35 review fixes)
- Done: review of PR #35 (architecture role), test and guard fixes only, formulas unchanged. BCa split into testable parts (`sortedReplicates`, `biasCorrection`, `adjustedLevel`, `bounds`) with hand-computed level checks; `z0` asserted against a one-million-resample reference; skewed worked example where BCa and percentile upper bounds differ by 0.08; worked example at confidence 0.90. Welch coverage now 10,000 repetitions with band [0.94, 0.96]: observed 0.9545 and 0.9529. `decide` and `isHarmful` reject non-finite arguments; `evaluate` rejects run times whose mean or variance overflows; BCa bound is NaN when `1 - a z <= 0`.
- Checked: `./mvnw verify` passes (40 verdict unit tests).
- Files: `qopt-verdict/src/main/java/.../BcaBootstrap.java`, `BootstrapInterval.java`, `VerdictCalculator.java`, `qopt-verdict/src/test/java/...`, `qopt-verdict/README.md`, `LOG.md`.
- Next: architecture role re-review; merge after the owner's OK.
- Open questions: the reviewer's suggested `z0` values (0.009, -0.0008, 0.021) are within Monte Carlo noise of 0; the sign of `z0` is stable only for the skewed example, so it is asserted only there.

## 2026-11-01 - coding role (wave 1 track B: project tokens, ingest, storage)
- Done: PLAN.md Phase 2a steps 4 and 6 in `qopt-platform`. US7.1: single administrator from `QOPT_ADMIN_USER` / `QOPT_ADMIN_PASSWORD` over HTTP Basic (no default password, the platform refuses to start without one); project registration through a Thymeleaf page (`/projects`) and `POST /api/v1/projects`; token = 32 bytes from `SecureRandom`, base64url, shown once, stored only as SHA-256, looked up by digest and re-compared with `MessageDigest.isEqual`. Two security filter chains: ingest (`/api/v1/ingest/**`) bearer token only, stateless, CSRF off; everything else admin-only with CSRF on; error dispatches permitted so that a CSRF rejection shows 403 instead of a misleading 401. Ingest `POST /api/v1/ingest/batches`: 202; 401 before the body is read; 400 for malformed JSON, contract violations, unknown `protocolVersion`, body over 8 MB (also chunked) or more than 5000 statements (both configurable), fields longer than their column. Parsing with Boot 4 Jackson 3 into the `qopt-protocol` records; parser messages are not logged because they can quote input; logs carry counts only. Migrations `V2__projects.sql`, `V3__ingest.sql` (project, ingest_batch, statement_event with `params jsonb`, indexes on project + request id and project + endpoint). Test helper `MetadataDbScanner` (all text, varchar, char, jsonb columns) with positive control and a zero-hit check after normal ingest (raw values and the plain token as markers); `EndpointSecurityTest` (NFR5) walks every request mapping.
- Checked: `./mvnw verify` passes (platform: 26 unit tests, 13 integration tests on `postgres:18.0`). A mutation that opened `/projects` made `EndpointSecurityTest` fail. Smoke run of the jar against a throwaway `postgres:18.0`: README example ingested (202), invalid token 401, 9 MB body 400 with and without chunked encoding, REST registration with `X-CSRF-TOKEN` 201.
- Files: `qopt-platform/pom.xml`, `qopt-platform/README.md`, `qopt-platform/src/**` (packages `project`, `ingest`, `security`, test `testsupport`), `.env.example`, `PLAN.md`, `LOG.md`.
- Next: wave 2 (detection, recommendations) builds on `statement_event`; end-to-end NFR4 test with the starter once the collector lands.
- Open questions: CSRF stays on for `POST /api/v1/projects`, so non-browser clients must fetch a CSRF token from the `/projects` form first; exempting JSON-only admin requests from CSRF would make the REST endpoint usable from scripts (decision for the architecture role). Defaults of 8 MB / 5000 statements per batch must match the collector's batch size.

## 2026-11-01 - coding role (PR #36 review fixes)
- Done: ingest validation now also rejects NUL characters in every string (incl. `jdbcType`, capped at 64), timestamps outside 1970-01-01..9999-12-31, `lineNumber` below -1 (also a CHECK in V3, not applied anywhere shared yet) and unknown JSON fields, so a valid batch cannot fail in the database. A database failure during ingest answers 500 with a generic body and logs only the exception type (its message contains the bound row). Admin user beans moved to `AdminUserConfig` with an `ApplicationContextRunner` test of the startup failure. Scanner also covers `json` and text/varchar/char arrays; positive controls for varchar, json and arrays; Javadoc states that the platform-level negative check cannot fail by construction. 415 added to the `qopt-protocol` README status list (doc only).
- Checked: `./mvnw verify` passes (platform: 36 unit tests, 16 integration tests). A real constraint violation on the second row of a batch gives 500, 0 rows in both tables, one log line without SQL.
- Files: `qopt-platform/src/**`, `qopt-platform/README.md`, `qopt-protocol/README.md`, `LOG.md`.
- Next: owner approval and squash-merge of PR #36.
- Open questions: CSRF on `POST /api/v1/projects` (see previous entry).

## 2026-11-01 - coding role (PLAN.md Phase 2a step 5, collector)
- Done: implemented `qopt-collector-core` (datasource-proxy listener, SQL literal normalization, parameter shapes without values, code location skipping proxy frames, thread-local request context, per-request `Sampler`, bounded dropping queue, daemon batch sender over `java.net.http` with timeouts and bearer token, hand-written JSON matching `qopt-protocol/README.md`, fail-open wrappers) and the Boot 3 and Boot 4 starters (`qopt.*` properties, `DataSource` wrapping by a `BeanPostProcessor` without double wrapping, conditional servlet filter and MVC route interceptor, auto-configuration imports, READMEs). `qopt-protocol` unchanged.
- Checked: `./mvnw verify` passes. 41 core unit tests (normalization, shapes, masking with marker values, code location, JSON escaping, queue overflow, fault injection: URL unreachable, HTTP 500, server that never answers, exceptions in listener and sender), 7 auto-configuration unit tests per starter, one `QoptStarterIT` per starter on `postgres:18.0` with a JDK `HttpServer` stub (endpoint pattern, request id grouping, class and method, success flag, no marker values, first batch within the 2 s flush interval plus 1.5 s slack).
- Files: `qopt-collector-core/`, `qopt-spring-boot3-starter/`, `qopt-spring-boot4-starter/`, `PLAN.md`, `LOG.md`.
- Next: review of the PR; step 6 (ingest) can consume the batches; NFR1 overhead measurement later (out of scope here).
- Open questions: `droppedEvents` also counts events of batches that failed to send (the contract text names only queue overflow); endpoint before a route is matched is reported as `METHOD [unmatched]`; statements on non-request threads are collected as outside a request.

## 2026-11-01 - coding role (PR #37 review fixes)
- Done: addressed the architecture review of PR #37. Normalizer masks to the end of the statement when a plain string contains `\'` (fail closed). Starters bind `qopt.*` inside the guarded code, so malformed values (e.g. `qopt.flush-interval=abc`) disable collection with a warning instead of failing startup. A Spring `DelegatingDataSource` or routing `DataSource` over an already wrapped one is not wrapped again (no double counting). Property metadata comes from `spring-boot-configuration-processor`. URLs with user information are rejected; a warning is logged once when the token would go over plain http to a non-loopback host. Unknown HTTP methods become `OTHER`. JDK proxy detection matches `$Proxy<n>` only. Contract docs (`EventBatch` javadoc, `qopt-protocol/README.md`): `droppedEvents` = queue overflow or failed send (decision of the review; record fields unchanged). Tests: sleeps replaced by polling that fails on timeout; the IT asserts the US1.1 60 s bound and prints the measured arrival; a duplicate-key error quoting the marker e-mail and the captured log output are scanned.
- Checked: `./mvnw verify` passes (48 core unit tests, 10 auto-configuration tests per starter, one IT per starter; first request batch after 1704 ms on Boot 3 and 1666 ms on Boot 4 with a 2 s flush interval, single run).
- Files: `qopt-collector-core/`, `qopt-spring-boot3-starter/`, `qopt-spring-boot4-starter/`, `qopt-protocol/README.md`, `qopt-protocol/.../EventBatch.java`, `LOG.md`.
- Next: owner approval and merge of PR #37.
- Open questions: none new.
