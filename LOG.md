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

## 2026-11-01 - coding role (wave 2 track D: detection and recommendations)
- Done: PLAN.md Phase 2a steps 7 and 8 in `qopt-platform`. Fingerprint = collector-normalized SQL with whitespace collapsed, lower case outside quoted identifiers, `IN (?, ..., ?)` -> `in (?)`; SHA-256 stored per statement, filled by the analysis (ingest code unchanged). Admin endpoints `POST/GET /api/v1/projects/{id}/analysis` (synchronous, replaces the project's problems and recommendations), `GET .../problems?endpoint=&type=&status=`, `GET .../recommendations?problemId=&kind=&status=`. US2.1: per request, a statement followed by >= threshold (default 10) statements of one fingerprint with a placeholder, not necessarily consecutive; problem per endpoint and fingerprint with repeat max and median, affected requests, parent statement, code location, share of endpoint time. US2.2: `EXPLAIN (GENERIC_PLAN, FORMAT JSON)` per SELECT fingerprint on an analysis database (`qopt.analysis.*`, must be a copy restored from a snapshot; skipped with a note when absent, unreachable or older than PostgreSQL 16), `Seq Scan` on a table with `reltuples` above the threshold (default 10,000). US3.1: equality columns, then the first range column from the scan filter; prefix `LIKE` (from stored value shapes) under a non-C collation -> `text_pattern_ops`; skip if `pg_index` shows a covering index. US3.2: child table and FK from `where alias.fk = ?`, parent table from the catalog FK or the parent statement, `@BatchSize` / `default_batch_fetch_size` / `JOIN FETCH` changes, after-SQL template with `fk in ({ids})`, supporting FK index only if missing; association named by table and FK (cut-order fallback). All recommendations `UNVERIFIED`. Migration `V4__analysis.sql`. ADR 0005 amendment: detection uses generic plans, verification still synthesizes values.
- Checked: `./mvnw verify` passes (platform: 75 unit tests, 20 integration tests on `postgres:18.0`). `PetClinicAnalysisIT` on spike-shaped events and a seeded PetClinic copy (20,000 owners): `visits` N+1 found (max 17, median 15.5, 2 requests), `pets` (5 repeats) not found, `owners` full scan for the list and count statements, recommendation `CREATE INDEX qopt_owners_last_name_pattern_idx ON public.owners (last_name text_pattern_ops)` (plain `owners_last_name_idx` exists), and after applying it in a rolled-back transaction the plan for `like 'Abc%'` uses the index; `@BatchSize(size = 32)` fix on `pets -> visits.pet_id` with `where v1_0.pet_id in ({ids})`. One issue found while testing: with the driver's extended protocol `EXPLAIN (GENERIC_PLAN)` fails for every statement (the server expects values for `$n`); the analysis connection now uses `preferQueryMode=simple`.
- Files: `qopt-platform/src/main/java/.../analysis/*`, `qopt-platform/src/main/resources/db/migration/V4__analysis.sql`, `qopt-platform/src/main/resources/application.yml`, `qopt-platform/src/test/java/.../analysis/*`, `qopt-platform/src/test/resources/petclinic/*`, `qopt-platform/src/test/resources/plans/*`, `qopt-platform/src/test/java/.../security/EndpointSecurityTest.java`, `qopt-platform/src/test/java/.../testsupport/AbstractPostgresIT.java`, `qopt-platform/README.md`, `.env.example`, `docs/decisions/0005-replay-design.md`, `PLAN.md`, `LOG.md`.
- Next: wave 3 wires the analysis database to the snapshot restore of `qopt-replay` and feeds `UNVERIFIED` recommendations (before SQL, after-SQL template, parent SQL, FK column, index DDL) into verification; UI lists problems from the new endpoints.
- Open questions: the after-SQL template format (`{ids}` marker, `NPlusOneAdvisor.expand`) must be agreed with track E. Prefix `LIKE` gets an index candidate if at least one execution was prefix-shaped (the PetClinic empty search `'%'` is not); verification decides for the whole mix. One recommendation is stored per problem, so the same index appears twice for the PetClinic list and count statements (deduplication left for the verification job). The parent of an interleaved N+1 is the nearest earlier statement (`pets` for `visits`); for ADR 0005 replay the parent ids come from that statement's result per parent row.

## 2026-11-01 - coding role (PR #38 review fixes)
- Done: addressed the architecture review of PR #38. Fingerprint computed at ingest (no more NULL fingerprints during a run); back-fill only for old rows, keyset by id; every analysis read filters `fingerprint IS NOT NULL`. Prefix-shaped `LIKE` parameters are planned with the constant `'a%'` and `ESCAPE ?` with the backslash (planning aids, ADR 0005 amendment updated): with a parameter the plan stayed a seq scan even with the `text_pattern_ops` index. N+1 counts only SELECT/WITH. Tables with `reltuples = -1` are listed in the run note. Full-scan step bounded by `max-planning-time` (60 s) and `max-fingerprints` (1000), largest total time first, status `PARTIAL` with a note. Problems and recommendations upserted by key (problem: type, fingerprint, endpoint, table; recommendation: problem, kind, index DDL), ids and status kept across runs; undetected problems become `NOT_DETECTED`. Nits: DDL identifiers always quoted, long index names cut with a hash; collation from `datlocprovider` and the ICU/builtin locale; pattern operator class by column type (`text`, `varchar`, `bpchar`; `citext` skipped with a reason); tables resolved by the schema from `EXPLAIN VERBOSE`; placeholder lexer skips comments, strings and pgjdbc `??`; one trailing `;` stripped; `isQuery` skips leading comments; blank analysis username/password = unset; no N+1 after-variant (with a note) for `LIMIT`/`OFFSET`/`FETCH` or extra predicates; V4 (unmerged, edited): index on `problem.analysis_run_id`, recommendation project bound to its problem's project by a composite foreign key. README: identical-value repeats are counted, analysis role non-superuser with SELECT only.
- Checked: `./mvnw verify` passes (platform: 90 unit tests, 21 integration tests on `postgres:18.0`). `PetClinicAnalysisIT`: after applying the recommended index on the copy, the plan uses it and a re-analysis reports 0 full scans (the two `owners` problems become `NOT_DETECTED`, then `OPEN` again with the same ids after the index is dropped); a second run keeps all problem and recommendation ids. New fixture `owners-count-prefix-verbose.json` recorded on `postgres:18.0`.
- Files: `qopt-platform/src/main/java/.../analysis/*`, `.../ingest/IngestRepository.java`, `V4__analysis.sql`, `application.yml`, tests and fixtures under `qopt-platform/src/test/`, `qopt-platform/README.md`, `.env.example`, `docs/decisions/0005-replay-design.md`, `LOG.md`.
- Next: architecture role re-review; merge after the owner's OK.
- Open questions: left as is and listed as limitations: parameter index shift across IN-list lengths within one fingerprint; US2.4 shares can exceed 100% when one fingerprint is both N+1 and full scan.

## 2026-11-01 - coding role (wave 2 track E, replay module)
- Done: new module `qopt-replay` (Java 21, no Spring) for the replay part of PLAN.md Phase 2a step 9. Snapshot container per job (pinned `postgres:18.0` digest, 2 CPUs / 2 GiB applied through the create-container command and read back, `jit=off`, `autovacuum=off`, `shared_buffers=512MB`, `fsync=off`), `pg_restore` of the `pg_dump -Fc` file into a template with SHA-256 and `ANALYZE`, variants by `CREATE DATABASE ... TEMPLATE`, read-only analysis copy (`qopt_reader`, `pg_read_all_data`) for track D. Column inference for `=`, comparisons, `BETWEEN`, `LIKE`, `IN` with alias resolution; refusals instead of guesses; masked `escape ?` restored as `'\'`; pagination parameters only from caller-supplied fixed values. Deterministic sampling (`md5(tuple || seed)`). Index and N+1 workloads (parent ids read in the same run, `IN (...)` after-variant with the same ids). Protocol: calibration once, 3 warm-ups at the calibrated repetition count, n >= 10 interleaved in seeded pairs, `BEGIN ... ROLLBACK` per run, per-statement latency by parking. `VerificationResult` with all runs, `VerdictResult` and evidence. Module registered in the root POM; ADR 0008 amendment.
- Checked: `./mvnw verify` passes (41 replay unit tests, 3 `ReplayIT` tests in about 30 s). Measured numbers with command, commit and date are in the PR body. A first protocol version warmed up with one repetition; in one IT run the first before runs were slower (baseline CV 14%, index verdict INCONCLUSIVE), so warm-ups now use the calibrated repetition count (next run: CV 2.5%). Single runs, not a study.
- Files: `qopt-replay/**`, `pom.xml` (module list only), `docs/decisions/0008-module-layout-and-boot-versions.md`, `LOG.md`.
- Next: wave 3 wires the module into the platform (snapshot registration, verification job, track D recommendations as input, UI). Step 9 stays open until then.
- Open questions: (1) Hibernate binds the owner search's `OFFSET` / `FETCH FIRST` as parameters; the replay refuses them unless the platform supplies fixed values (e.g. the page size seen in the endpoint); who decides these values in wave 3? (2) The LIKE prefix length (default 3) is a recorded assumption, because the length bucket cannot tell `'%'` from `'Abc%'`; it changes the effect size of the PetClinic index case. (3) `fsync=off` in the snapshot container is not named in ADR 0005; it does not affect rolled-back SELECT runs but should be confirmed or added to the ADR. (4) Whether calibration followed by warm-ups at the calibrated count is an acceptable reading of "calibrate once".

## 2026-11-01 - coding role (PR #39 review fixes, replay module)
- Done: addressed the architecture review of PR #39 on `feat/replay`.
  - **Calibration.** It now follows the warm-ups, using the fastest per-execution warm-up time. Warm-up rounds after the first use the provisional count. An evidence note is added when the count is capped or a median stays below 50 ms.
  - **Image and limits.** `ContainerSettings` requires `@sha256:<64 hex>`, and start-up fails unless the image's repository digests contain the pin. The cgroup `cpu.max` and `memory.max` inside the container are read and must match the request.
  - **Restore.** The snapshot is hashed again inside the container with `sha256sum`, and a mismatch fails. `pg_restore --list` header check: a dump from a newer major version is refused, and both versions are recorded. `pg_restore` has a timeout.
  - **Connections.** `CONNECT` is revoked from `PUBLIC` on every database; the template is set `allow_connections false`; the reader gets `CONNECT` only on the analysis copy. Variants use `STRATEGY = FILE_COPY`. The IT now tests read-only mode (25006) and privileges (42501) separately.
  - **Evidence.** It now records `EXPLAIN (FORMAT JSON)` per statement and variant; `prepareThreshold=5`, set explicitly; driver and JVM versions; `plan_cache_mode`; caller-supplied fixed values; and the effective latency per statement. Parking spins for the last 50 µs.
  - **N+1 batch form.** Captured on the pinned PetClinic (Hibernate 6.6.29, `@BatchSize(size = 20)` patch, `bench/petclinic/batchsize-check.sh`): Hibernate emits `pet_id = any (?)` with one array parameter, not `IN (...)`. That form is now the default (`BatchForm.ANY_ARRAY`); `IN_LIST` remains an option. ADR 0005 amendment records this and accepts `fsync=off` for SELECT-only rolled-back runs, to be revisited for US4.4.
  - **Nits.** Placeholders followed by an operator are refused; `batchTemplateOf` requires an exact `=`; `addSuppressed` in the rollback and stop paths; a lost connection during the probe is an error, not a refusal; `IndexChange` checks that the statements read the indexed table; README limitation on frequency-blind sampling.
- Checked: `./mvnw verify` passes twice on `dc6660b` (55 replay unit tests; `ReplayIT` 26.3 s in both runs; whole build 53.8 s and 54.9 s). Numbers with command, commit, date and host: `docs/experiments/replay-it-smoke-2026-11-01.md`. The index verdict was INCONCLUSIVE (CV 11.2%) in one run and IMPROVES (CV 0.7%) in the other. The N+1 cases gave IMPROVES in both runs, with after-medians of 47-50 ms (flagged by the new note). The earlier entry's IT time ("about 30 s") is superseded by these measured times.
- Files: `qopt-replay/**`, `bench/petclinic/batchsize-check.sh`, `bench/petclinic/batchsize-visits.patch`, `bench/petclinic/results/batchsize-20261101-224050.txt`, `docs/decisions/0005-replay-design.md`, `docs/experiments/replay-it-smoke-2026-11-01.md`, `LOG.md`.
- Next: owner approval and merge of PR #39; wave 3 integration. Step 9 stays open.
- Open questions: still open from the previous entry, (1) who supplies pagination values in wave 3 and (2) the LIKE prefix length. New: (3) in a fresh JVM, measured runs are somewhat faster than the warm-ups, so medians can stay just under 50 ms; more warm-up rounds would cost time on every verification. (4) The `bench/petclinic/batchsize-check.sh` report does not flag uncommitted bench files the way `spike.sh` does.

## 2026-11-23 - analysis role (UX specification, Stage 3)
- Done: `docs/ux/` with the UX Design Specification: research reused from the BA block (5 conversations, survey n = 2, published studies, analog benchmarking) with insights and two illustrative personas; navigation scheme with roles and states; three scenarios as user flows (SC1 connect, SC2 investigate and verify, SC3 tech lead decision) with alternative and error flows; screen inventory SCR-01 to SCR-15 with content, validation rules and a message catalogue; visual style (palette with computed contrast ratios, typography, grid, components and states); usability test plan with an empty results template; decision log; traceability; WCAG 2.2 AA checklist. Mermaid sources rendered to PNG and SVG.
- Files: `docs/ux/**`, `README.md`, `LOG.md`.
- Next: Figma design system, screens and prototype, PDF export, UI implementation and accessibility checks (issues with the label `ux`); the owner runs the usability sessions and fills section 9.7.
- Open questions: O1-O6 in section 10 of the specification (cancel status, accept rule in the database, how dump files reach the platform, form sign-in vs HTTP Basic, run limit, DevOps role).
## 2026-11-23 - analysis role (database design, Stage 3)
- Done: database design package `docs/database/` for the university database stage (OLTP rubric): data dictionary generated from the catalog, logical schema and block overview (Mermaid, PNG, SVG), reference DDL of the target structure (32 tables in 8 blocks), functions, triggers, one procedure, views and one materialized view, roles `app_admin` / `app_write` / `app_read` with login roles `qopt_app` / `qopt_report`, default privileges, password hash check, masking of e-mail and name, reference data, synthetic test data with edge cases, negative tests, `run_all.sh`. Root README links the package.
- Checked: `docs/database/run_all.sh --recreate` on a fresh PostgreSQL 17.12 cluster: all scripts applied, 28/28 constraint cases and 9/9 read-only cases rejected, no platform role is a superuser, default privileges applied to a new table. gitleaks 8.21.2 over the full Git history: no leaks.
- Files: `docs/database/**`, `README.md`, `LOG.md`.
- Next: migrations V5-V12 and code (GitHub issues, label `database`); remove local default passwords from `application.yml`, `docker-compose.yml`, `.env.example`.
- Open questions: (1) roles are global (as in US7.2), not per project; (2) ACCEPTED / REJECTED decision statuses read US5.2 ("decide whether to apply") as a recorded decision; (3) the refactoring of the existing V2-V4 tables (normalized workload, problem details) is needed for 3NF and changes existing code paths.

## 2026-11-23 - coding role (issue #41, no default passwords, secret scan)
- Done: removed the local default password `qopt` from `application.yml`, `docker-compose.yml` (now requires `QOPT_DB_SUPERUSER_PASSWORD`) and `.env.example` (all passwords empty, with `openssl rand -hex 16`). New `DatabaseCredentialsCheck` stops start-up with "QOPT_DB_PASSWORD must be set ..." before the data source or Flyway connect (Spring left the unresolved placeholder in place and failed later with a driver error). PetClinic bench scripts use a random password per run (`POSTGRES_PASS`) instead of `petclinic`. Test-only passwords in tests are marked as such. CI job `secret-scan`: gitleaks 8.30.1 (checksum-verified binary) over the full history on pull requests and pushes to main. README: passwords in `.env`, CI secret scan.
- Checked: `./mvnw verify` passes. The issue's `git grep` finds nothing. Jar started without `QOPT_DB_PASSWORD` exits with the message above. Local gitleaks 8.30.1: full history clean; a throwaway clone with one commit adding a generated AWS-style key and secret reports 2 leaks and exit code 1.
- Files: `application.yml`, `docker-compose.yml`, `.env.example`, `.github/workflows/ci.yml`, `README.md`, `qopt-platform/README.md`, `qopt-platform/src/main/java/.../security/DatabaseCredentialsCheck.java`, tests under `qopt-platform/src/test/`, `bench/petclinic/{spike.sh,batchsize-check.sh,README.md}`, `LOG.md`.
- Next: issue #42 (two database accounts).
- Open questions: none.

## 2026-11-23 - coding role (issue #42, two database accounts)
- Done: `docker-compose.yml` mounts `docker/db-init/01_roles.sh`, which runs the single reference script `docs/database/sql/01_roles.sql` (mounted read-only) as the container superuser on an empty volume, with `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_APP_PASSWORD`, `QOPT_DB_REPORT_PASSWORD` as psql variables. `application.yml`: data source `QOPT_DB_APP_USER` (default `qopt_app`) / `QOPT_DB_APP_PASSWORD`, Flyway `QOPT_DB_ADMIN_USER` (default `app_admin`) / `QOPT_DB_ADMIN_PASSWORD`; `DatabaseCredentialsCheck` covers both passwords. Migration `V4_1__app_grants.sql` (between the applied V4 and the planned V5): DML on the six V2-V4 tables and sequences for `app_write`, plus default privileges for tables created later by `app_admin`, so the application keeps working until V12 replaces them. `AbstractPostgresIT` runs `01_roles.sql` in the container with random passwords, migrates as `app_admin`, connects as `qopt_app`; cleanup (`TRUNCATE`) and test fixtures that change structure use an `app_admin` connection. New `DatabaseAccountIT`. Docs: root README, `qopt-platform/README.md`, `.env.example`, `docs/database/README.md` status, `docs/database/security.md`.
- Checked: `./mvnw verify` passes (platform: 94 unit tests, 26 integration tests). `DatabaseAccountIT`: `current_user = qopt_app`, `rolsuper/rolcreaterole/rolcreatedb` false, `CREATE TABLE` through the data source fails with 42501, `flyway_schema_history.installed_by = app_admin`, all public tables owned by `app_admin`. Acceptance run in a separate compose project on an empty volume, with only the `.env.example` variables filled (random passwords): init script created 5 roles, `spring-boot:run` applied V1-V4.1 as `app_admin`, a project registered through the UI, and all 8 platform connections in `pg_stat_activity` were `qopt_app`.
- Files: `docker-compose.yml`, `docker/db-init/01_roles.sh`, `.env.example`, `qopt-platform/src/main/resources/application.yml`, `qopt-platform/src/main/resources/db/migration/V4_1__app_grants.sql`, `.../security/DatabaseCredentialsCheck.java`, tests under `qopt-platform/src/test/` (`AbstractPostgresIT`, `DatabaseAccountIT`, `PlatformApplicationIT`, `MetadataDbScannerIT`, `IngestIT`, `DatabaseCredentialsCheckTest`), `README.md`, `qopt-platform/README.md`, `docs/database/README.md`, `docs/database/security.md`, `LOG.md`.
- Next: issue #43 (V5 reference tables).
- Open questions: (1) a local volume created before this change must be recreated (`docker compose down -v`); there is no migration path from superuser-owned tables, which is acceptable because no shared or production database exists. (2) `05_grants.sql` grants DML `ON ALL TABLES` to `app_write`; applied through Flyway (#49) this also covers `flyway_schema_history`, which the reference run without Flyway does not have. #49 should revoke it there. (3) The analysis database in `PetClinicAnalysisIT` is still reached as the container superuser (a stand-in for the snapshot copy, which `qopt-replay` already serves with the read-only role `qopt_reader`).

## 2026-11-23 - coding role (issue #43, reference tables)
- Done: `V5__reference_tables.sql` creates the 8 tables of block 1 exactly as in `docs/database/sql/02_schema.sql`, replaces the `CHECK` lists on `problem.type/status` and `recommendation.kind/status` with foreign keys (names as PostgreSQL generates them in the reference DDL) and revokes DML on the reference tables from `app_write`. Because Flyway runs repeatable migrations after all versioned ones, V5 first inserts the codes already used by existing rows with a placeholder text (nothing on a fresh database); `R__reference_data.sql` then upserts the real rows. `R__reference_data.sql` = `sql/10_reference_data.sql` without `\set`, `SET search_path`, `BEGIN`/`COMMIT`; `ReferenceDataScriptTest` compares the statements of both files. Java enums for the codes in a new package `reference`; the existing String constants of `Problem` and `Recommendation` now come from them.
- Checked: `./mvnw verify` passes (platform: 95 unit tests, 37 integration tests). `ReferenceDataIT`: enum constants = table codes for all 7 code tables, exact row counts and the 6 transitions, `type = 'UNKNOWN'` rejected with 23503, `qopt_app` cannot update `verdict` (42501), a separate database migrated to 4.1, filled with a project, a run, two problems and a recommendation, then migrated to the latest version keeps all rows and has no placeholder texts left. Local schema comparison (reference scripts vs. migration files applied with psql on `postgres:18.0`): the 8 reference tables and the 4 new foreign keys are identical.
- Files: `qopt-platform/src/main/resources/db/migration/{V5__reference_tables.sql,R__reference_data.sql}`, `qopt-platform/src/main/java/.../reference/*.java`, `.../analysis/{Problem,Recommendation}.java`, tests `.../reference/{ReferenceDataIT,ReferenceDataScriptTest}.java`, `.../testsupport/AbstractPostgresIT.java` (`createPlatformDatabase`), `docs/database/README.md`, `LOG.md`.
- Next: issue #44 (users and roles, V6).
- Open questions: none.

## 2026-11-23 - coding role (issue #44, users and roles)
- Done: `V6__users_and_roles.sql`: `user_account` (case-insensitive unique index on `lower(email)`, `CHECK` that accepts only bcrypt or Argon2id hashes) and `user_role` copied from block 2 of `02_schema.sql`; `project.created_by_user_id`, `project.updated_at` and the remaining `project` constraints of the reference DDL (`project_name_check`, `project_check`, token check renamed to the reference name). Java (Spring JDBC): `UserAccountRepository`, `JdbcUserDetailsService` (sign-in by e-mail regardless of case, inactive users disabled, roles -> `ROLE_<code>`), `AdminBootstrap` (first administrator from `QOPT_ADMIN_USER`, now an e-mail address, and `QOPT_ADMIN_PASSWORD` when no active administrator exists; never overwrites a password), `CurrentUserTransactionManager` (a `JdbcTransactionManager` whose `prepareTransactionalConnection` runs `set_config('qopt.current_user_id', id, true)`, i.e. `SET LOCAL`, for a signed-in user; implemented once), `last_login_at` on `AuthenticationSuccessEvent`, throttled to once a minute because HTTP Basic authenticates every request. Endpoints that were admin-only now need the role `ADMINISTRATOR`. The in-memory administrator is gone. Web slice tests use `TestPlatformUsers` (mocked repository).
- Checked: `./mvnw verify` passes (platform: 98 unit tests, 45 integration tests). `UserAccountIT`: a user with a bcrypt hash signs in (200) and is refused with a wrong password (401); the same user with `is_active = false` gets 401; `ANNA@EXAMPLE.ORG` signs in as `anna@example.org` and `last_login_at` is set; a `DEVELOPER` gets 403 on admin pages and the authority `ROLE_DEVELOPER`; a second account with the same e-mail in other letter case gets 23505; `md5('x')`, plain text and unsalted SHA-256 hex as `password_hash` get 23514; inside a transaction of a signed-in user `current_setting('qopt.current_user_id')` is the user's id, and it is empty again in the next transaction and outside transactions on the pooled connection; the administrator from the environment exists after start-up. Local schema comparison: `user_account`, `user_role` and `project` match the reference except the triggers that V10 adds.
- Files: `qopt-platform/src/main/resources/db/migration/V6__users_and_roles.sql`, `qopt-platform/src/main/java/.../security/*` (new: `PlatformUser`, `UserAccountRepository`, `JdbcUserDetailsService`, `AdminBootstrap`, `CurrentUserTransactionManager`, `CurrentUserTransactionConfig`; changed: `AdminUserConfig`, `AdminProperties`, `SecurityConfig`), `application.yml`, `.env.example`, tests under `qopt-platform/src/test/` (`UserAccountIT`, `AdminUserConfigTest`, `TestPlatformUsers`, `EndpointSecurityTest`, `IngestControllerTest`, `AbstractPostgresIT`), `qopt-platform/README.md`, `docs/database/README.md`, `LOG.md`.
- Next: issue #45 (normalize workload, V7).
- Open questions: (1) `QOPT_ADMIN_USER` must now be an e-mail address (the old default `admin` is gone); existing `.env` files need a change. (2) Which pages the roles other than `ADMINISTRATOR` may use (US7.2) is left for the UI issues; per-project roles stay an open question for the owner.

## 2026-11-23 - coding role (issue #45, normalized workload)
- Done: three migrations instead of one, because the fingerprint text needs `Fingerprints.normalize`, which SQL cannot compute (the issue allows a Java-based migration): `V7__normalize_workload.sql` (expand: `ingest_batch` aligned with the reference, `endpoint`, `code_location`, `query_fingerprint`, `statement_text` created, new nullable columns, endpoints and code locations moved set-based; blank endpoint or request id become NULL), `V7_1__normalize_workload_data` (Java: query fingerprints and SQL texts from the distinct texts, then one set-based UPDATE linking statements; recomputes every fingerprint, so rows without one are covered and the analysis back-fill is gone), `V7_2__normalize_workload_contract.sql` (NOT NULL, old columns dropped, composite foreign keys, CHECKs, defaults and indexes of the design). Ingest (`IngestRepository`) upserts endpoint, code location, fingerprint and SQL text with `INSERT ... ON CONFLICT DO NOTHING` in sorted key order (no duplicates and no lock-order deadlocks between parallel batches), reads the ids back, then inserts the statements; still one transaction per batch. `BatchValidator` rejects blank optional strings with 400 (they would now violate the CHECKs). Analysis reads go through one subquery `AnalysisRepository.STATEMENTS` that joins the shared values back under the old column names, so detectors are unchanged.
- Checked: `./mvnw verify` passes (see PR for counts). `PetClinicAnalysisIT`, `IngestIT`, `MetadataDbScannerIT` pass with the same assertions; only their inspection queries and fixtures name the new tables. `WorkloadMigrationIT`: a database at V6 filled with the spike batches in the old wide form (the first batch without fingerprints) migrates to the latest version, keeps all statements, stores each SQL text once, and the analysis gives the same problems and recommendations (all fields except database ids) as the same batches ingested by the new code; 8 parallel ingests of batches sharing SQL create no duplicate texts, fingerprints, endpoints or code locations (3 runs, all green). Local schema comparison: the six workload tables are identical to the reference.
- Files: `qopt-platform/src/main/resources/db/migration/{V7__normalize_workload.sql,V7_2__normalize_workload_contract.sql}`, `qopt-platform/src/main/java/db/migration/V7_1__normalize_workload_data.java`, `.../ingest/{IngestRepository,BatchValidator}.java`, `.../analysis/{AnalysisRepository,AnalysisService}.java`, tests (`WorkloadMigrationIT`, `BatchValidatorTest`, `IngestIT`, `PetClinicAnalysisIT`, `MetadataDbScannerIT`, `PlatformApplicationIT`), `qopt-platform/README.md`, `docs/database/README.md`, `LOG.md`.
- Next: issue #46 (normalize analysis results, V8).
- Open questions: (1) `V7_1` calls the application's `Fingerprints.normalize`; if that function changes later, re-running the migration on an old database would compute different texts (Flyway never re-runs it on a migrated database). (2) Lock duration: `statement_event` is locked (ACCESS EXCLUSIVE) for the whole of `V7` and of `V7_2`; with today's data volume this is well under a second, for a large installation the update of every row in V7/V7_1 and the column drops would need a maintenance window.

## 2026-11-23 - coding role (issue #46, normalized analysis results)
- Done: `V8__normalize_analysis.sql`: `analysis_run` aligned with the reference (`snapshot_id` without its foreign key until V9, `started_by_user_id`, CHECKs, defaults, cascade, `UNIQUE (id, project_id)`, indexes); `problem_detection`, `n_plus_one_evidence`, `full_scan_evidence`, `index_recommendation`, `orm_fix_recommendation`, `rewrite_recommendation` created; data moved set-based (each problem's last run becomes its detection, the parent statement's fingerprint is found through `statement_text`, the CREATE_INDEX table comes from the problem's full-scan columns); moved columns dropped; problem and recommendation ids unchanged. `AnalysisRepository.saveRun` writes run, problem upserts, detections with evidence and recommendation upserts with their detail row in one transaction; the Java status update stays until `complete_analysis_run` exists (#48). Problem and recommendation reads join the latest detection, evidence and detail rows; the Java records and the REST answers are unchanged.
- Design change (owner decision, comment on #46): `orm_fix_recommendation.parent_table` is nullable (NULL = parent table not resolved), because `NPlusOneAdvisor` proposes fixes without a parent table when neither the catalog nor a parent statement names it; changed in `docs/database/sql/02_schema.sql`, `data-dictionary.md` and V8 together. `AnalysisProperties` now refuses `n-plus-one-threshold < 2` and `full-scan-row-threshold < 1`, the bounds of the `analysis_run` CHECKs.
- Checked: `./mvnw verify` passes (platform: 100 unit tests, 49 integration tests). `PetClinicAnalysisIT` passes with the same assertions (inspection queries name the new tables); after the second run the two full-scan problems are NOT_DETECTED with their one detection of run 1 and its evidence, the N+1 problem has two detections. `AnalysisMigrationIT`: a database at 7.2 with an N+1 problem, a full-scan problem (NOT_DETECTED) and both recommendation kinds, with ids that do not start at 1, migrates and keeps every id; the repository reads back the same values (parent SQL resolved, evidence, ORM changes, index table). `AnalysisStorageIT`: an N+1 fix without parent table is stored and read back. `run_all.sh` with the changed reference passes; local schema comparison: the analysis and recommendation tables are identical except the triggers of V10 and the snapshot foreign key of V9.
- Files: `qopt-platform/src/main/resources/db/migration/V8__normalize_analysis.sql`, `.../analysis/{AnalysisRepository,AnalysisProperties}.java`, tests (`AnalysisMigrationIT`, `AnalysisStorageIT`, `AnalysisPropertiesTest`, `PetClinicAnalysisIT`, `ReferenceDataIT`), `docs/database/sql/02_schema.sql`, `docs/database/data-dictionary.md`, `docs/database/README.md`, `LOG.md`.
- Next: issue #47 (snapshots, verification, history and audit tables, V9).
- Open questions: `Problem.statementSql` and the N+1 parent SQL now come from `query_fingerprint.fingerprint_sql` (the issue's choice), i.e. the normalized fingerprint text (lower case outside quotes, IN lists collapsed) instead of a sample statement; identical for Hibernate's SQL in the tests, different for hand-written SQL with upper-case keywords.


## 2026-11-23 - design role (UX visual direction, before issue #55)
- Done: reviewed the existing mockups (B.5 PNGs from `docs/diagrams/src/mock.html`, the Figma mockups in `docs/thesis/figures/mockups/` on branch `docs/mockups-b5`) and drew five visual directions on SCR-05 and SCR-09 for the owner (shared outside the repository). The owner chose "Workbench". Recorded in the UX specification: decision D19, D2 amended (detail pane on Problems), navigation pattern 3.2, SCR-05 detail pane, SCR-06 as pane or full page, SCR-09 summary and decision column, colour tokens (teal accent `#0F766E`, hover `#115E59`, `color.nav.active.bg` `#E6F4F2`, new role `color.bg.sidebar`), typography (Geist and Geist Mono, OFL-1.1, body 13 px), grid and shape (200 px sidebar, 16 px gutters, 24 px padding, radius 4/6, buttons 32 px and 40 px), components (Metric row replaces Metric card; Detail pane added), accessibility checklist rows 4 and 11.
- Review findings on the old mockups, to be fixed in Figma (#55, #56): labels outside the glossary ("Not verified", "Suggested fixes", "Recommendation"), 4 sidebar items instead of 5, a visible query value (`lastName=Abc`, against US1.4 and D18), list and details merged, verdict not leading on the result, no decision panel.
- Checked: `python3 docs/ux/tools/contrast.py` passes (27 pairs) and its output matches the contrast table of section 6.2 row for row. Geist licence checked on the font's repository (SIL OFL 1.1).
- Files: `docs/ux/ux-specification.md`, `docs/ux/tools/contrast.py`, `LOG.md`.
- Next: issue #55 (Figma foundations and components) built on the amended section 6.
- Open questions: the teal accent and the green "Improves" verdict are close in hue; the specification keeps them apart by form (filled verb buttons versus chips with icon and word). To be checked with real users in the usability sessions (section 9).

## 2026-11-23 - design role (issue #55, Figma foundations and components)
- Done: created the Figma file "Query Optimizer UX" (https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV) with pages 00-07. Page 00: cover, how to read, legend of IDs, page links. Page 01: 29 colour variables (collection Color, mode Light) plus Spacing, Radius and Size collections with scopes and web code syntax; 9 text styles (Geist, Geist Mono); effect style `shadow/overlay`; grid style `grid/desktop-1440`; contrast board with the 27 pairs of `contrast.py`; layouts of the app shell, Problems with detail pane and the verification result. Page 02: all components of spec 6.5 (Workbench direction, D19) as component sets with variants, descriptions and rule annotations; Lucide icon set. `docs/ux/figma.md` describes the file; exports in `docs/ux/figma/`.
- Checked: every component group screenshotted in Figma and fixed (clipping, hug sizing, focus ring rendering, text wrapping); a script confirms all 1,726 solid fills and strokes on page 02 are bound to variables; contrast values copied from the script output.
- Files: `docs/ux/figma.md`, `docs/ux/figma/foundations.png`, `docs/ux/figma/components.png`, `docs/ux/README.md`, `LOG.md`.
- Next: #56 (key screens with all states) on pages 03-05.
- Open questions: (1) suggestion kind labels differ between the glossary (Add index, Fix repeated queries, Rewrite query) and SCR-06/SCR-07 (ORM change, Query change); asked on #55. (2) Figma comments cannot be created through the plugin interface, so rules and "why" lines are Figma annotations. (3) Exports are at 1x; page 02 at 2x would be about 12,600 px wide.
## 2026-11-23 - coding role (issue #47, snapshots and verification storage)
- Done: `V9__snapshots_and_verification.sql`: `database_snapshot`, `recommendation_status_history`, `verification_run` (with the partial unique index `verification_run_one_active_uq`), `verification_measurement`, `verification_verdict`, `audit_log` copied from `02_schema.sql`; foreign key `analysis_run.snapshot_id`; DML on history and audit log and UPDATE on measurements and verdicts revoked from `app_write`. `qopt-platform` now depends on `qopt-replay` (ADR 0008 layout; needed for the result types). New package `verification`: `SnapshotRepository.register`; `VerificationRepository.request` (QUEUED; the 23505 of the partial unique index becomes `VerificationAlreadyActiveException`, "already running or queued"), `claimNext` (oldest QUEUED job, `FOR UPDATE SKIP LOCKED`, sets RUNNING), `storeResult` (one transaction: parameters the replay used into the columns of `verification_run`, the rest of `Evidence` as JSON, every raw run in batches with 1-based `sequence_no`, the verdict with bootstrap bounds), `fail`, `refuse`, `find`. Until the V10 trigger exists, storing the verdict also sets the job to DONE in Java. Evidence JSON keys documented in `design.md` section 3.4.
- Checked: `./mvnw verify` passes (platform: 100 unit tests, 53 integration tests). `VerificationIT`: two concurrent requests for one recommendation give one job and one `VerificationAlreadyActiveException` with SQLSTATE 23505 underneath; a refused or failed job keeps its reason and frees the recommendation for a new request; two claims take the oldest and then the next job; a replay-shaped result (3 warm-up rounds, 10 interleaved measured runs per variant, verdict from `VerdictCalculator`) round-trips: status DONE, columns (digest, seeds, latency 0.500 ms, 2 CPUs, 2048 MB), all run times in order, verdict and bootstrap bounds, evidence JSON; medians computed with the expression of `v_verification_summary` (percentile_cont over measured runs) equal the Java medians of the same runs. Local schema comparison: the six new tables are identical to the reference except the triggers of V10.
- Files: `qopt-platform/src/main/resources/db/migration/V9__snapshots_and_verification.sql`, `qopt-platform/src/main/java/.../verification/*`, `qopt-platform/pom.xml`, `pom.xml` (dependency management), `qopt-platform/src/test/java/.../verification/VerificationIT.java`, `docs/database/design.md`, `docs/database/README.md`, `LOG.md`.
- Next: issue #48 (functions, triggers, procedure, views, V10 and V11); then switch the median check to `v_verification_summary` and remove the Java DONE update.
- Open questions: (1) the view `v_verification_summary` comes with V11 (#48), so this issue's median check uses the view's expression directly; #48 repeats it through the view. (2) The N+1 batch form is not part of `Evidence`, so the caller passes it to `storeResult`.

## 2026-11-23 - coding role (issue #48, functions, triggers, procedure, views, masking)
- Done: `V10__functions_and_triggers.sql` = `docs/database/sql/03_functions_triggers.sql` without psql commands, plus `GRANT EXECUTE` on `complete_analysis_run` to `app_write` (new functions are not executable by PUBLIC). `V11__views_and_masking.sql` = `sql/04_views.sql` without psql commands, plus `GRANT EXECUTE` on the two masking functions to `app_read` (whoever reads a view needs EXECUTE on its functions) and the revoke of DML on views. `LogicScriptsTest` checks that each migration starts with exactly the statements of its reference script and adds only GRANT/REVOKE. Code: `saveRun` ends with `CALL complete_analysis_run(?)` (Java status updates removed); problems read from `v_problem_list` joined with the evidence of the last run, recommendations from `v_recommendation_overview`; `VerificationRepository.summary` reads `v_verification_summary`; the interim Java DONE update is gone (trigger); `AnalysisRepository.changeRecommendationStatus` sets `qopt.status_reason` with `SET LOCAL`; `EndpointStatsRefresher` (scheduled, default 15 min, off in tests) refreshes `mv_endpoint_daily_stats` as the owner `app_admin` with the migration credentials; the first refresh is plain because the view is created `WITH NO DATA`, later ones `CONCURRENTLY`. Choice documented in `security.md` section 1.
- Checked: `./mvnw verify` passes (platform: 104 unit tests, 59 integration tests). Local schema comparison: the WHOLE schema produced by the migrations is identical to the reference scripts (grants still differ until V12). `DatabaseLogicIT` (as `qopt_app`): N+1 evidence for a full-scan problem, change of problem type, UNVERIFIED -> ACCEPTED, VERIFIED without verdict, verdict for a QUEUED job and a measurement after DONE all give 23514; editing a stored verdict gives 42501; storing a verdict as a signed-in tech lead sets the job DONE and the recommendation VERIFIED with exactly one history row carrying the user id and the same timestamp as the job's `finished_at` (one transaction); ACCEPTED with a reason writes user and reason; audit rows for the job; `v_user_account_masked` gives `a***@example.org` and `A. P.`; `complete_analysis_run` of an unknown run gives P0002; `qopt_app` cannot refresh the materialized view (42501), the job can, and its rows add up to the stored statements. `VerificationIT` checks medians through `v_verification_summary` now. `PetClinicAnalysisIT` (NOT_DETECTED and re-OPEN) passes with the procedure.
- Files: `qopt-platform/src/main/resources/db/migration/{V10__functions_and_triggers.sql,V11__views_and_masking.sql}`, `.../analysis/AnalysisRepository.java`, `.../verification/VerificationRepository.java`, `.../maintenance/{EndpointStatsRefresher,SchedulingConfig}.java`, `application.yml`, `.env.example`, tests (`DatabaseLogicIT`, `AbstractVerificationIT`, `VerificationIT`, `LogicScriptsTest`, `EndpointStatsRefresherTest`, `AbstractPostgresIT`), `docs/database/security.md`, `docs/database/README.md`, `qopt-platform/README.md`, `LOG.md`.
- Next: issue #49 (grants, V12, privilege tests).
- Open questions: none.

## 2026-11-23 - coding role (issue #49, grants and privilege tests)
- Done: `V12__grants.sql`: (1) revokes all rights of `app_read`/`app_write` on tables, sequences, functions and procedures and their default privileges for `app_admin` (removes the interim grants of V4_1 and the per-migration grants of V5-V11); (2) the statements of `docs/database/sql/05_grants.sql` (`LogicScriptsTest` checks they appear unchanged); (3) revokes every right on `flyway_schema_history` from both roles (the `ON ALL TABLES` grants of 05 reached Flyway's table, which the reference scripts do not have). `DatabasePrivilegesIT`: explicit access decision per table (`DECISIONS`: read-write, read-only, personal, evidence, migrations only), a guard that fails for any table without one, the rights of `qopt_report` and `qopt_app` per decision via `has_table_privilege`, no TRUNCATE for either; the cases of `sql/91_check_read_role.sql` as `qopt_report`; reference data, audit log, history, evidence updates, TRUNCATE, matview refresh and Flyway's table denied to `qopt_app`; `sql/92`: no platform role with superuser-like attributes, a new table of `app_admin` gets the default rights, a new function is not executable by the application. Checklist of `security.md` section 3 added to `AGENTS.md` ("Database"); there is no PR template in `.github/`.
- Checked: `./mvnw verify` passes (platform: 105 unit tests, 98 integration tests incl. 33 parameterized table cases). Local comparison (reference scripts vs. migration files): schema AND grants identical (table and column privileges, default ACLs, routine ACLs). Guard shown once with a temporary `V13__guard_demo.sql` adding `guard_demo`: `everyTableHasAnAccessDecision` failed with "but found these extra elements: ["guard_demo"]"; the file was removed, not committed.
- Files: `qopt-platform/src/main/resources/db/migration/V12__grants.sql`, `qopt-platform/src/test/java/.../database/DatabasePrivilegesIT.java`, `.../reference/LogicScriptsTest.java`, `AGENTS.md`, `docs/database/security.md`, `docs/database/README.md`, `LOG.md`.
- Next: issue #50 (test data behind a demo profile).
- Open questions: the first full `./mvnw verify` of this branch failed once in `qopt-spring-boot4-starter` (`QoptStarterIT`, NFR4 marker check on the captured log output; the module is not touched here); three reruns of the module and the next full build passed. The marker that matched was not kept, so this is an unexplained intermittent failure to investigate.

## 2026-11-23 - coding role (issue #50, demo test data)
- Done: `qopt-platform/src/main/resources/db/testdata/R__test_data.sql` = statements of `docs/database/sql/20_test_data.sql` without psql commands, preceded by a guard that stops with a clear message if the demo data are already loaded (`TestDataScriptTest` keeps the two files in step). Choice: a repeatable migration rather than `V1000__test_data.sql`, because repeatables run after all versioned migrations (data always fit the newest schema) and a `V1000` would make later `V13`... migrations of a demo database out of order. Profile `demo` (`application-demo.yml`) adds the location `classpath:db/testdata`; the default profile never loads it. The seed data contain an active administrator with an unknown password, so the demo profile sets `qopt.admin.create-if-missing=true`: the configured `QOPT_ADMIN_USER` is created if no user with that e-mail exists (default behaviour of #44 unchanged otherwise). README: "Run with demo data", data are synthetic.
- Checked: `./mvnw verify` passes (platform: 107 unit tests, 102 integration tests). `DemoDataIT` (own database `qopt_demo`, profile `demo`): 1406 statements, 5 problems, 5 recommendations, 5 verifications, 52 measurements, 3 projects, 6 seed users (plus the configured administrator), status history and audit rows written by the triggers, the ACCEPTED decision with its reason; the signed-in administrator sees the 3 projects on `/projects` and 5 problems and 5 recommendations through the API; `R__test_data.sql` is the last applied script. `PlatformApplicationIT`: the default profile applies no test data script and has no seed users, only reference data.
- Files: `qopt-platform/src/main/resources/{db/testdata/R__test_data.sql,application-demo.yml}`, `.../security/{AdminProperties,AdminBootstrap}.java`, tests (`DemoDataIT`, `TestDataScriptTest`, `AdminUserConfigTest`, `PlatformApplicationIT`, `AbstractPostgresIT`), `README.md`, `docs/database/test-data.md`, `docs/database/README.md`, `LOG.md`.
- Next: issue #51 (schema matches documentation, constraints, transactions).
- Open questions: the demo projects' ingest tokens are derived from known strings in the script (`sha256('test-token-<name>')`), so anyone who reads the script can ingest into a demo database; acceptable for synthetic demo data, never for a real installation.

## 2026-11-23 - coding role (issue #51, schema, constraint and transaction tests)
- Done: `SchemaMatchesDocumentationIT` (no Spring context): container A runs `01_roles.sql` as the superuser and `02`-`05`, `10` as `app_admin` (`SET ROLE`, as `run_all.sh` does through its login); a fresh database in the shared container is migrated by Flyway (incl. the Java step V7_1); `SchemaComparison` normalizes both `pg_dump --schema-only --no-owner --no-privileges` outputs (comments, settings and `\restrict` lines dropped, columns of each table sorted, Flyway's table ignored, statements keyed by first line) and compares table/column/default/routine privileges; differences are reported per statement with `-`/`+` lines. `ConstraintsIT`: the 28 cases are parsed from `docs/database/sql/90_check_constraints.sql` (so they cannot drift), a test asserts there are 28, each runs as `qopt_app` in its own rolled-back transaction on a database migrated with the demo test data and must give the script's SQLSTATE. `TransactionsIT`: a batch whose last statement is invalid (400) or rejected by the database after the shared rows were written (500) leaves batches, statements, SQL texts, fingerprints, endpoints and code locations unchanged; an analysis run whose recommendation insert fails after problems, detections and evidence were written leaves no row of that run (and a later run succeeds). CI job `database-scripts`: `run_all.sh` on a throwaway `postgres:18.0` with generated passwords (not a Java IT; those stay local).
- Checked: `./mvnw verify` passes (see PR for counts). The schema comparison found no difference. Shown once with a temporary `V13__type_demo.sql` (`ALTER TABLE ingest_batch ALTER COLUMN app_name TYPE varchar(300)`): `== CREATE TABLE public.ingest_batch (` / `- app_name character varying(200) NOT NULL,` / `+ app_name character varying(300) NOT NULL,`; the file was removed (a first attempt on `endpoint.name` was refused by PostgreSQL because a view uses the column). The CI job script was rehearsed in an `ubuntu:24.04` container against `postgres:18.0`: 28/28, 9/9 and 2/2 checks, "ALL CHECKS PASSED". GitHub Actions itself is still blocked by billing.
- Files: `qopt-platform/src/test/java/.../database/{SchemaMatchesDocumentationIT,SchemaComparison,ConstraintsIT}.java`, `.../analysis/TransactionsIT.java`, `.../testsupport/AbstractPostgresIT.java` (`schemaDump`), `.github/workflows/ci.yml`, `docs/database/README.md`, `LOG.md`.
- Next: the database epic #41-#51 is complete; wave 3 (verification job wiring, UI) can use the repositories. Owner: fix GitHub Actions billing so that CI runs again.
- Open questions: the intermittent `QoptStarterIT` failure noted for #49 did not recur in this session.


## 2026-11-23 - design role (issue #56, Figma key screens with all states)
- Done: page 05 Screens in "Query Optimizer UX": 88 frames of 1440 x 900 in 14 sections (SCR-01 to SCR-14), every state of the issue table, role variants (SCR-02, SCR-04, SCR-07, SCR-09, SCR-12), dialogs as overlays, toasts, annotations with step, stories, reason and interactions on every frame, the example-values tag on every frame. Message texts copied from 5.11; banner messages split into title (first sentence) and text (rest) so nothing is repeated. Library additions for the screens are listed in `docs/ux/figma.md`. Cover status updated.
- Checked: each screen group screenshotted and fixed (clipped values in dialog fields, details spacing, label overlap in the worse chart, tag position); a script over page 05 found no unbound colour (10,351 fills and strokes checked) and every frame has an annotation and the example tag.
- Files: `docs/ux/figma.md`, `docs/ux/figma/screens/*.png` (20 key frames), `LOG.md`.
- Next: #57 (scenarios, navigation and the clickable prototype on pages 03, 04, 06).
- Open questions: (1) suggestion kind labels (asked on #55, unanswered); (2) O1 (CANCELLED status) affects the Cancel verification frames; (3) O3 (how a pg_dump file reaches the platform) affects the add-database-copy dialog; (4) the screens' metric and run values for the non-Improves verdicts are examples chosen to follow ADR 0006, not measurements.
## 2026-11-23 - design role (visual style redesign, step 1: directions)
- Done: Figma page `00 Directions`: SCR-06 (N+1 with suggestions) and SCR-09 (Improves, tech lead) in three directions (A Cool light, B Night, C Ink), each with palette, contrast pairs, type scale and sample components. Implemented as extra modes "Direction A/B/C" on the `Color` and `Radius` collections and a new `Typography` collection (font family and style as variables, text styles bound to them); default modes unchanged, so pages 01-05 look as before. Exports and token data in `docs/ux/figma/directions/`.
- Checked: all 27 contrast pairs pass AA in every direction (same formula as `contrast.py`); rows screenshotted in Figma.
- Files: `docs/ux/figma/directions/*`, `LOG.md`.
- Next: wait for the owner's choice; then step 2 on this branch.
- Open questions: which direction (A, B, C or a mix); whether dark mode is required for the product build (#59) or only in Figma.

## 2026-11-23 - design role (visual style redesign, step 2: Light and Dark, issue #79)
- Done: owner chose direction A for Light and B for Dark. Figma: `Color` collection now has modes Light (A values) and Dark (B values), new tokens `color/indicator` and `color/overlay/scrim`; accent rebound so it appears only on primary buttons and the focus ring (66 text and icon uses to `text/primary`, 30 marks to `indicator`, share and progress bars to `text/secondary`, 23 scrims to `overlay/scrim`); radius 6/8 px, badges 6 px; softer `shadow/overlay` and 1 px borders on dialogs; secondary buttons with a light border; Typography collection kept with one mode (same fonts in both modes). Page 01 colour section rebuilt with Light and Dark panels and both contrast boards; page 05 gained a "Dark mode (preview)" section (6 frames). Direction page and extra modes removed. Spec 6.1 (principle 2), 6.2 (Light/Dark table and both contrast tables), 6.3 (font variables), 6.4 (radius, borders), D13 and D19 notes, new D20. `contrast.py` holds both palettes and checks 27 pairs per mode.
- Checked: `python3 docs/ux/tools/contrast.py` exits 0 (54 of 54 pairs pass); Figma foundations board shows the same ratios; components page re-stacked without overlap; light and dark key frames screenshotted.
- Files: `docs/ux/ux-specification.md`, `docs/ux/tools/contrast.py`, `docs/ux/figma.md`, `docs/ux/figma/{foundations,components}.png`, `docs/ux/figma/screens/*.png`, `docs/ux/figma/screens/dark/*.png`, `docs/ux/figma/directions/README.md`, `LOG.md`.
- Next: #57 (prototype) on the new style; #59 implements the tokens as CSS custom properties with both modes.
- Open questions: whether the product offers a theme switch or follows the system setting (`prefers-color-scheme`); proposal: follow the system setting with a manual override in the account menu (#59).

## 2026-11-23 - design role (issue #57, scenarios, navigation and interactive prototype)
- Done: Figma page 03 Scenarios (SC1-SC3 step cards with every alternative and error branch of section 4; each screen name links to its page 05 frame), page 04 Navigation (sitemap linked to frames, page states, role matrix of 3.3), page 06 Prototype (33 copies of page 05 frames, start points SC1 Connect, SC2 Verify, SC3 Decide; click and timer interactions, sidebar and breadcrumbs on every frame; branch hotspots named in a "Prototype:" annotation on each frame). Button, Icon button, Tab, Filter and Checkbox change variant on hover (Button also on press). Spec section 8 gets the links; `figma.md` lists start points and how to view.
- Checked: a script over page 06 counts 351 links, no dead end, all frames reachable except the SC1 start frame; pages 03 and 04 screenshotted and fixed (arrow heads, label overlap).
- Files: `docs/ux/ux-specification.md` (section 8), `docs/ux/figma.md`, `docs/ux/figma/{scenarios,navigation}.png`, `LOG.md`.
- Next: #58 (PDF of the UX Design Specification), then the UI build (#59).
- Open questions: (1) sharing "anyone with the link can view" only if the owner confirms on #57; (2) GitHub Actions jobs do not start since at least #69 ("recent account payments have failed or your spending limit needs to be increased"); CI checks on PRs fail until billing is fixed.

## 2026-11-23 - coding role (concise database documentation)
- Done: shortened the prose of `docs/database/`. README: one bulleted "Validation" list and a three-line "Status" replace the long run-on status paragraph; design.md: shorter sections 1 and 4, the `verification_run.evidence` row summarized, section 8 as a short rule list plus one migration table (duplicate issue list removed); security.md: shorter role, refresh, superuser, default privilege and secret paragraphs, gitleaks version corrected to 8.30.1 (the version CI pins); test-data.md: shorter loading paragraph. Headings and section anchors unchanged; data dictionary (generated) and SQL untouched.
- Checked: all section anchors referenced from other files still exist; no SQL or code changed, so the build was not rerun.
- Files: `docs/database/{README,design,security,test-data}.md`, `LOG.md`.
- Next: none.

## 2026-11-23 - design role (issue #58, PDF of the UX Design Specification)
- Done: `docs/ux/tools/export_pdf.sh` builds `docs/ux/UX_Design_Specification_Kulebiakin_Andrei.pdf` in one command (python3 standard library + headless Chrome, no network): `md2html.py` converts the Markdown subset of the specification to print HTML (title page, contents, table captions above tables, figure captions under figures, tall diagrams split into page-sized parts at full width), Chrome prints A4 with page numbers top right and a PDF outline, `pdf_pages.py` reads the page of every heading from the PDF's named destinations so a second pass fills the contents page numbers. Section 5 of the specification now shows 23 key Figma frames (filled, validation, error, empty, loading where drawn) with captions and frame links; section 6 the foundations, a dark-mode frame and the components; section 8 the scenarios and navigation pages.
- Checked: the PDF rendered page by page (76 pages) and inspected; fixed orphaned table captions, squeezed first columns, broken hex values, the intro page and unreadably small diagrams; every contents entry has a page number (51 of 51); 6.0 MB.
- Files: `docs/ux/tools/{export_pdf.sh,md2html.py,pdf_pages.py}`, `docs/ux/UX_Design_Specification_Kulebiakin_Andrei.pdf`, `docs/ux/ux-specification.md` (figures in sections 5, 6, 8), `docs/ux/figma/screens/` (3 more frames), `docs/ux/README.md`, `docs/ux/figma.md`, `LOG.md`.
- Next: UI build #59 (app shell, tokens with Light and Dark, sign-in, system pages).
- Open questions: the overview images of Figma pages 01 and 02 are too wide for A4 to be read in detail; the captions link to the Figma pages. Fonts in the PDF are the system sans-serif and monospace of the machine that runs the script (Inter and JetBrains Mono when installed).

## 2026-11-23 - coding role (issue #59, app shell, tokens, sign-in and system pages)
- Done: design tokens of spec 6.2-6.4 as CSS custom properties (`static/css/tokens.css`, Light default, Dark through `prefers-color-scheme` or `data-theme`), base and component styles (`app.css`), Geist and Geist Mono served locally, Lucide icon sprite, htmx 2.0.6 from a WebJar, `app.js` (dialogs, toasts, password toggle, field checks, CSRF header and 401/error handling for htmx). Thymeleaf layout with skip link, sidebar (project switcher, five sections, Administration only for administrators), account menu with masked name, roles and sign-out; component fragments (banner, page header, empty state, chip, skeleton, button, dialog). SCR-01 sign-in with form login (V-01..V-03, ERR-01, ERR-02 only after a correct password, I-01, I-02, e-mail kept after an error); SCR-14 pages 403/404/500 (500 with a logged reference, no internals) and an htmx banner fragment. Message catalogue of spec 5.11 in `messages.properties`. Projects page moved into the shell (full SCR-02/03 is #62); `/projects/{id}/select` for the switcher. ADR 0009 amends ADR 0007: form sign-in for the web interface, HTTP Basic kept for `/api/**` (O4).
- Checked: `./mvnw verify` passes (with Docker for the integration tests; ITs that signed in with HTTP Basic on web pages now use the form, `FormSignIn`); `WebInterfaceTest` (17 tests: sign-in flows, sign-out, expired session, htmx 401, shell per role, switcher, 403/404/500 pages and htmx fragment) and the updated `EndpointSecurityTest` (every web page sends a guest to `/login`, every API endpoint answers 401). Screenshots of SCR-01, the shell and SCR-14 from the running app (demo profile, 1440x900, Light and Dark) in `docs/ux/ui/`; they showed the connection banner visible although hidden and a misaligned register button, both fixed.
- Files: `qopt-platform/pom.xml`, `qopt-platform/src/main/resources/{static/**,templates/**,messages.properties}`, `qopt-platform/src/main/java/.../security/{SecurityConfig,LoginFailureHandler,WebAuthenticationEntryPoint,WebAccessDeniedHandler,PlatformUser,UserAccountRepository,JdbcUserDetailsService}.java`, `.../web/*`, `.../project/ProjectPageController.java`, `.../HomeController.java`, tests under `security/` and `web/`, `docs/decisions/0009-form-sign-in-for-the-web-interface.md`, `docs/decisions/0007-platform-stack.md` (status line), `docs/ux/ux-specification.md` (O4), `README.md` (sign-in, third-party assets), `LOG.md`.
- Next: #60. ADR 0009 accepted by the owner before the merge.
- Open questions: (1) theme switch: the build follows the system setting only, a manual override in the account menu is not built; (2) issue #59 names Inter and JetBrains Mono, the specification (D20) Geist and Geist Mono; the build follows the specification.

## 2026-11-23 - coding role (issue #60, Problems list and problem details)
- Done: SCR-05 Problems (`/projects/{id}/problems`): filters Endpoint, Type, Status, Period and sort (share of time, calls) as GET parameters; htmx swaps only the table and the detail pane, "Clear filters" updated out of band; whole row and arrow keys select a problem, Esc closes the pane and returns focus to the row, narrow windows open the full page; share of time as bar plus number; states E-03, E-04, E-05, ERR-11 with "Try again" and filters kept, skeleton after 300 ms, banner I-03 when the latest analysis skipped full scans. SCR-06 (`/projects/{id}/problems/{problemId}` and the pane): key numbers, queries of one request as a strip with a text alternative, query and place in code with Copy (S-02, ERR-04), full-scan table and scan node, suggestion cards with status or verdict chip, "Verify" for Developer, Tech lead and DBA (hidden for an Administrator only), "Verify again" once tested, disabled with I-06 for a statement that is not a read query, I-05 without suggestions; breadcrumb back to the filtered list. The switcher shows the project of the address; htmx requests for a part of a page skip the shell, so a database failure during a filter change shows ERR-11 instead of the 500 page. Read model `ProblemBrowser`; interface words in `Labels`; home page now opens the current project's Problems.
- Checked: `./mvnw verify` passes; `ProblemsPageTest` (16 tests: columns, filters from the address, defaults, htmx fragment, E-03/E-04/E-05, ERR-11, I-03, 404, pane, roles, I-06, I-05, verdict, breadcrumb, full scan) and `PetClinicAnalysisIT.problemsPageFiltersByEndpoint` (US5.1 acceptance on the PetClinic-shaped fixture: filter `GET /owners` shows only its three problems with type, calls, share and place; another endpoint shows E-04; SCR-06 strip and suggestion). The integration test found a missing space in the ORDER BY of the list query, fixed. Ran the app with the demo profile: screenshots of filled, selected, details, full scan, E-03, E-04, E-05 and ERR-11 (database stopped during a filter change) at 1440x900 in `docs/ux/ui/`; keyboard walk-through (Tab to the first problem, Enter, arrows, Tab to "Verify", Esc back to the row) recorded in `docs/ux/ui/scr-05-keyboard-walkthrough.txt`. The screenshots showed a wrong project in the switcher on the first visit, broken row borders and misaligned key numbers, all fixed.
- Files: `qopt-platform/src/main/java/.../analysis/ProblemBrowser.java`, `.../web/{ProblemsController,Labels,ShellAdvice,ShellFactory}.java`, `.../HomeController.java`, `templates/{problems,problem}.html`, `templates/fragments/{problem,layout}.html`, `static/{css/app.css,js/app.js,icons/sprite.svg}`, tests `web/ProblemsPageTest`, `analysis/PetClinicAnalysisIT`, `security/{EndpointSecurityTest,WebSliceSupport}`, `web/WebInterfaceTest`, `docs/ux/ui/`, `LOG.md`.
- Next: #61 (verification screens; "Verify" and "Open result" link to its pages, which do not exist yet).
- Open questions: the analysis stores no problem title, call path or full plan; the pages build the title from the evidence ("Repeated queries on visits", "Full scan of owners"), show the single recorded place in code, and show the stored scan node instead of the whole plan. The Period filter uses the problem's last detection, the numbers are those of the latest analysis. I-05 uses a generic reason. The AI assistant block is not built: no assistant service exists and the setting is off by default (US3.4).

## 2026-11-23 - coding role (issue #61, verification pages and the tech lead's decision)
- Done: SCR-07 Verify suggestion (`/projects/{id}/suggestions/{rid}/verify`): change with kind and status chips, workload (recorded requests of the endpoint), database copy, runs per variant 10-50 with stepper, "What happens" steps that follow the number, safety note; V-07, V-08, V-09, ERR-05, ERR-06 (with a link to the running one), ERR-07, ERR-08, I-06 checked in the browser and again on the server. SCR-08 progress (`/projects/{id}/verifications/{vid}`): queued with position, running since, FAILED with ERR-10 and "Try again" prefilled, REFUSED with ERR-12; htmx polls every 5 s and opens the result when done, which announces the verdict. SCR-09 result: verdict chip, verdict sentence (both inconclusive variants), metric rows, run chart and certainty chart as SVG with text alternatives, measured runs table, plans before and after, conditions of the run, details state in `?open=`; Accept (disabled with I-08 unless Improves), Reject (reason 10-500, V-10, V-11, dialog reopens with the text), Reopen (C-04), ERR-09 on a changed status, S-04 and S-05 toasts, history with masked names. SCR-10 Suggestions and SCR-11 Verifications lists with E-06 and E-07. Service interface `VerificationService` with `JdbcVerificationService` (queues through `VerificationRepository`, decisions through the V10 triggers) and an in-memory fake used only in tests. Message catalogue: ERR-10, ERR-12, C-01 to C-05 had example and button text pasted into the message, fixed.
- Checked: `./mvnw verify` passes; `VerificationPagesTest` (22 tests: runs 9, 51, text, empty give V-08/V-07 and start nothing; ERR-06; ERR-05, ERR-07, ERR-08, 403 for an administrator; I-06; progress states; HX-Redirect when done; the four verdicts with chip, icon and sentence; non-tech-lead decision 403 and nothing changes; accept refused with I-08 unless Improves; V-10 and V-11; ERR-09; reopen; details state) and `VerificationServiceIT` (PostgreSQL: queue, one-active index, stored replay result read back, decisions and history through the triggers, ERR-09, I-08 rule, pages render the stored evidence). Ran the app with the demo profile; screenshots in `docs/ux/ui/`. The run marked RUNNING for the screenshot was set by hand in the local database, standing in for the job. The screenshots and a browser run found a missed click: removing the V-08 error on focusout moved "Start verification" under the pointer, so the first click after a correction did nothing; the error now clears while typing.
- Files: `qopt-platform/src/main/java/.../verification/{VerificationService,JdbcVerificationService}.java`, `.../web/{VerificationController,Charts,Labels}.java`, `templates/{verify,verification-progress,verification-result,suggestions,verifications}.html`, `static/{css/app.css,js/app.js,icons/sprite.svg}`, `messages.properties`, tests `web/{VerificationPagesTest,InMemoryVerificationService}`, `verification/VerificationServiceIT`, `web/{WebInterfaceTest,ProblemsPageTest}`, `security/EndpointSecurityTest`, `docs/ux/ui/`, `LOG.md`.
- Next: the verification job (PLAN.md step 9) so queued runs are executed; #62.
- Open questions: (1) Cancel is hidden until O1 (status CANCELLED) is decided; (2) the job stores measurements only at the end, so SCR-08 shows no current step, run count or time left; (3) "Expected effect" on SCR-07 is not shown because no estimate is stored; (4) the workload is all recorded requests of the endpoint that ran the query; the run does not store a period.

## 2026-11-23 - coding role (issue #62, projects, connection, database copies and users)
- Done: SCR-02 Projects (Name, Queries in the last 24 hours, Open problems, Registered; E-01 for Administrator, E-02 for others) and SCR-03 register dialog (live counter, V-04, V-05 without cutting pasted text, ERR-03 without regard to letter case, spinner and disabled button against double submit; key state with Copy, S-01, ERR-04 with the key selected, C-01 inside the dialog before closing without a copy, "Continue to connection steps"). SCR-04 Connection: three steps with Maven and Gradle tabs for the Boot 3 and Boot 4 starters, masked key `••••` + last 4 characters, status card polled every 5 s (waiting with elapsed time, I-04 after 60 s, S-03 with counts and "Open problems"), access key card and "Create new key" with C-02 for Administrator (old key stops working at once, new key shown once), privacy note. SCR-12 Database copies: list and, for DBA, "Add database copy" by file name from `QOPT_SNAPSHOT_DIR` (O3 decided by the owner, ADR 0010): plain file names only, custom-format header read (`DumpHeader`), V-12, V-16, ERR-14, ERR-15, I-10 without a folder. SCR-13 Users: other people's e-mail and name masked, own row in full; add dialog with V-01, V-02, ERR-16, V-13, V-14, V-15 (bcrypt); roles per user; deactivate with C-05, own account I-09; activate again. Migration V13: project names unique by `lower(name)`, `project.token_hint` and `token_created_at`; reference DDL, data dictionary (edited in the generator's format, no local psql to rerun it), generator descriptions and design.md updated. New messages V-16 and I-10 in the specification and the catalogue.
- Checked: `./mvnw verify` passes; `AdminPagesTest` (13 tests) and `AdminFlowsIT` (PostgreSQL: ERR-03 in another letter case; the key only in the registration response, in no later page and not in the log output; after "Create new key" the old key gets 401 on ingest and the new one 202; S-03 after the first batch; users added once in any letter case with a bcrypt hash; a Developer gets 403 on SCR-13; deactivating oneself refused; a deactivated user gets ERR-02; a real `pg_dump -Fc` from PostgreSQL 18 registered as version 18.0 with its size, ERR-14 on the same file, V-12 for a text file, V-16 for a missing file and for path names). `SchemaMatchesDocumentationIT` and `DatabasePrivilegesIT` pass with V13. `IngestIT` updated to the new page (key field, 409 for a duplicate name). Screenshots from the running app in `docs/ux/ui/`; headless Chrome blocked the clipboard on the first run, which showed the ERR-04 fallback; a manual copy now also counts as copied for C-01. Correction to the #61 entry: `VerificationPagesTest` has 21 tests, not 22.
- Files: `qopt-platform/src/main/resources/db/migration/V13__project_key_hint_and_name_case.sql`, `.../project/{ProjectService,ProjectRepository,ProjectPageController}.java`, `.../verification/{SnapshotService,DumpHeader}.java`, `.../security/UserAdminService.java`, `.../web/{ProjectSettingsController,UsersController,Labels}.java`, `templates/{projects,settings-connection,settings-copies,users}.html`, `templates/fragments/{key,settings}.html`, `static/{css/app.css,js/app.js}`, `application.yml`, `.env.example`, `messages.properties`, tests `web/{AdminPagesTest,AdminFlowsIT}`, `ingest/IngestIT`, `testsupport/AbstractPostgresIT`, slice tests, `docs/database/{sql/02_schema.sql,data-dictionary.md,design.md,tools/gen_data_dictionary.py}`, `docs/decisions/0010-database-copies-from-a-server-folder.md`, `docs/ux/ux-specification.md` (SCR-12, V-16, I-10, O3), `README.md`, `docs/ux/ui/`, `LOG.md`.
- Next: #63 (accessibility checks), the verification job (PLAN.md step 9).
- Open questions: (1) a deactivated user's open session is not ended at once (it ends at the next sign-in); (2) the user's name cannot be edited in SCR-13, only roles, because other people's names are shown masked; (3) `qopt.app-packages` in the settings block is a placeholder (`com.example.yourapp`), the platform does not know the application's package.

## 2026-11-23 - design and coding roles (issue #63, accessibility checks)
- Done: owner decision in the working session (quoted): "Unit test, no Docker (Recommended)", so the check runs in the existing CI job and the 2026-11-01 CI decision stays. `AccessibilityTest` renders SCR-01, SCR-05, SCR-07 and SCR-09 (8 states, demo seed values) in Playwright Chromium (Playwright for Java 1.64.0, Apache-2.0, test scope; only Chromium is installed), every request answered by MockMvc, and runs the IBM Equal Access engine 4.0.34 (`ace.js`, Apache-2.0, vendored with its integrity hash) with rule set WCAG_2_2 in Light and Dark; a negative control proves the engine reports known faults. Automated parts of the manual pass: structure, reflow at 320 and 640 px, text spacing, visible and unobscured focus, 24 px targets, keyboard use (sign-in order, filter change keeps focus, pane Enter/Escape, dialog Escape and focus return), reduced motion, aria-describedby targets and text alternatives. CI caches the Playwright browser and keeps `target/a11y/` as an artifact. Figma page 07: annotation boards for the four screens (focus order, landmarks, headings, text alternatives, names, targets) and a contrast measurement of all text on those frames and their Dark previews. `docs/ux/accessibility-report.md` with method, results, reviewed potential findings, per-row results and what was not checked; section 12 "Build" ticked only for rows with a recorded check, "Design" ticked for rows 6, 8, 9, 10.
- Fixed in the build: `input_autocomplete_valid` on SCR-01 (e-mail field now `type="text" inputmode="email"`, V-02 check follows); `aria_form_label_unique` (every form named); password "Show" toggle and `summary` elements under 24 px; a fast Escape after opening the problem pane followed the plain close link and lost focus (close link bound by htmx first, focus restored after swaps); "What does this mean?" referred to positions on the chart (now numbers); sidebar complementary landmark named "Main" (now "Sidebar").
- Checked: `./mvnw verify` passes; `AccessibilityTest` 10 tests; 0 violations on 16 runs (8 states x 2 modes). An earlier version of the test filtered on a field the raw engine does not set and therefore reported nothing; the negative control found this before any result was recorded. Figma: 9 frames measured, lowest text contrast 5.30:1 (Light), 5.89:1 (Dark). gitleaks 8.30.1 finds nothing in the vendored engine. A full `./mvnw verify` failed once in the Boot 4 starter: the privacy check of three collector tests looked for "4111" anywhere in the output, and a timestamp (`...84111`) contained it; the checks now look for "4111" not preceded by a digit (`CollectorTest`, both `QoptStarterIT`), the run passed afterwards.
- Files: `qopt-platform/pom.xml`, `qopt-platform/src/test/java/.../web/AccessibilityTest.java`, `qopt-platform/src/test/resources/a11y/ibm-equal-access/{ace.js,ace.js.LICENSE.txt,README.md}`, templates (`login`, `fragments/layout`, `verify`, `verification-result`, `projects`, `settings-*`, `users`), `static/{css/app.css,js/app.js}`, `.github/workflows/ci.yml`, `README.md`, `docs/ux/accessibility-report.md`, `docs/ux/ux-specification.md` (section 12), `docs/ux/figma.md`, `docs/ux/figma/accessibility/`, collector privacy tests (`qopt-collector-core`, `qopt-spring-boot3-starter`, `qopt-spring-boot4-starter`), `LOG.md`.
- Next: owner: screen reader pass (VoiceOver or NVDA) as listed in the report, section 6; then #64.
- Open questions: rows 2 (non-text contrast of rendered charts), 8 (focus order of SCR-07 and SCR-09 in the build), 14 (C-03 waits for O1), 17 (screen reader), 21 (toast pause, session expiry) are not ticked; Windows high contrast mode not tested.

## 2026-11-23 - design role (issue #55, suggestion kind names)
- Done: owner decision in the working session (quoted): "use the glossary names". Figma: the Chip variants `Kind=Suggestion kind` renamed from "ORM change" and "Query change" to "Fix repeated queries" and "Rewrite query" (text and variant value); all instances on pages 02 and 05-07 follow, no overrides were left. Specification: SCR-06 and SCR-07 rows use the new chip names; decision D21 in section 10. `figma.md`: the open question replaced by the decision; components image size updated. Re-exported the 10 images that show a kind chip (components, SCR-05 selected, SCR-06 N+1, SCR-07 prefilled, V-08, ERR-05 DBA, two Dark previews, two accessibility boards) and regenerated the PDF (76 pages; it now also contains the section 12 results of #63).
- Checked: no text layer with the old names on any Figma page; Chip variants do not overlap; SCR-06 and SCR-07 frames inspected; the print HTML of the specification contains the new names (the old ones only inside D21, as the rejected option). The built pages already used the glossary names (#60-#62), so no code changed.
- Files: `docs/ux/ux-specification.md`, `docs/ux/figma.md`, `docs/ux/figma/components.png`, `docs/ux/figma/screens/` (5), `docs/ux/figma/screens/dark/` (2), `docs/ux/figma/accessibility/` (2), `docs/ux/UX_Design_Specification_Kulebiakin_Andrei.pdf`, `LOG.md`.
- Next: #64 (owner).

## 2026-11-24 - design and coding roles (Figma fixes and motion)
- Done: owner's request in the working session (Figma fixes, light motion, documentation). Figma: Sidebar property `Show Administration` (on only for Administrator, 3.3) set in every frame of pages 05-07; avatar initials match the signed-in user (DK, MS); Banner titles wrap, so ERR-10 shows the whole message; the call path in the detail pane wraps "OwnerRepository / .findByLastNameStartingWith()" instead of clipping (Light and Dark); the ERR-09 banner title no longer splits a name across title and text. New frames: SCR-09 ERR-09 (rejected), SCR-05 S-02 Copied, prototype SCR-08 step 4 of 4. All 96 annotations on page 05 (and their copies on page 06) now read `Step | Story | Why`, missing reasons added. Page 07: the three Tech lead boards drop the Administration focus stop (stops renumbered, notes updated) and the whole section 12 checklist is a board. Prototype: Smart Animate with the motion tokens for the detail pane, dialogs, toasts, banners, SCR-08 steps, details and button hover/press (component variants). Build: motion tokens in `tokens.css` (120/180/200 ms, Figma ease-out and ease-in-out curves, distances, scale), set to 0 under `prefers-reduced-motion`; transitions for buttons, the newly opened detail pane (`app.js` marks only an opening pane), dialogs and backdrop (open and close, `@starting-style`), toasts, alert/status banners and field errors, the verdict block, the SCR-08 progress card (htmx swap with a view transition) and details expand/collapse (`::details-content`, progressive). Charts and numbers do not move. Muted text is mapped to secondary inside selected rows and current navigation items (the Light pair would be 4.47:1; no such text exists in Figma or the build). Specification: section 6.7 Motion, decision D22, checklist row 23, prototype note in section 8; `figma.md`, `accessibility-report.md` updated; 27 images re-exported plus `figma/accessibility/checklist.png`; PDF regenerated (77 pages).
- Checked: `AccessibilityTest.motionIsShortAndStopsWithReduceMotion` (tokens, no animation over 200 ms, none on charts or numbers, button and dialog durations, everything 0 with reduce motion; replaces `reducedMotionStopsAnimation`); every screen check now waits for entrance motion to end; 0 violations in both modes again. Figma: muted text on the selected background measured on page 05 (none found; secondary 6.65:1 Light, 6.62:1 Dark); 238 prototype links on 34 frames, every frame except the SC1 start reachable; frames screenshotted after each change.
- Files: `qopt-platform/src/main/resources/static/{css/tokens.css,css/app.css,js/app.js}`, `templates/{verification-progress,verification-result}.html`, `qopt-platform/src/test/java/.../web/AccessibilityTest.java`, `docs/ux/{ux-specification.md,figma.md,accessibility-report.md,UX_Design_Specification_Kulebiakin_Andrei.pdf}`, `docs/ux/figma/{screens,screens/dark,accessibility}/`, `LOG.md`.
- Next: #64 (owner); the screen reader pass of the report, section 6.
- Open questions: a frame export of the Figma prototype transitions is not available through the Figma connection (it renders keyframe animation only), so the recording in the pull request is taken from the build; Firefox has no `::details-content` yet, so details open at once there.

## 2026-11-24 - coding role (front-end criterion: React SPA qopt-web, issues #93-#106)
- Done: ADR 0011 (React SPA replaces the Thymeleaf and htmx interface; supersedes the UI part of ADR 0007, amends ADR 0009). Draft OpenAPI 3.1 contract `docs/api/openapi.yaml` for every screen, from the data dictionary and the UX specification. New module `qopt-web/`: React 18, TypeScript strict, Vite, Feature-Sliced Design with layer rules in ESLint; TanStack Query (server state), Zustand (user and roles, theme, toasts, connection, page error), React Hook Form + Zod with the texts of spec 5.11; one fetch client with a pure interceptor (401, 403, 404, 5xx, network) and an error boundary; own component kit from the Figma tokens (checked equal to the Figma variables of frame 22:262) with Light, Dark and System, motion of 6.7 with reduced motion; all screens SCR-01 to SCR-14 with lazy routes and role guards of 3.3; charts on SCR-09 (Recharts strip plot of the runs, SVG certainty chart) aligned to the Figma frame; mock API (MSW) with Spring PetClinic demo data enforcing roles, validation, transitions and conflicts. Lighthouse user flow (signs in, audits signed-in pages), bundle treemap. Documentation `docs/frontend/` with the criterion map, architecture and navigation diagrams (Mermaid + PNG), user flows, API usage, tech stack. Static demo deployment prepared (`build:pages`, `pages.yml`, `_redirects`). Thymeleaf pages retired behind `qopt.web.server-pages.enabled` (default false, `@ServerPages`).
- Checked: `npm run verify` passes (format, lint, types, contract types, 81 unit tests, demo build, 21 Playwright tests incl. axe WCAG 2.2 AA in Light and Dark and a keyboard flow). Lighthouse 95-100 on performance, 100 on accessibility, best practices and SEO, desktop and mobile (`docs/frontend/lighthouse/README.md`). Initial JavaScript about 104 kB gzip. The sub-path build for Pages signs in and follows a deep link in Chromium. gitleaks: no leaks. Platform: `ServerPagesTest`, `WebInterfaceTest`, `EndpointSecurityTest` pass; full `./mvnw verify` result in the pull request.
- Found and fixed while testing: guest session check answered 401 (console error) -> 204 in the contract; heading gap on the full problem page; post sign-in redirect went to Projects instead of the requested page; focus stolen from the row after closing the pane; React Router 6 and Zod 3 had open advisories -> 7 and 4.
- Files: `docs/decisions/0011-react-single-page-application.md`, `docs/api/openapi.yaml`, `qopt-web/**`, `docs/frontend/**`, `.github/workflows/{ci,pages}.yml`, `qopt-platform/src/main/java/.../web/ServerPages.java` and seven page controllers, `qopt-platform/src/main/resources/application.yml`, `qopt-platform/src/test/resources/application.properties`, `qopt-platform/src/test/java/.../web/ServerPagesTest.java`, `.env.example`, `README.md`, `CONTEXT.md`, `PLAN.md`, `LOG.md`. Pull requests #107 -> #108 -> #109 -> #110 -> retirement (stacked).
- Next: owner reviews and merges the stacked pull requests in order; chooses the host for the static demo (#105); platform implements the JSON API, then the retired pages and their tests move to it and are deleted.
- Open questions: (1) GitHub Actions does not start jobs (account billing) since 2026-11-23, so CI has not run on these pull requests; all checks were run locally. (2) Hosting of the demo: GitHub Pages needs a public repository or a paid plan; Cloudflare Pages or Netlify need an owner account. (3) "Applications" in the task are "projects" in the specification and the database; the interface keeps the specification's word.

## 2026-11-24 - coding role (issue #105, static demo on Cloudflare Pages)
- Done: owner chose Cloudflare Pages and signed in the command-line tool. Created the Pages project `qopt-demo` and deployed the demo build (mock API): https://qopt-demo.pages.dev. Demo build now without source maps (private repository); `npm run deploy:cloudflare` redeploys; `public/_redirects` removed (Pages serves `index.html` for non-file addresses).
- Checked: the live site answers 200 for `/`, a deep link and the mock worker; a source map request gets the app page, not a map; in Chromium a deep link redirects to sign-in, signing in as the tech lead shows Problems and the verification result (4.6x faster) with no console errors; screenshot `docs/frontend/demo-verification-result.png`.
- Files: `qopt-web/{package.json,vite.config.ts}`, `qopt-web/public/_redirects` (removed), `docs/frontend/README.md`, `docs/frontend/demo-verification-result.png`, `README.md`, `PLAN.md`, `LOG.md`.
- Next: owner deletes the first deployment `ce20bb6d` in the Cloudflare dashboard (it was published with source maps for about a minute; the command-line tool of this version cannot delete deployments).
- Open questions: none.

## 2026-11-24 - coding role (issues #114, #115, #116: unit, property-based and mutation tests)
- Done: three pull requests from `main`. (1) #114: unit tests for the edges that JaCoCo branch reports and PIT survivors showed as untested: `VerdictConfig` limits, the zero-width interval branch, the speedup interval, BCa clamps and an undefined level; `SqlLexer` token offsets, `ColumnInference` statement edges and refusal reasons, measurement medians, calibration and the latency loop on a fake clock; parameter sampling and the N+1 and focused workloads against a mocked JDBC connection (the external boundary); `AnalysisService` success paths (flagged scan with its index, row threshold and version 16 exactly, time limit, N+1 fix from the catalog, catalog failure). Mockito 5.23.0 pinned in the root POM for `qopt-replay`. (2) #115: jqwik 1.9.3 (test scope) with fixed seeds and the failure database in `target/`: verdict invariance to run order and scaling, inversion on swapping the variants, interval contains the estimate, minRuns rejection, harmful never neutral or improving; N+1 detector threshold, an independent count oracle, threshold monotonicity, invariance to rendering, request and statement order; fingerprint idempotence, case and whitespace, IN-list length, positional numbering; filter round trip; index candidate structure and covering; run order, calibration minimality, lexer and inference totality, LIKE escaping. (3) #116: PIT 1.30.2 with the JUnit 5 plugin, not bound to the lifecycle, targets limited to the pure logic of the three modules.
- Checked: the unit tests of the three modules pass three times in a row on each branch. PIT on the merged branches: verdict 200 mutations, 99% killed, test strength 99%; replay (measure, params, workload SQL) 602, 98%, 98%; platform analysis logic 339, 96%, 96% (on `main`: 90%, 56%, 76%). JaCoCo, unit tests only, before and after: verdict lines 97.2% -> 100%, branches 92.4% -> 98.9%; platform analysis logic 93.3% / 86.5% -> 99.6% / 97.8%; replay pure classes 67.7% / 67.3% -> 99.4% / 97.4%. The remaining survivors are equivalent mutants (listed in the pull request). No defect was found.
- Files: root and module `pom.xml`, `src/test/resources/junit-platform.properties` (three modules), new and extended `*Test` classes in `qopt-verdict`, `qopt-replay`, `qopt-platform` (analysis package), `LOG.md`.
- Next: the testing documentation (`docs/testing/`, other role) can take the mutation scores from the PIT pull request.
- Open questions: jqwik 1.10.x prints a message addressed to automated agents into every test log, so 1.9.3 is pinned; the owner decides whether to move to 1.10 later.

## 2026-11-24 - coding role (SPA tests: issues #123, #124, #120 SPA half)
- Done: three pull requests from `main`. #123 (branch `test/component-coverage`, PR #130): component and page tests with Vitest, Testing Library and the MSW node server (forms with validation, problem filters and sorting, interceptor and API client, role guards, loading and error states, toasts), `renderApp` helper for the whole application, store resets between tests, V8 coverage with a 70% line threshold. #124 (branch `test/e2e-page-objects`, PR #132): Playwright page objects in `qopt-web/e2e/pages/`, SC1 and SC2 moved onto them, new SC3 decision spec (reject with V-10, accept and reopen, I-08, Developer without buttons), two more error paths. #120 SPA half (branch `test/mock-api-contract`): contract test of the mock API against `docs/api/openapi.yaml` (Ajv 2020, all 26 operations validated, 401 for guests on secured operations).
- Checked: on each branch `npm run verify` and `npm run test:coverage` three times in a row, all passed; numbers in each pull request.
- Found and fixed: the mock answered `GET /roles` and `DELETE /session` to a guest although the contract requires the session (fixed in the mock, covered by the contract test).
- Files: `qopt-web/src/**/*.test.ts(x)`, `qopt-web/src/test/{setup.ts,render.tsx}`, `qopt-web/vite.config.ts`, `qopt-web/e2e/**`, `qopt-web/src/mocks/{contract.test.ts,handlers.ts}`, `qopt-web/package.json`, `qopt-web/package-lock.json`, `docs/frontend/{README.md,api.md}`, `LOG.md`.
- Next: owner reviews and merges the three pull requests (independent; `docs/frontend/README.md` changes in #130 and #132 touch different lines).
- Open questions: the contract lists no 404 for `decide`, `startVerification`, `cancelVerification` and `deactivateUser`, while the mock (like every other operation with an id) answers 404 for an unknown id; the contract owner should add them, then the entries in `notInContractYet` are removed.

## 2026-11-24 - coding and review roles (Automated tests criterion, issues #112-#126)
- Done: owner's request for the "Automated tests" criterion, planned as issues #112-#126 (label `testing`) after the SPA stack was merged (owner's instruction: wait for that merge). Baseline coverage measured on 47e2a1c. Pull requests: #127 JaCoCo gate and aggregate report; #128 database integration tests; #129 role matrix (18 actions x 5 roles), API validation and error format; #131 verification job (ADR 0012) with the asynchronous workflow test and starter condition tests; #133 backend contract test; #135 Checkstyle and SpotBugs; #136 k6 load test with saved results; #137 one CI workflow (ADR 0013, supersedes the 2026-11-01 "unit tests only" decision at the owner's request); #130, #132, #134 SPA component, e2e and mock contract tests (separate coding role, LOG entry in #134); #138-#140 core unit, jqwik and PIT tests (separate coding role, LOG entry in #140); this pull request: `docs/testing/`, badges, PLAN.
- Checked: all branches merged locally (15a77b7); `./mvnw verify` and `npm run verify && npm run test:coverage` three times in a row: 915 Java tests (745 unit, 170 integration), 372 component and 27 e2e tests, 0 failures, 0 skipped each time. Coverage: Java 94.1% lines (baseline 92.3%), SPA 98.88% (baseline 27.9%). PIT: verdict 99.0%, replay 98.0%, platform analysis 96.2%. Load test: 7500 requests, p95 117.01 ms, 2 connection timeouts on the colima gateway. Numbers in `docs/testing/strategy.md`.
- Found and fixed: copy registration with `QOPT_SNAPSHOT_DIR=.` threw a NullPointerException (SpotBugs, d716590); the mock API served two operations to guests (5211861); a dialog opened right after navigation lost focus to the page title (daf5c8d); three test defects (46a0509, 14005a1; 263906b earlier). Details in `docs/testing/strategy.md` section 9.
- Not done: CI not observed on GitHub (billing blocks every job); pushing a rebased copy of PR #132 was refused by the permission check, so #132 has a one-line conflict in `docs/frontend/README.md` with #130 (keep both table lines); LOG.md and `pom.xml` conflicts between the pull requests are additive.
- Files: see the pull requests; this one: `docs/testing/{README.md,strategy.md,badges/}`, `README.md`, `PLAN.md`, `LOG.md`.
- Next: owner merges in this order: #127, #135, #137, #128, #129, #131, #133, #136, #138, #139, #140, #130, #132, #134, then this pull request; resolves GitHub Actions billing and checks the first CI run.
- Open questions: jqwik stays on 1.9.3 (1.10.x prints a message addressed to automated agents into test logs); the contract lists no 404 for `decide`, `startVerification`, `cancelVerification`, `deactivateUser` (SPA contract test names them).

## 2026-11-24 - design, coding and review roles (Adaptive UI criterion, issues #142-#149)
- Done: owner's brief for the "Adaptive UI (Web/Mobile)" criterion, planned as issues #142-#149 (label `adaptive-ui`). ADR 0014 (adaptive layout; D23 supersedes D13). Coding role: breakpoints in `qopt-web/src/shared/config/breakpoints.json` and as custom media; all stylesheets in rem with `clamp()` and container queries; `useDevice` (width class, orientation, aspect ratio, pixel ratio, pointer, hover, colour scheme, reduced motion, contrast, viewport segments -> navigation and panes); SCR-16 Display settings (text size 90-150 %, theme, density, motion; local storage, applied without reload); bottom tab bar, side rail, sidebar, watch icon row with I-11; 2 panes from 1024 px and on foldables, 3 on ultrawide; content limited to 1760 px; sticky action bars and bottom-sheet dialogs above the on-screen keyboard (VisualViewport, `interactive-widget`); safe-area insets; 44 px targets on touch; responsive product picture (`srcset`, `sizes`) on sign-in. Review role: 11 Playwright device projects with an overflow, overlap, clipping and target checker, axe in Light and Dark, 200 % and 400 % zoom, 42 visual snapshots made on Linux. Design role: Figma variable collections "Breakpoint" and "Layout", page 08 (31 frames), page 09 (adaptive components), fixes at 27:3854, 22:262, 54:11932, PDF and PNGs in `docs/ux/adaptive/`.
- Checked: `npm run test` 424 passed; full Playwright run 193 passed, twice in a row; visual snapshots 42 passed in the Playwright Linux container; lint, types, format clean. Figma: lowest text contrast on page 08 4.99:1 (Light), 5.89:1 (Dark).
- Found and fixed by the checks: targets under 44 px (search field, breadcrumbs, tabs, segments, sort buttons, row links, rail logo, a copy button squeezed to 18 px); tab name not containing its visible label "Admin" (WCAG 2.5.3, axe); text outside the screen on the watch (search, chips, metric rows); a flaky measurement before charts settled.
- Decisions: Display settings is SCR-16 (SCR-15 is the planned live view); phone tab label "Settings" for Project settings and "Admin" for Administration with accessible names that contain them.
- Not done: no real device or Safari (WebKit) run; on-screen keyboard behaviour only unit tested; CI not observed (GitHub Actions billing). The 4.47:1 muted text on a selected row was not found in Figma; axe finds no contrast failure in the build.
- Files: `docs/decisions/0014-adaptive-layout.md`, `docs/adaptive-ui/`, `docs/ux/{ux-specification.md,figma.md,README.md,UX_Design_Specification_Kulebiakin_Andrei.pdf,adaptive/}`, `qopt-web/` (styles, `shared/lib/{device,display,keyboard}`, `widgets/app-shell`, `features/display-settings`, `pages/display-settings`, `e2e/adaptive/`, `playwright.config.ts`, `postcss.config.js`, `scripts/visual-update.sh`), `.github/workflows/ci.yml`, `README.md`, `PLAN.md`.
- Next: owner merges the adaptive pull requests in order and checks a phone layout on a real device.
- Open questions: none.

## 2026-11-25 - coding and review roles (Adaptive UI fixes before merge)
- Done: owner's list of fixes on the tip of the adaptive stack (branch `docs/adaptive-ui`, PR #153). Watch: the file name in a code card wraps, so "Copy application.properties" stays inside 198 px on SCR-04; the five section icons of the Administrator share one row (44 px high, at least 36 px wide); "Create new key" is hidden on the read-only watch view. New watch tests for the one-row icons and the hidden button. UX specification section 1, SCR-04 and SCR-05 rows, the motion table and D1 describe the React SPA (ADR 0011); spec PDF rebuilt (77 pages). `docs/ux/accessibility-report.md` now starts with the current axe, layout, target and zoom checks of `qopt-web`; the earlier pass stays as a record. Root README describes the SPA; the retired pages' assets moved to `qopt-platform/README.md`. ADR 0015: `AccessibilityTest`, its vendored engine, the Playwright for Java dependency and the CI artifact path removed.
- Checked: `./mvnw verify` exit 0 (567 tests, 0 failures); `npm run verify` exit 0 (424 unit, 195 Playwright on macOS); all Playwright projects in the Playwright Linux container 237 passed, including the 42 visual snapshots. The new watch tests failed before the fix.
- Found: the watch overflow appeared only with Linux fonts; macOS runs had passed.
- Files: `qopt-web/src/{shared/ui/CodeBlock.module.css,widgets/app-shell/TopBar.*,pages/settings/ConnectionPage.tsx}`, `qopt-web/e2e/adaptive/{checks.ts,layout.spec.ts}`, `qopt-platform/{pom.xml,README.md,src/test/...}`, `.github/workflows/ci.yml`, `docs/decisions/0015-remove-java-accessibility-test.md`, `docs/ux/{ux-specification.md,accessibility-report.md,UX_Design_Specification_Kulebiakin_Andrei.pdf}`, `docs/testing/strategy.md`, `docs/adaptive-ui/README.md`, `README.md`, `LOG.md`.
- Next: owner merges #150-#153 in order; the live demo is redeployed from `main` after the merge.
- Open questions: none.

## 2026-11-25 - writing role (local run guide)
- Done: owner's request for step-by-step instructions to run the backend and the frontend locally. New `docs/run-locally.md`: requirements, `.env` with generated passwords, colima socket variables, metadata database, exporting `.env` before `spring-boot:run` (Spring Boot does not read it), profile `demo`, an HTTP Basic check, `qopt-web` with the mock API and demo accounts, test commands. States that the two parts run independently: the SPA uses the mock API and the Vite server has no proxy to the platform. Linked from the root README.
- Checked: commands and variable names against `README.md`, `.env.example`, `docker-compose.yml`, `application.yml`, `qopt-web/package.json` and `vite.config.ts`; the steps were not run end to end.
- Files: `docs/run-locally.md`, `README.md`, `LOG.md`.
- Next: when the platform serves the JSON API the SPA needs, add a Vite proxy and describe running both together.
- Open questions: none.

## 2026-11-25 - architecture role (back-end design for the back-end criterion)
- Done: step-by-step design with the owner (architecture only, no production code). Current state and gap analysis against `docs/api/openapi.yaml` (26 operations, none implemented in the contract's shape; logic exists behind the retired pages) and the back-end criterion (no ORM, no global API error handling, no structured logs, no deployment, no dependency scan, no maximum-level items). Decisions: JPA in the API service and JDBC for bulk ingest and analysis (ADR 0016); services `qopt-api`, `qopt-ingest`, `qopt-worker` and a migration job on one database with a role per service (0017); Kafka with the database as source of truth (0018); Keycloak with a backend for frontend, authorization in the platform database (0019, supersedes 0009); Java 25 and virtual threads for services, libraries on Java 17 (0020); REST conventions, PATCH instead of action URLs, contract-first with a springdoc diff test (0021); Redis for sessions and two caches (0022); observability with Loki and Alertmanager to Telegram (0023); quality gates with SonarQube Community inside CI (0024); deployment to the owner's Hetzner VM with Coolify (0025); designs for scenario documents (0026) and the AI assistant behind the gate (0027), implemented after the review.
- Files: `docs/backend/{architecture.md,implementation-plan.md}`, `docs/decisions/0016-0027`, status lines of ADR 0007, 0008, 0009, 0011, 0012, 0013, `CONTEXT.md`, `PLAN.md`, `LOG.md`.
- Next: implementation in waves (`docs/backend/implementation-plan.md`); wave 1 = B1 and B2.
- Open questions: domain name for the deployment; GitHub Actions billing (owner); memory budget on the 8 GB VM is an estimate until B13 measures it.

## 2026-11-25 - coding role (B14 configuration part: observability stack)
- Done: configuration half of step B14 (ADR 0023), new files only. `deploy/compose.observability.yml` (Prometheus v3.5.0, Alertmanager v0.28.1, Grafana 12.1.0, Loki 3.5.3, Alloy v1.10.0, postgres_exporter v0.17.1; exact tags, memory limits as proposals, secrets as `${VAR:?}`); Prometheus scrape jobs and the alert rules of ADR 0023 plus `QoptDatabaseDown`, with 12 `promtool` rule tests; Alertmanager with a Telegram receiver (token from a compose secret file, chat ID rendered by an entrypoint); Grafana data sources, Keycloak generic OAuth (realm `qopt`, client `grafana`, client roles `admin`/`viewer`), four dashboards (service overview, JVM, pipeline, logs with trace-ID search); Loki with 7-day retention (proposal); Alloy Docker log discovery with labels `service` and `level` from ECS JSON (flat and nested level accepted); `scripts/ci/check-observability.sh`; `docs/backend/observability.md`.
- Checked: the check script passes (promtool check config, check rules, test rules; amtool check-config and template render; loki -verify-config; alloy fmt; dashboards; compose config); two deliberately raised thresholds made the rule tests fail; `docker compose config` names each missing secret. The stack started locally with test doubles (PostgreSQL, two fake services with Micrometer-style metrics and ECS logs) through `include:`: all health checks healthy, "service down" for the absent `qopt-ingest` reached Alertmanager, trace-ID search in Loki found the line of both fake services, every dashboard query ran without error. Details in `docs/backend/observability.md` section 10.
- Files: `deploy/{compose.observability.yml,observability.env.example}`, `deploy/prometheus/*`, `deploy/alertmanager/*`, `deploy/grafana/**`, `deploy/loki/config.yml`, `deploy/alloy/config.alloy`, `scripts/ci/check-observability.sh`, `docs/backend/observability.md`, `PLAN.md`, `LOG.md`.
- Next: B14 code part once the services exist (meters, management port, percentile histograms, ECS logging, `include:` in the main compose files, CI job); B7 adds the `grafana` client with roles and mapper; the database set-up adds the `qopt_monitor` role (list in `docs/backend/observability.md` section 9).
- Open questions: sum of the proposed memory limits is 928 MB against about 1 GB budgeted for Redis and observability together (`architecture.md` section 12); `NONE` as the verdict tag value for verifications without a verdict is a proposal for the code part.
## 2026-11-25 - coding role (B7 realm part: Keycloak realm, theme, check)
- Done: Keycloak side of B7 (ADR 0019), new files only. Realm `qopt` for Keycloak 26.8.2 (pinned by digest): clients `qopt-api` (confidential, code + PKCE S256, redirect and post-logout URIs from the environment, front-channel logout off), `qopt-scripts` (client credentials only), `qopt-api-admin` (client credentials, realm-management `manage-users` and `view-users` only, scope `kc-admin-api`), `grafana` (code + PKCE, client roles `grafana-admin`/`grafana-viewer` in claim `grafana_roles`); `fullScopeAllowed` off everywhere; password policy `length(12) and notUsername and passwordHistory(3) and hashAlgorithm(argon2)`; brute-force detection (5 failures, 60 s doubling to 15 min, no permanent lockout); registration off, reset password on, verify e-mail off (no SMTP in the demo; users are created by an administrator). No human users and no secrets in the file: secrets and URIs are `${VAR}` placeholders substituted at start-up import, compose requires every variable (`${VAR:?}`). Production-style compose file (`start --import-realm`, PostgreSQL, hostname, `xforwarded`, health on management port 9000, 1 GiB limit) with a throwaway PostgreSQL. Login theme `qopt` (keycloak.v2 + SPA tokens, Geist, Light and Dark). Check script with 82 checks. Documentation `docs/backend/keycloak.md`.
- Checked: `scripts/keycloak/check-realm.sh` passed five times in a row, each on a fresh stack (82 of 82; healthy after 26-32 s; about 650-700 MiB memory after the checks). Compose without the variables refuses to start. Login page screenshots in Light, Dark and at 390 px.
- Found: (1) Keycloak 26.8 answers 401 on the Admin API to a client-credentials token with the right roles unless the token has the Admin API audience (client scope `kc-admin-api`); added to `qopt-api-admin`. (2) The first healthcheck matched a nested `"UP"` while readiness was DOWN; it now requires HTTP 200. (3) Fast wrong passwords trigger the quick-login rule before `failureFactor`; the lockout check paces attempts. (4) Theme files are cached as gzip in `data/tmp` across restarts. (5) The check uses the bootstrap administrator, not `qopt-scripts`, to read realm settings: giving `qopt-scripts` `view-realm` would widen its rights.
- Not verified: the Keycloak documentation site was not reachable from the build environment; option, field and attribute names were verified against the 26.8.2 release (`kc.sh start --help`, admin client typings, server jars, Admin API read-back). Docker Hub rate-limited the PostgreSQL 18.0 pull, so the throwaway database is 17.12.
- Files: `deploy/keycloak/{realm-qopt.json,compose.keycloak.yml,themes/qopt/**}`, `scripts/keycloak/check-realm.sh`, `docs/backend/keycloak.md`, `docs/backend/keycloak/*.png`, `PLAN.md`, `LOG.md`.
- Next: B7 proper (Spring Security, Keycloak Testcontainer with this realm); B13 moves the service into `docker-compose.yml` with the `keycloak` database and keeps `${VAR:?}`.
- Open questions: SMTP for password reset (and later verify e-mail); whether Spring Security in Boot 4 sends PKCE for confidential clients by default; compare `docs/backend/keycloak.md` with the 26.8 server guides when the site is reachable.
## 2026-11-25 - coding role (B1, contract update for the implemented API)
- Done: step B1 of `docs/backend/implementation-plan.md` on branch `feat/b1-contract-update` (from the design branch of #156). Contract `docs/api/openapi.yaml` 0.2.0: `PATCH /verifications/{id}` `{"status":"CANCELLED"}` (queued jobs only, 409 `VERIFICATION_NOT_CANCELLABLE`, 403 by the rule of UX spec 3.3) and `PATCH /users/{id}` `{"active":false}` replace the two action URLs; `POST`/`DELETE /session` removed, sign-in (`/oauth2/authorization/keycloak`), sign-out (`POST /logout`, form with `_csrf`) and the refusal address `/sign-in?error=<code>` described outside `/api/v1`, 401 `UNAUTHENTICATED`; `POST /projects/{id}/analyses` (202) and `GET /projects/{id}/analyses/latest` (summary of the latest `analysis_run`, 404 when none); optional `page`/`size` with a `page` object on problems, suggestions, verifications and users (the last three became envelopes) and 422 for out-of-range values; `bearer` security scheme; 404 on `decide`, `startVerification`, cancel and deactivate; `INVALID_CREDENTIALS` removed (no operation returns it), `VERIFICATION_NOT_CANCELLABLE` added. Client types regenerated. Mock: new handlers, pagination, analyses, PATCH validation; `notInContractYet` is empty. SPA: `api.patch`; cancel and deactivate use PATCH; the cancel button shows only while a job is queued and a 409 gives a toast and reloads the progress; lists read the envelopes with `size=200`; sign-in and sign-out go through `IdentityGateway` (`src/shared/api/identity.ts`: server = Keycloak addresses, demo and tests = `src/mocks/identity.ts` with the new page `/demo-sign-in`); SCR-01 shows "Continue to sign in", I-01, I-02 and ERR-02 from `?error=`; the page asked for survives the round trip in `sessionStorage`.
- Checked: `npm run format:check`, `lint`, `typecheck`, `api:check`, `test` (39 files, 448 tests, including the mock contract test with 105 cases) and `build:demo` pass; `test:coverage` 98.74% lines. Playwright with the pre-installed Chromium (the pinned browser build is not in this container): main project 31 of 31 passed; full run 209 passed, 32 failed, 373 skipped; the 32 failures are the visual snapshots, which fail the same way (32) on the unchanged code here, so they come from the fonts and browser build of the container, not from this change.
- Files: `docs/api/openapi.yaml`, `docs/frontend/{api.md,README.md}`, `qopt-web/src/shared/api/{client.ts,client.test.ts,identity.ts,identity.test.ts,pagination.ts,index.ts,interceptor.ts,interceptor.test.ts,schema.gen.ts,types.ts}`, `qopt-web/src/mocks/{handlers.ts,db.ts,identity.ts,contract.test.ts}`, `qopt-web/src/entities/{session,verification,user,suggestion,problem}/api/*`, `qopt-web/src/features/{sign-in,cancel-verification}/**`, `qopt-web/src/pages/{sign-in,demo-sign-in}/**`, `qopt-web/src/app/router/{guards.tsx,routes.tsx}`, `qopt-web/src/app/App.test.tsx`, `qopt-web/src/pages/verification/VerificationPage.test.tsx`, `qopt-web/src/shared/config/{messages.ts,routes.ts}`, `qopt-web/src/main.tsx`, `qopt-web/src/test/setup.ts`, `qopt-web/e2e/{pages/SignInPage.ts,errors.spec.ts,accessibility.spec.ts}`, `PLAN.md`, `LOG.md`.
- Next: B2 (other role); B7 must make `/logout` accept the raw cookie token in the `_csrf` form field, return the browser to the application after sign-in and sign-out, and send refusals to `/sign-in?error=<code>`; B12 adds paging in the interface instead of `size=200`.
- Open questions: (1) UX specification: SCR-08 still offers "Cancel verification" while running and has no text for the 409 (the SPA uses a provisional message, `ERR_NOT_CANCELLABLE`); SCR-01 now leads to Keycloak. The UX specification owner should update SCR-01, SCR-08 and the message list. (2) `listSuggestions` also returned a bare array; it became an envelope like verifications and users, which the plan names, because the `page` object needs one. (3) The visual snapshots need a run in the Playwright Linux container or CI to confirm.
## 2026-11-25 - coding role (back-end step B2: module skeleton, Java 25, shared commons)
- Done: step B2 of `docs/backend/implementation-plan.md` on branch `feat/b2-service-skeleton` (from the design branch of PR #156). Release level per module: 17 for `qopt-protocol`, `qopt-collector-core`, both starters, `qopt-verdict` and `qopt-replay` (two pattern-matching switches in `ParameterSynthesizer` rewritten as `instanceof` chains, same behaviour); 25 for `qopt-service-commons`, `qopt-migrate`, `qopt-platform`. Enforcer: JDK `[25,)` for the build (property `qopt.build.jdk`) and `enforceBytecodeVersion` (extra-enforcer-rules 1.13.0) with `maxJdkVersion = maven.compiler.release` in every module, test scope included. JaCoCo 0.8.13 -> 0.8.14 and SpotBugs 4.9.3 -> 4.9.8 (plugin 4.9.8.1), because the old versions cannot read Java 25 class files. New `qopt-service-commons`: reference enums moved with `git mv` (names `PlatformRole` and `VerdictCode` kept), six event records with `eventId`, `schemaVersion`, `occurredAt`, `Topics`, `ErrorCode` with an HTTP status per value (the contract's 18 codes plus `VERIFICATION_NOT_CANCELLABLE`; a test compares the set with `docs/api/openapi.yaml`). New `qopt-migrate`: migrations, test data and `V7_1` moved with `git mv`; a Spring Boot job that runs Flyway as `app_admin` and exits (config `qopt-migrate.yml`, executable jar with classifier `exec`); the migration-only ITs moved (`ConstraintsIT`, `DatabasePrivilegesIT`, `SchemaMatchesDocumentationIT`, `ReferenceDataIT`, three script tests) on a new base class without a platform context; `AnalysisMigrationIT`, `WorkloadMigrationIT` and `DemoDataIT` stay in `qopt-platform` because they use platform code. `qopt-platform` on Java 25, migrations from `qopt-migrate` (runtime scope) until B11. CI: JDK 25 for `java` and `mutation`, new job `libraries-jdk17`, class-file check `scripts/checks/check-class-versions.py`.
- Decision: ADR 0028 (proposed): `V7_1` keeps a frozen copy of the fingerprint function instead of calling `qopt-platform`; the SQL migrations are unchanged (pure renames), the Java migration has no Flyway checksum, and `V7_1FingerprintTest` (platform) checks that the copy and `Fingerprints` agree.
- Checked (2026-11-25, this container, Docker 29.9.3, OpenJDK 25.0.5.1, 21.0.13.1, 17.0.21.1): baseline on JDK 21 before any change: all tests pass except `ReplayIT.indexVariantPrefixLikeWithTextPatternOps`, which expects the cgroup `cpu.max` value that this container's nested Docker does not expose (the evidence notes "cgroup v2 limits not readable inside the container"). After the change on JDK 25: `./mvnw clean verify -Dit.test='!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS; 807 unit and 174 integration tests (175 minus the excluded method), 0 failures; coverage gate met in all 9 modules with code (Java 93.8% of lines; `qopt-migrate` 96.7%, `qopt-service-commons` 87.1%); 0 Checkstyle, 0 SpotBugs findings. The earlier full run without the exclusion failed only in that method and in a new unit test of mine (`V7_1FingerprintTextTest`, CSV parsing of a newline; fixed in b6c99a0). On JDK 17: the six libraries with `-Dqopt.build.jdk='[17,)' -pl ... -am clean verify` pass, same single environment failure in `ReplayIT`. `javap -v`: `EventBatch` (protocol) and `ParameterSynthesizer` (replay) major version 61; `ErrorCode` (commons) and `Fingerprints` (platform) 69. Enforcer: JDK 17 and 21 rejected for the full build; a Java 25 dependency in `qopt-verdict` rejected by `enforceBytecodeVersion`. PIT on JDK 25 (`mutation` job command): verdict 198/200, replay 594/606, platform analysis 326/339 killed. Executable migration jar against a fresh `postgres:18.0` with `01_roles.sql`: 17 migrations applied, exit 0; second run exit 0; wrong password exit 1.
- Not checked: CI on GitHub (Actions billing); the cgroup assertion of `ReplayIT` (needs a Docker host with cgroup v2 delegation, e.g. the CI runner).
- Files: `pom.xml`, `qopt-*/pom.xml`, `qopt-service-commons/**`, `qopt-migrate/**`, `qopt-platform/src/**` (imports, moved files, `db/migration/V7_1FingerprintTest.java`), `qopt-replay/src/main/java/.../params/ParameterSynthesizer.java`, `.github/workflows/ci.yml`, `scripts/checks/check-class-versions.py`, `docs/decisions/0028-migration-module-without-application-code.md`, `README.md`, `AGENTS.md` (migration path), `CONTEXT.md`, `PLAN.md`, `docs/database/{README.md,design.md}`, `docs/testing/{README.md,load/README.md}`, `scripts/testing/load/run.sh`, module READMEs.
- Next: owner merges #156, then this pull request; B3 (service roles, grants, V14-V17) starts from it.
- Open questions: accept or reject ADR 0028; whether to keep the plan's names `Role` and `Verdict` (kept `PlatformRole` and `VerdictCode`, see `qopt-service-commons/README.md`); B1 adds `VERIFICATION_NOT_CANCELLABLE` to the contract, after which `ErrorCodeTest.AHEAD_OF_CONTRACT` can be emptied.

## 2026-11-25 - coding role (B13 image part: container images)
- Done: image half of step B13 (ADR 0025, 0017) on branch `feat/b13a-container-images`, for the modules that exist. `docker/java-service.Dockerfile`: one Dockerfile for every Spring Boot module (build argument `MODULE`); build stage on `eclipse-temurin:25.0.5.1_2-jdk` with the Maven wrapper (`-pl $MODULE -am -DskipTests package`, cache mount on `~/.m2`); takes the `exec` jar of `qopt-migrate` or the single repackaged jar of a service; Spring Boot layers (`-Djarmode=tools extract --layers`); runtime on `eclipse-temurin:25.0.5.1_2-jre-alpine`, uid 10001, `JAVA_TOOL_OPTIONS` with `-XX:MaxRAMPercentage=75.0`, OCI labels (source, revision); target `service` with a `wget` health check on `${MANAGEMENT_PORT}${HEALTHCHECK_PATH}` (8081, `/actuator/health`), target `job` for `qopt-migrate` without one. `qopt-web/Dockerfile`: production build (`VITE_API_MOCK=false`, `VITE_API_BASE_URL=/api/v1`; `.env.production` already had them), no source maps, no mock service worker; nginx as uid 101 on 8080; SPA fallback, one-year immutable cache for `/assets/`, `no-cache` for `index.html` and client routes, 404 for unrouted `/api/`; security headers and a content security policy with only same-origin scripts, styles, fonts, images and API calls, the one inline script of `index.html` allowed by its hash, which the image build computes (`qopt-web/scripts/csp-hashes.mjs`), and `QOPT_KEYCLOAK_ORIGIN` added to `form-action` for the sign-out redirect. Root `.dockerignore` and `qopt-web/.dockerignore`. `scripts/docker/build-images.sh` builds `qopt-<module>:<sha>` for the modules of ADR 0025 that exist (today `qopt-migrate`, `qopt-web`). `docs/backend/deployment.md` (new).
- Decision (within ADR 0025, recorded in `docs/backend/deployment.md` and the Dockerfile): the web image uses the official `nginx:1.30.8-alpine-slim`, made unprivileged as `nginxinc/nginx-unprivileged` does, because the newest unprivileged tag (1.30.6) had 9 HIGH/CRITICAL findings fixed in nginx 1.30.8, musl 1.2.6-r3 and zlib 1.3.2-r1; switch back when it catches up.
- Checked (2026-11-25, commit `b28bb8c`, Docker 29.9.3, trivy 0.76.2): both images build through the script; `qopt-migrate` against a fresh `postgres:18.0` with `01_roles.sql` applied 17 migrations, exit 0, second run exit 0, wrong password exit 1; `/` and `/projects/1/problems` return `index.html` with all security headers; asset caching and 404s as intended; health check healthy; both images non-root; trivy HIGH/CRITICAL 0 for both (one MEDIUM each, zlib, no fixed base yet); no content security policy violation in Chromium on the production image and on the mock build served by the same nginx (signed-in pages including a chart). The `service` target was checked with `qopt-platform` as a stand-in: healthy with a 200 path, unhealthy with a 404 path. Sizes: `qopt-migrate` 343 MB (90.4 MB gzip), `qopt-web` 31.3 MB (8.8 MB gzip).
- Found: (1) a multi-certificate CA bundle needs one `keytool` import per certificate; (2) `listen [::]` fails on hosts without IPv6, so the server listens on IPv4 only; (3) a 404 for a missing asset got the one-year cache header with `always`; fixed.
- Not done: Java service images (no service modules yet), compose stack, `deploy/compose.prod.yml`, `.env.example`, idle memory of the Java services, push to a registry; `./mvnw verify` and `npm run verify` not run (no Java or SPA source changed; the new `csp-hashes.mjs` passes Prettier and ESLint).
- Files: `docker/java-service.Dockerfile`, `.dockerignore`, `qopt-web/{Dockerfile,.dockerignore,nginx.conf,nginx/security-headers.conf,nginx/csp.conf.template,scripts/csp-hashes.mjs}`, `scripts/docker/build-images.sh`, `docs/backend/deployment.md`, `PLAN.md`, `LOG.md`.
- Next: rest of B13 after B4-B6 (compose stack with `QOPT_KEYCLOAK_ORIGIN`, `group_add` for the Docker socket of `qopt-worker`, memory limits, idle memory per container); services set `management.server.port=8081`.
- Open questions: none.
## 2026-11-25 - coding role (back-end step B3: service roles, grants, migrations V14-V17)
- Done: step B3 of `docs/backend/implementation-plan.md` on branch `feat/b3-service-roles`. Bootstrap `docs/database/sql/01_roles.sql`: group roles `svc_api`, `svc_ingest`, `svc_worker` (NOLOGIN, `CONNECT` on `qopt`, no `TEMPORARY`), login roles `qopt_api`, `qopt_ingest`, `qopt_worker` (one group each), login role `keycloak` owning a separate database `keycloak` (no `CONNECT` on `qopt`); `qopt_app` kept until B11; the script now stops before creating anything when a password variable is missing. Passwords `QOPT_DB_{API,INGEST,WORKER,KEYCLOAK}_PASSWORD` in `.env.example`, `docker-compose.yml`, `docker/db-init/01_roles.sh`, the CI job `database-scripts` and the load-test script. Migrations: V14 per-service grants (table- and column-level, no default privileges for the services, no `TRUNCATE`, no access to `audit_log`); V15 `refresh_endpoint_daily_stats()` `SECURITY DEFINER`, fixed `search_path`, plain refresh first and `CONCURRENTLY` afterwards, `EXECUTE` to `svc_worker` only; V16 `user_account.idp_subject uuid` with unique constraint, `password_hash` nullable (format CHECK unchanged); V17 index `verification_run (project_id, requested_at DESC)`; `CANCELLED` (`is_active = false`) through `R__reference_data.sql` and in `VerificationStatus`. Reference DDL (`02`, `03`, `05`, `10`), `LogicScriptsTest` (03 = bodies of V10 and V15, 05 = V12 part plus the grants of V14-V16), `DatabasePrivilegesIT` (`SERVICE_DECISIONS`: exact rights of each service group on all 32 tables and 5 views; executable routines per group; membership; Keycloak database; behaviour as each login role on a database with the demo data, including a whole verification run to its verdict as `qopt_worker`), `ReferenceDataIT`, test bootstraps in `qopt-migrate` and `qopt-platform` (the only `qopt-platform` change). `run_all.sh` runs the new `sql/93_check_service_roles.sql` as each service role; `92` covers all twelve roles. Data dictionary regenerated (the generator had lost one hand-edited description, restored). `security.md`, `design.md`, database README, `AGENTS.md` checklist, root README, `docs/run-locally.md`.
- Decisions inside ADR 0017 (documented in `security.md` section 1, no new ADR): (1) no default privileges for the service groups, each migration grants explicitly and the test holds the exact decision; (2) `svc_api` can neither read nor write `password_hash`, and gets no access to `audit_log` (no operation reads it; the plan said "select on all application tables"); (3) column-level `UPDATE` for the API on `recommendation.status` and `verification_run.status`, and for the worker on the job columns of `verification_run` only; (4) a cancelled job keeps `finished_at` NULL, because the existing CHECK allows `finished_at` only after `started_at`; the time is in `audit_log`.
- Checked (2026-11-25, base commit 7998281 plus this change, OpenJDK 25.0.5.1 copied from `eclipse-temurin:25-jdk`, Docker 29.9.3): `./mvnw -B -ntp verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS; 807 unit and 1102 integration test cases (parameterized cases counted), 0 failures; coverage gate met in all 9 modules (`qopt-migrate` 96.7%, `qopt-service-commons` 87.0% of lines); 0 Checkstyle, 0 SpotBugs findings. The excluded method needs readable cgroup limits, which this nested Docker does not provide (same as B2). Two deliberate mutations failed as expected: a missing worker right in `SERVICE_DECISIONS` (`DatabasePrivilegesIT`) and a missing grant in `05_grants.sql` (`LogicScriptsTest`). `docs/database/run_all.sh` on a fresh `postgres:18.0`: ALL CHECKS PASSED (62 "ok" lines), also with `--recreate`. `01_roles.sql` with missing variables exits 3 and names them.
- Files: `docs/database/sql/{01_roles,02_schema,03_functions_triggers,05_grants,10_reference_data,92_check_admin_and_superuser,93_check_service_roles}.sql`, `docs/database/{run_all.sh,security.md,design.md,README.md,data-dictionary.md,tools/gen_data_dictionary.py}`, `docker/db-init/01_roles.sh`, `docker-compose.yml`, `.env.example`, `.github/workflows/ci.yml`, `scripts/testing/load/run.sh`, `qopt-migrate/src/main/resources/db/migration/{V14__service_grants,V15__refresh_function,V16__identity_provider_subject,V17__verification_cancel,R__reference_data}.sql`, `qopt-migrate/src/test/java/**/{AbstractMigratedDatabaseIT,DatabasePrivilegesIT,SchemaMatchesDocumentationIT,LogicScriptsTest,ReferenceDataIT}.java`, `qopt-platform/src/test/java/**/AbstractPostgresIT.java`, `qopt-service-commons/src/main/java/**/VerificationStatus.java`, `AGENTS.md`, `README.md`, `docs/run-locally.md`, `PLAN.md`, `LOG.md`.
- Next: B4, B5, B6 switch from `qopt_app` to their own roles. Their Testcontainers bootstraps must pass the four new psql variables to `01_roles.sql` (it now refuses to run without them). B5: the worker cannot `SELECT ... FOR UPDATE` a `project` row (needs `UPDATE`); serialize analysis runs another way (e.g. `pg_advisory_xact_lock`), and use `refresh_endpoint_daily_stats()` instead of an `app_admin` connection. B6: JPA entities of `recommendation` and `verification_run` must write only `status` (`updatable = false` or `@DynamicUpdate`); `password_hash` is not mapped. Existing local volumes need `docker compose down -v`.
- Open questions: confirm the `audit_log` exclusion for `svc_api`; `audit_log.db_role` records `app_admin` for every change because the audit trigger is `SECURITY DEFINER` (pre-existing; `session_user` would name the service role).
## 2026-11-25 - coding role (back-end step B4: `qopt-ingest` service)
- Done: step B4 of `docs/backend/implementation-plan.md` on branch `feat/b4-qopt-ingest` (from `main` at 7998281; B3 runs in parallel and is not merged). New module `qopt-ingest` (Spring Boot 4, Java 25, executable jar with classifier `exec`, plain jar and test jar for the platform fixtures). Moved with `git mv` from `qopt-platform`: `ingest/*` (controller, validator, repository, properties, config), `ProjectTokenAuthenticationFilter`, `ProjectPrincipal`, and the tests `IngestIT`, `IngestControllerTest`, `BatchValidatorTest`, `TestBatches`. The key lookup moved too (`ProjectKeys`, `ProjectKeyService`, `ProjectKeyRepository`); `ProjectService.authenticate` and `ProjectRepository.findByTokenSha256` were removed from the platform, key generation stays there until B8. JDBC batch insert unchanged. New: `IngestService` (one transaction, `BatchStored` application event), `BatchEventPublisher` (`@TransactionalEventListener(AFTER_COMMIT)` publishes `IngestBatchReceived` keyed by project, JSON without type headers; a failed publish increments `qopt_events_publish_failures_total{topic}` and is logged, no retry in the request), Redis cache `projectByKeyDigest` (prefix `qopt:ingest:`, TTL `QOPT_INGEST_KEY_CACHE_TTL`, misses not cached, Redis read and write errors fall back to the database, a failed clear is rethrown), `KeyRotationListener` on `qopt.project.key-rotated` (clears the cache; two retries, then `.DLT`), `IngestProperties` with Bean Validation, meters `qopt_ingest_batches_total{result=accepted|rejected|unauthorized|failed}` and `qopt_ingest_statements_total`, ECS JSON logs with `traceId`/`spanId` (Micrometer Tracing, OpenTelemetry bridge, no exporter; Kafka observation on), virtual threads on, Actuator `health`, `info`, `prometheus` on management port 8081, three stateless security chains (ingest with project key, Actuator, everything else refused). Database role: `QOPT_DB_INGEST_USER` / `QOPT_DB_INGEST_PASSWORD`, default `qopt_app` as the documented interim value until B3.
- Decisions (no ADR, flagged for the coordinating session): (1) the fingerprint function is copied into `qopt-ingest` (`StatementFingerprints`), as ADR 0028 did for `V7_1`, instead of moving `Fingerprints` to `qopt-service-commons`, because B5 moves the analysis package in parallel; `IngestFingerprintTest` (platform, jqwik, fixed seed) checks that both agree and must move with `Fingerprints` in B5. (2) The rotation event names the project, not the old digest, so the whole key cache is cleared. (3) `server.tomcat.max-connections` defaults to 200 (`QOPT_INGEST_MAX_CONNECTIONS`), because with virtual threads the thread pool no longer bounds how many bodies of up to 8 MB are buffered at once; 200 is the bound the platform had with 200 threads, not a measurement.
- Platform: the ingest filter chain and `qopt.ingest.*` settings removed; tests that need collected statements store batches through SQL with `qopt-ingest`'s `IngestRepository` in a transaction (`AbstractPostgresIT.ingest`, test-scope dependency on `qopt-ingest` without transitive dependencies, so Kafka and Redis auto-configuration stay off the platform's class path); `TransactionsIT` expects the database exception instead of 400/500; `AdminFlowsIT` checks the key digest instead of a 401; the registration tests of the old `IngestIT` moved to `ProjectRegistrationIT`; slice tests no longer mock `IngestRepository`.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, base commit 7998281 plus this branch): `./mvnw -B -ntp verify -Dit.test='!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS; the excluded method is the known cgroup assertion that nested Docker cannot satisfy (LOG entry of B2). `qopt-ingest`: 50 unit tests and 7 integration tests (`IngestIT` on `postgres:18.0`, `apache/kafka:4.1.1`, `redis:8.2.2-alpine`), 0 failures, line coverage 97.0% (392/404; module gate set to 80%); `qopt-platform`: 364 unit and 79 integration tests, 0 failures, 95.4%; all modules 93.9%; 0 Checkstyle, 0 SpotBugs findings; `scripts/testing/check-test-names.sh` ok; class-file check: `qopt-ingest` major version 69.
- Not checked: CI on GitHub; the excluded `ReplayIT` method; the service against the real compose stack (B13); memory and latency (B13, B17).
- Files: `qopt-ingest/**` (new, with moved files), `pom.xml` and `qopt-coverage/pom.xml` (module), `qopt-platform/pom.xml`, `qopt-platform/src/main/java/.../{security/SecurityConfig,project/ProjectService,project/ProjectRepository}.java`, `qopt-platform/src/main/resources/application.yml`, platform tests (see above), `qopt-platform/README.md`, `PLAN.md`, `LOG.md`.
- Next: coordinating session reviews and merges; after B3 the default of `QOPT_DB_INGEST_USER` becomes `qopt_ingest` and `AbstractIngestIT` uses that role (the roles script already receives an `ingest_password` variable); B5 moves `IngestFingerprintTest` with `Fingerprints` and needs its own fixture for collected statements (it can use `qopt-ingest`'s repository the same way); B8 publishes `ProjectKeyRotated`; B13 adds the Dockerfile and compose service; B6's commons logging and tracing configuration may replace the tracing dependencies declared in `qopt-ingest/pom.xml`.
- Open questions: whether the fingerprint copy should instead move to `qopt-service-commons` after B5 (one implementation instead of a copy plus a parity test); the root `README.md` module list does not name `qopt-ingest` yet (left out to avoid conflicts with B5/B6).
## 2026-11-25 - coding role (back-end step B6: `qopt-api` foundation)
- Done: step B6 of `docs/backend/implementation-plan.md` on branch `feat/b6-qopt-api-foundation` (from `main` at 7998281, in parallel with B3, B4, B5). New module `qopt-api` (Spring Boot 4.1.2, Java 25, virtual threads): JPA with `ddl-auto=validate`, `open-in-view=false`, `default_batch_fetch_size=50`; `CurrentUserJpaTransactionManager` runs `set_config('qopt.current_user_id', ..., true)` at the start of each transaction with a known user (`CurrentUserIdSource`; no user before B7); the entities of architecture section 5 mapped against the current schema (`idp_subject`, `password_hash` and `CANCELLED` not mapped), the four views as immutable entities, recommendation kinds as JOINED inheritance on `kind`; `ApiExceptionHandler` with Problem Details (`code` from `ErrorCode`, `reference` = first eight digits of the trace ID, `fieldErrors` with the contract codes, 422 `VALIDATION_FAILED`, 500 `INTERNAL` without exception text); springdoc 3.2.0 (the release built for Spring Boot 4.1.2 per its release notes; swagger-ui webjar raised to 5.35.1 for the DOMPurify advisories) publishing a document with the contract's server, paths and security schemes; `OpenApiContractIT` (openapi-diff 2.1.7) compares it with `docs/api/openapi.yaml` for the implemented paths and writes the 25 missing operations to `target/contract/missing-operations.txt`; ArchUnit rules of architecture section 4 (`ArchitectureTest`); statement-count helper (datasource-proxy, test scope); `GET /api/v1/roles` end to end as the feature template; interim security (only `GET /api/v1/roles` and `health`, `info`, `prometheus` on management port 8081 open, everything else 401 `UNAUTHENTICATED` problem+json, 403 `FORBIDDEN` for state-changing requests without CSRF token). `qopt-service-commons`: observability auto-configuration (ECS console logging and 100% sampling as lowest-precedence defaults, `X-Trace-Id` response header filter, `TraceReferences`); active only with Micrometer Tracing on the class path, so `qopt-platform` and `qopt-migrate` keep their log format. Database role: `QOPT_DB_API_USER` defaults to the interim value `qopt_app` until B3 is merged.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1, branch tip of the code commits): `./mvnw -B -ntp verify -Dit.test='!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 4 min 51 s; Surefire 914 and Failsafe 1137 test cases from the reports, 0 failures, 0 errors; coverage gate met in all 10 modules with code (`qopt-api` 96.4% of lines, gate 80%; `qopt-service-commons` 90.4%; all Java 94.0%); 0 Checkstyle and 0 SpotBugs findings; class-file check and test-naming check pass. The excluded method is the known nested-Docker cgroup case from B2. Packaged jars against a fresh `postgres:18.0` with `01_roles.sql`: migration job exit 0; `GET /api/v1/roles` 200 with the four roles and `X-Trace-Id`; `GET /api/v1/projects` 401 problem+json; health UP and Prometheus histogram buckets on the management port; every log line ECS JSON with `traceId` and `spanId` (start-up 8.7 s in this container).
- Not checked: CI on GitHub (Actions billing); the switch to `qopt_api` (needs B3).
- Files: `qopt-api/**`, `qopt-service-commons/{pom.xml,README.md,src/**/observability/**,src/main/resources/META-INF/**}`, `pom.xml`, `qopt-coverage/pom.xml`, `.github/workflows/ci.yml` (contract report path), `README.md`, `PLAN.md`, `LOG.md`.
- Next: coordinating session merges B3, then sets `QOPT_DB_API_USER` to `qopt_api` (and `ApiDatabase` in the tests); B7 replaces `CurrentUserIdSource` and the interim `SecurityConfig`, opens `/v3/api-docs` and Swagger UI to signed-in users; B8 adds the roles cache; B9/B10 add the entities still kept as IDs (fingerprint, endpoint, code location, analysis run, evidence, measurements).
- Open questions: (1) the contract's `Problem.code` has no code for 405, 406 and 415; the handler keeps the HTTP status and sends `VALIDATION_FAILED` - add codes such as `METHOD_NOT_ALLOWED` and `UNSUPPORTED_MEDIA_TYPE` to the contract, or keep this? (2) Spring Framework 7 no longer sets `type`; problems omit it, which RFC 9457 reads as `about:blank` (the contract example shows it explicitly). (3) No `JacksonConfig` was needed: Spring Boot's Jackson 3 defaults already write ISO 8601 times. (4) Unreadable JSON bodies give 422 `VALIDATION_FAILED` because `ErrorCode` has no 400 code.

## 2026-11-25 - architecture role (coordination of the back-end waves)
- Done: reviewed, verified locally (JDK 25, Docker, full `./mvnw verify` with only the cgroup method of `ReplayIT` excluded) and merged B1 (#160), B2 (#159), B3 (#161), B4 (#163), B6 (#164), B7 realm part (#158), B13 image part (#162), B14 configuration part (#157). Commits rebased with the owner as author. Fixes made during review: Grafana reads the `grafana_roles` claim of the realm; `ErrorCode` follows the B1 contract; B4 and B6 connect with their own roles `qopt_ingest` and `qopt_api` after B3; ADR 0028 accepted under the owner's delegation.
- Decision (open question of B6): a request body that is not JSON answers 400 `MALFORMED_REQUEST`; a JSON field of the wrong type stays 422 `VALIDATION_FAILED` with `FORMAT`; 405, 406 and 415 get `METHOD_NOT_ALLOWED`, `NOT_ACCEPTABLE` and `UNSUPPORTED_MEDIA_TYPE`. A Problem without `type` stays (RFC 9457 reads it as `about:blank`). Files: `docs/api/openapi.yaml`, `qopt-web/src/shared/api/schema.gen.ts`, `ErrorCode`, `ProblemFactory`, `ApiExceptionHandler` and their tests, `docs/backend/architecture.md`.
- Checked: `./mvnw -B -ntp verify -pl qopt-service-commons,qopt-api -am` BUILD SUCCESS; `npm run api:check`, `npm run typecheck`, Vitest for `src/mocks` and `src/shared` (194 tests) pass.
- Next: B5 (worker), B7 (security), then B8-B10, B13 stack, B14 meters, B11, B12, B15, B16.
- Open questions: none.
## 2026-11-25 - coding role (back-end step B5: qopt-worker service)
- Done: step B5 of `docs/backend/implementation-plan.md` on branch `feat/b5-qopt-worker`. New module `qopt-worker` (Java 25, Spring Boot 4; plain jar plus `exec` jar; configuration `qopt-worker.yml`, because `qopt-platform` has the plain jar on its classpath until B11, as with `qopt-migrate`). Moved with `git mv`: the analysis engine (`AnalysisService`, repository, detectors, advisors, `Fingerprints`, plan parser, records), the verification job (`VerificationWorker`, `VerificationRepository`, `ReplaySpecs`, `SnapshotReplayRunner`) and the maintenance refresh, with their unit, jqwik and PIT set-up, `PetClinicAnalysisIT`, `VerificationWorkflowIT`, `VerificationIT`. Kafka listeners for `verification.requested` (claim of exactly that job with `SKIP LOCKED`, run, `verification.completed` after commit), `analysis.requested` and `ingest.batch-received` (min-interval rule of ADR 0018 in one SQL query over `ingest_batch` and `analysis_run`); `DefaultErrorHandler` with bounded retries and `<topic>.DLT` (Spring Kafka 4's default suffix is `-dlt`, so the resolver is explicit); `max.poll.records=1`, `max.poll.interval.ms` 60 min (proposal). The former poller is the fallback sweep (60 s, jobs older than 60 s). Analysis copy restored from the project's latest snapshot with `SnapshotDatabase` (`qopt.analysis.jdbc-url` stays as an override), snapshot recorded in `analysis_run.snapshot_id`. Replays on one dedicated platform thread; container limits from `qopt.replay.container.*` (memory 1 GB in `qopt-worker.yml`). Meters `qopt_analysis_duration_seconds{trigger}`, `qopt_verification_duration_seconds{status}`, `qopt_verification_total{status,verdict}`, `qopt_verification_queue_depth`, `qopt_events_publish_failures_total`; ECS JSON logs; management port 8081, main connector off (`server.port=-1`).
- Decisions (small, recorded here and in the pull request, no ADR): (1) the API- and page-facing classes of `analysis/*` and `verification/*` stay in `qopt-platform` (`AnalysisController`, `ProblemBrowser`, `VerificationService`, `JdbcVerificationService`, `SnapshotService`, `SnapshotRepository`, `DumpHeader`): they serve the retired pages and are re-implemented in `qopt-api` by B8-B10; the worker holds no API code. (2) `qopt-platform` depends on the worker's plain jar (Kafka, actuator and Prometheus excluded) and scans only `worker.analysis`, `verification`, `maintenance`, `copy`; it keeps its MVP analysis copy (`qopt.analysis.restore-snapshot=false`). (3) Database account: `QOPT_DB_WORKER_USER` / `QOPT_DB_WORKER_PASSWORD`, interim value `qopt_app`; the `app_admin` refresh path is confined to `maintenance/EndpointStatsRefresh` for the switch to `SELECT refresh_endpoint_daily_stats()` after B3. (4) `VerificationWorkflowIT` now starts jobs through a Kafka record (real replay); `WorkerEventsIT` and `SweepWithoutKafkaIT` stub the replay to test the job lifecycle.
- Checked (2026-11-25, this container, Docker 29.9.3 with cgroup v1, Temurin 25.0.5.1, Maven 3.9.11 because the wrapper's download is blocked here): `mvn -B -ntp '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false verify` on 84f3af9 failed only on one SpotBugs finding in `qopt-worker` (fixed in 337a638); resumed from `qopt-worker` on 337a638: BUILD SUCCESS. `qopt-worker` 170 unit and 22 integration tests, 95.8% lines (1331/1390), 89.2% branches, gate 80%; `qopt-platform` 247 unit and 76 integration tests, 94.4% lines; 0 Checkstyle, 0 SpotBugs. (With that `it.test` pattern Failsafe also runs the unit classes; the integration counts above are the differences.) The excluded method is the one named in the task (cgroup limits not visible in nested Docker). PIT (`mvn -pl qopt-worker test-compile org.pitest:pitest-maven:mutationCoverage`, same targets as before the move): 329 of 342 killed (96.2%), before 326 of 339 (96.2%, `docs/testing/strategy.md` section 6); a new survivor on `AnalysisDatabase.snapshotId` was killed by an added test.
- Not checked: CI on GitHub; the worker against the services of B4/B6 (they do not exist on `main` yet); `docker compose` (B13).
- Files: `qopt-worker/**`, `qopt-platform/{pom.xml,src/**}` (moved files, imports, `AnalysisPagesIT` with the page and JSON API parts of the old `PetClinicAnalysisIT`, `restore-snapshot=false`), `pom.xml`, `qopt-coverage/pom.xml`, `.github/workflows/ci.yml` (mutation job also on `qopt-worker`), `README.md`, `PLAN.md`, `LOG.md`.
- Next: after B3 merges, switch `EndpointStatsRefresh` to `SELECT refresh_endpoint_daily_stats()` and the default of `QOPT_DB_WORKER_USER` to `qopt_worker`; B4 needs the same fingerprint function as the worker (`Fingerprints` moved here with `analysis/*`; the coordinating session decides whether it goes to `qopt-service-commons`); B13 adds the worker image and `.env.example` variables; `docs/testing/strategy.md` section 6 should name `qopt-worker` instead of `qopt-platform` (reviewer role).
- Open questions: the min-interval rule leaves a trailing batch unanalysed until the next batch after the interval (as ADR 0018 states the rule); the 60-minute poll interval and the 5-minute min-interval are proposals until replay and analysis times are measured on the VM.

## 2026-11-25 - coding role (back-end step B7: security with Keycloak, backend for frontend)
- Done: step B7 of `docs/backend/implementation-plan.md` in `qopt-api` on branch `feat/b7-keycloak-security`, rebased onto `main` at c988c7d. Browser chain: `oauth2Login` against realm `qopt` (client `qopt-api`) with PKCE `S256` added explicitly (Spring Security 7.1.2 adds it by default only for public clients or `requireProofKey`), Spring Session Data Redis (namespace `qopt:api:session`, indexed by account id, 30 min), cookie `SESSION` HttpOnly/Secure/SameSite=Lax, CSRF cookie `XSRF-TOKEN` (Secure, SameSite=Lax) accepted raw in `X-XSRF-TOKEN` and in the `_csrf` form field of `POST /logout`, OIDC RP-initiated logout back to `{baseUrl}/`, return to `/` after sign-in, refusals to `/sign-in?error=ACCOUNT_DEACTIVATED|UNAUTHENTICATED`, 401/403 problem+json under `/api/**`, API documentation for signed-in users only (guest sent to sign-in), no generated login page. Bearer chain: JWT resource server with the issuer from configuration; only `azp = qopt-scripts` accepted; tokens act as the platform account `QOPT_SCRIPTS_ACCOUNT_EMAIL` (linked to the service account's subject on first use) plus authority `CLIENT_SCRIPTS`. `AccountSignIn` (shared by `PlatformOidcUserService` and `PlatformJwtConverter`): subject -> `user_account.idp_subject` (now mapped), else link once by verified e-mail if the account is unlinked, refuse unknown (`UNAUTHENTICATED`) and deactivated (`ACCOUNT_DEACTIVATED`, neither linked nor marked) accounts, authorities from `user_role` (`Roles`), `last_login_at` per browser sign-in and once per Bearer token. Role matrix `Action` (UX spec 3.3) with `@Allowed(Action.X)` (meta-annotated `@PreAuthorize`, template defaults) and `AccessRules`; `@OpenToGuests` for `GET /session` and `GET /roles`; `ArchitectureTest` now requires one of the two on every handler. `GET /api/v1/session` (masked name and roles from `v_user_account_masked`, own e-mail, 204 for a guest; contract diff clean). `CurrentUser` feeds `qopt.current_user_id`. `KeycloakAdminClient` (keycloak-admin-client 26.0.13, client `qopt-api-admin`) and `AdminBootstrap` (first administrator from `QOPT_ADMIN_USER`/`QOPT_ADMIN_PASSWORD`: Keycloak user with verified e-mail and temporary password, platform row with `ADMINISTRATOR`, Keycloak user deleted again if the row fails). `PlatformSessions.endAll(userId)` for B8. Dependencies pinned in `qopt-api/pom.xml`: `jakarta.ws.rs-api` 3.1.0 (RESTEasy 6.2 of the admin client) and `commons-io` 2.20.0 (2.11.0 from resteasy-multipart broke Testcontainers' file copy and has CVE-2024-47554).
- Tests: Keycloak Testcontainer (testcontainers-keycloak 4.4.1, image `keycloak/keycloak:26.8.2`, `deploy/keycloak/realm-qopt.json` and theme, secrets and redirect URIs from the environment) and Redis 8.2.2 with a password, service on a fixed free port. `BrowserSignInIT` (real HTTP through Keycloak's login form: PKCE parameters, Redis session indexed by account, linking by verified e-mail in another letter case, second sign-in by subject after an e-mail change, cookie flags, logout deletes the Redis session and ends the Keycloak session, logout and API POST without CSRF -> 403), `SignInRefusalIT` (deactivated, unknown, unverified e-mail, account linked to another subject, failed callback), `BearerTokenIT` (`qopt-scripts` token allowed on a `START_ANALYSIS`/`VIEW` endpoint and 403 on `MANAGE_USERS`, no session, no CSRF, other client's token and invalid token -> 401), `MethodSecurityIT` (every action x role), `SessionApiIT`, `SecurityIT` (guest 401s, 204 without session), `AdminBootstrapIT`, `KeycloakAdminClientIT`, `PlatformSessionsIT`, unit tests (`ActionTest` compares the matrix with an independent copy of the 3.3 table). Found while testing: Spring Security's `csrf()` MockMvc post-processor swaps the shared chain's token repository for a session-based one; tests use `SignedIn.csrfToken()` instead.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, commit 35ae3ef): `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 5 min 45 s; 2403 test cases from the Maven summaries, 0 failures, 0 errors; coverage gate met in all 11 modules with a gate (`qopt-api` 97.2% of lines, gate 80%; `qopt-service-commons` 90.7%); 0 Checkstyle, 0 SpotBugs findings. Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps` (nested-Docker cgroup limits, as in B2-B6).
- Not checked: CI on GitHub; a real browser against a running stack (B13 adds Keycloak and Redis to the compose file; `.env.example` lists the new variables); the realm import against PostgreSQL 18 of the shared database.
- Files: `qopt-api/{pom.xml,README.md}`, `qopt-api/src/main/resources/application.yml`, `qopt-api/src/main/java/**/{security,session,user/service}/**`, `user/persistence/{UserAccountEntity,UserAccountRepository,AccountProfile}.java`, `config/{JpaConfig,ClockConfig}.java`, `role/web/RoleController.java`, tests under `qopt-api/src/test/**`, `.env.example`, `docs/backend/keycloak.md`, `PLAN.md`, `LOG.md`.
- Next: B8 calls `PlatformSessions.endAll` on deactivation and role changes and uses `KeycloakAdminClient` for `addUser`; B8-B10 put `@Allowed(Action.X)` on every handler (ownership of "cancel own verification" in the service); B13 runs Keycloak (port 8180 locally) and Redis in compose with `QOPT_OIDC_ISSUER_URI` reachable from `qopt-api`.
- Open questions: (1) after a refusal the Keycloak SSO session remains, so "Continue to sign in" repeats the refusal until the user signs out at Keycloak; acceptable, or end the Keycloak session on refusal? (2) Back-channel logout not enabled. (3) Authorities are fixed for the session; roles shown by `GET /session` are read fresh, so they can differ until B8 ends sessions on role changes. (4) `lastProjectId` is always null (no column).

## 2026-11-25 - coding role (back-end step B16: continuous deployment to Coolify)
- Done: step B16 of `docs/backend/implementation-plan.md` as far as possible without the owner's credentials, on branch `feat/b16-deployment`. `.github/workflows/deploy.yml`: `workflow_run` of `ci` on `main`, only for a push of this repository with conclusion `success` (every `ci` job is a gate; the header lists the jobs that must exist, including `sonar`, `dependency-scan`, `image-scan` from B15); job `images` builds the five images with `scripts/docker/build-images.sh` and pushes them to `ghcr.io/<owner>/` with the 12-character SHA tag and `main` (workflow token, `packages: write`); job `deploy` skips with a notice when `COOLIFY_URL`, `COOLIFY_TOKEN`, `COOLIFY_RESOURCE_UUID` or the variable `PUBLIC_HOST` is missing, otherwise runs `scripts/deploy/coolify-deploy.sh` (PATCH envs `IMAGE_TAG`, POST `/api/v1/deploy?uuid=`, polls GET `/api/v1/deployments/{uuid}`) and `scripts/deploy/smoke-check.sh` (`/` 200 `text/html`, `/api/v1/session` 401 `application/problem+json`). `.github/workflows/rollback.yml`: `workflow_dispatch` with input `sha`, checks the commit is on `main` and the five images exist, redeploys that tag, smoke check. Both share the concurrency group `production`. Runbook in `docs/backend/deployment.md` section 8 (owner's one-time tasks with every secret by name, first start, first administrator in the platform and in Keycloak `master`, copying a snapshot, `pg_dump` backup, rollback).
- Sources: Coolify API from the OpenAPI file of Coolify 4 in the Coolify repository (v4.x branch, read 2026-11-25); the documentation site coolify.io was not reachable from this environment (DNS refused). The deployment `status` has no enum in the file; the end states the script waits for (`finished`, `failed`, `cancelled-by-user`) are to be confirmed on the first run (runbook 8.2 step 6).
- Checked (2026-11-25, this container, Docker 29.9.3): `docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:1.7.7` exit 0, no findings, on all workflows (`latest` could not be pulled: Docker Hub rate limit); shellcheck 0.10.0 (from the same image) clean on `scripts/deploy/*.sh` and `scripts/docker/build-images.sh`; both scripts run against a local mock of the Coolify API and of the public site: success (queued → in_progress → finished, exit 0, body `{"key":"IMAGE_TAG","value":"<tag>","is_literal":true}` received), failed deployment (exit 1), missing `IMAGE_TAG` variable (404, exit 1 with the hint), wrong token (401, exit 1), invalid tag (exit 2), timeout (exit 1); smoke check pass (exit 0), wrong `/api/v1/session` answer (exit 1 after the timeout), unreachable host (exit 1); the mermaid diagram of section 8 validates.
- Not checked: any run on GitHub (the `workflow_run` trigger works only from `main`); image push to ghcr.io; a real Coolify instance; the smoke check against the real stack; backup and restore commands on the VM.
- Files: `.github/workflows/{deploy,rollback}.yml`, `scripts/deploy/{coolify-deploy,smoke-check}.sh`, `docs/backend/deployment.md`, `PLAN.md`, `LOG.md`.
- Next: owner tasks of runbook 8.1; after B13b (`deploy/compose.prod.yml` with `image: ghcr.io/<owner>/qopt-<module>:${IMAGE_TAG}`) and B15 merge, the first push to `main` pushes images; first deployment by hand in Coolify (8.2), then the pipeline; show once that a failing gate prevents deployment; B17 load test on the deployed stack.
- Open questions: (1) ADR 0025 names `/actuator/health` for the smoke check; Actuator is on the management port and not routed publicly, so the smoke check uses `/` and `/api/v1/session` instead (needs a note on ADR 0025 or a superseding ADR if the coordinator wants it formal). (2) ADR 0024 says the deploy job `needs` every gate; `workflow_run` with conclusion `success` is used instead (equivalent, keeps `ci.yml` untouched). (3) Private packages with a read token on the VM or public packages (runbook 8.1 step 3)? (4) `deploy/compose.prod.yml` must reference `${IMAGE_TAG}` exactly so; to be checked when B13b merges. (5) Runbook section 7 left for B13b.
## 2026-11-25 - coding role (back-end step B14, code part: service meters, monitoring role, CI job)
- Done: step B14 code part on branch `feat/b14b-service-meters` (ADR 0023). Worker: publish failure counter tagged `topic` (was `service`), one series per produced topic; every series of `qopt.analysis.duration{trigger}`, `qopt.verification.duration{status}` and `qopt.verification{status,verdict}` registered at start-up (DONE with four verdicts, FAILED and REFUSED with `NONE`); percentile histograms for `http.server.requests`, `qopt.analysis.duration`, `qopt.verification.duration`; Micrometer Tracing with the OpenTelemetry bridge and Kafka observation on template and listeners, so the worker's log lines carry the producer's trace ID. Ingest: common meter tag `service` removed (Prometheus adds it per target; it arrived as `exported_service`). Scrape tests per service (`ApiObservabilityIT`, `IngestObservabilityIT`, `WorkerObservabilityIT`) assert every meter the dashboards and alerts query and no `service` label; the worker test also checks ECS and the trace ID from a `traceparent` header. Monitoring role `qopt_monitor` (member of `pg_monitor`, `CONNECT` on `qopt`, nothing on schema `public`) in `docs/database/sql/01_roles.sql` (optional psql variable `monitor_password`) and `docker/db-init/01_roles.sh` (from `POSTGRES_EXPORTER_PASSWORD` when set); `DatabasePrivilegesIT` checks it; `92_check_admin_and_superuser.sql` lists it. CI job `observability` runs `scripts/ci/check-observability.sh`. `qopt-platform` excludes the worker's tracing dependencies, so it keeps its plain log format.
- Decisions (small, no ADR): the monitoring password is optional so that the existing callers of `01_roles.sql` keep working; without the role `QoptDatabaseDown` fires. `CANCELLED` has no worker series (the API sets it). The api has no custom meter until it publishes events.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1): `./mvnw -B -ntp verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` on caaea30 passed every module up to `qopt-api` and failed in `WorkerObservabilityIT` (another cached context took the Kafka record); after the fix, resumed with `-pl qopt-worker,qopt-platform,qopt-coverage`: BUILD SUCCESS. 0 Checkstyle, 0 SpotBugs; line coverage `qopt-worker` 96.1% (1346/1400), `qopt-ingest` 97.0%, `qopt-api` 96.4%, `qopt-migrate` 96.7%; gate holds. Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps` (cgroup limits not visible in nested Docker). `scripts/ci/check-observability.sh`: all checks passed.
- Not checked: CI on GitHub; the stack with the services (B13 wires `deploy/compose.observability.yml`); acceptance of B14 (dashboards after k6, trace ID across api and worker in Loki, Telegram alert).
- Files: `qopt-worker/{pom.xml,src/**,README.md}`, `qopt-ingest/src/{main/resources/application.yml,test/**}`, `qopt-api/src/test/**`, `qopt-platform/pom.xml`, `qopt-migrate/src/test/**`, `docs/database/{sql/01_roles.sql,sql/92_check_admin_and_superuser.sql,security.md,README.md}`, `docker/db-init/01_roles.sh`, `.github/workflows/ci.yml`, `docs/backend/observability.md`, `PLAN.md`, `LOG.md`.
- Next: B13b adds `POSTGRES_EXPORTER_PASSWORD` to the environment of the `postgres` container and includes `deploy/compose.observability.yml`; B7 adds the Keycloak client `grafana`; then the B14 acceptance run.
- Open questions: none.
## 2026-11-25 - coding role (back-end step B13: compose stack)
- Done: stack part of step B13 on branch `feat/b13b-compose-stack`. `docker-compose.yml` is now the full local stack (project `qopt`): PostgreSQL 18.0 with the `docker/db-init` roles (service renamed `metadata-db` → `postgres`, the host name the observability files expect), `qopt-migrate` first (`service_completed_successfully`), Kafka 4.1.1 KRaft single broker (heap 256 MB), Redis 8.2.2 with password and no persistence, Keycloak 26.8.2 with the realm import on the shared database (`KC_HOSTNAME_BACKCHANNEL_DYNAMIC` so `qopt-api` can use `http://keycloak:8080` while the issuer stays the browser URL), `qopt-api`, `qopt-ingest`, `qopt-worker` (Docker socket with `group_add: ${DOCKER_GID}`, snapshot folder read-only, also in `qopt-api`), `qopt-web`, and a local Traefik 3.6.2 with the production path rules on `127.0.0.1:8088`; health checks and memory limits everywhere, every secret `${VAR:?}`. `docker-compose.observability.yml` includes `deploy/compose.observability.yml` as an optional second file. `deploy/compose.prod.yml` (Coolify): GHCR images with `${IMAGE_TAG:?}`, Traefik labels (`/` → web, `/api/v1/ingest` → ingest, `/api/`, `/oauth2/`, `/login/`, `/logout` → api, Keycloak and Grafana on sub-domains; Grafana labels in `deploy/compose.observability.prod.yml`, merged through `include`). `.env.example` rewritten: every variable, no values (optional ones commented with their defaults). `scripts/docker/generate-env.sh` (random secrets) and `scripts/docker/stack-smoke.sh`. No Java code or `application.yml` changed.
- Decisions (no ADR, for the coordinating session): (1) Keycloak-related variables for B7: `QOPT_KEYCLOAK_ISSUER_URI`, `QOPT_KEYCLOAK_INTERNAL_URL`, `QOPT_KEYCLOAK_REALM`, `QOPT_API_CLIENT_SECRET`, `QOPT_API_ADMIN_CLIENT_SECRET`, `QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD`, `QOPT_PUBLIC_URL`, `QOPT_REDIS_HOST`/`QOPT_REDIS_PASSWORD` (`docs/backend/deployment.md` section 7); B7 should read these names or the compose files must follow B7's names. (2) One variable `GRAFANA_OAUTH_CLIENT_SECRET` for both the realm import and Grafana. (3) A local Traefik instead of an nginx proxy, so the labels are exercised locally.
- Checked (2026-11-25, this container, Docker 29.9.3, Compose 5.7.1): images built from `9625df2` with `docker/java-service.Dockerfile` and `qopt-web/Dockerfile`; `QOPT_IMAGE_TAG=9625df254bd4 IDLE_SECONDS=120 scripts/docker/stack-smoke.sh` on commit `c1045da`: all checks passed (compose configs incl. observability and production; production file refuses an empty environment; migrate exit 0 with 21 migrations; all nine other services healthy; issuer and back-channel endpoints; routing; project created as `qopt_api` through SQL; ingest 401 without and 202 with the key; batch stored; worker analysis after the Kafka event). Idle memory recorded in `docs/backend/deployment.md` section 10 (total 1,794.9 MiB, Keycloak 79% of its 768 MB limit). Found: Traefik 3.5.3 cannot talk to Docker 29 (API 1.24 refused), fixed with 3.6.2. Docker Hub 429 on several pulls; retries succeeded.
- Not checked: `./mvnw verify` (no Java code or application configuration changed); the observability stack started together with the platform (config only; needs B14b's `qopt_monitor` role and a Telegram token file); `deploy/compose.prod.yml` on Coolify (entry point and resolver names, proxy network, `include` and repository bind mounts are UNVERIFIED, B16); a worker restore through the socket from inside the container (needs B8 snapshots); trivy on the three new service images.
- Files: `docker-compose.yml`, `docker-compose.observability.yml`, `deploy/compose.prod.yml`, `deploy/compose.observability.prod.yml`, `.env.example`, `docker/snapshots/.gitignore`, `scripts/docker/{generate-env.sh,stack-smoke.sh}`, `docs/backend/deployment.md`, `docs/run-locally.md`, `README.md`, `PLAN.md`, `LOG.md`.
- Next: B7 aligns its property names with section 7 (or tells which to rename); B14 starts the observability include with the platform; B16 verifies the Coolify specifics and adds the image push.
- Open questions: should Keycloak's limit go to 1 GB (79% used idle)? Should `deploy/compose.prod.yml` be generated from `docker-compose.yml` instead of kept by hand (two copies of the service definitions)?
## 2026-11-25 - coding role (back-end step B15: quality gates)
- Done: step B15 of `docs/backend/implementation-plan.md` (ADR 0024) on branch `feat/b15-quality-gates`, from `main` at 9625df2 (B11 is not merged yet; the JaCoCo threshold stays at 0.70). New CI jobs `sonar`, `dependency-scan`, `image-scan` (added at the end of `.github/workflows/ci.yml`, no existing job changed); `scripts/ci/sonar-gate.sh` (throwaway SonarQube Community 26.10, random admin password, Standard Experience mode, token, gate `qopt-overall` on overall code with exactly four conditions: coverage < 80, duplicated lines > 3, reliability or security rating worse than A; Maven Sonar plugin; status from `api/qualitygates/project_status`, exit 1 on ERROR); `scripts/ci/scan-images.sh` (builds with `build-images.sh`, Trivy 0.76.1 per image, HIGH and CRITICAL with a fix); root `pom.xml` (additive: plugin versions and `pluginManagement` for the Sonar plugin, Dependency-Check 13.0.0 with CVSS 7, NVD key from `NVD_API_KEY`, cached data directory, and license-maven-plugin 2.9.0 with an open-source allow list; Sonar exclusions; two dependency pins); `.github/dependabot.yml` (maven, npm, github-actions, docker); `config/dependency-check/suppressions.xml` (empty), `config/license/own-modules.properties`; `docs/testing/README.md` ("Quality gates"), `docs/testing/strategy.md` (sections 2, 9.1, 11, new 13).
- Defects found by the gates and fixed: (1) the `IN (?, ...)` fingerprint pattern in `qopt-ingest` and `qopt-worker` threw `StackOverflowError` from about 1 000 placeholders (Sonar S5998), and the quoted-identifier and string-constant patterns of `FilterPredicates` and `NPlusOneAdvisor` likewise; possessive quantifiers, three regression tests that failed before the fix; (2) `VerificationRepository.claimNext()` reached its `@Transactional` overload through `this` (S2229); (3) `lz4-java` 1.11.2 and `snappy-java` 1.1.10.7 (HIGH, from `kafka-clients`) in the `qopt-ingest` and `qopt-worker` images, pinned to 1.11.4 and 1.1.10.9. Smaller fixes: null checks after `queryForObject` and view lookup, re-interrupt in `SnapshotDatabase`, one `SecureRandom`.
- Decisions (small, no ADR; for the coordinating session): (1) Sonar findings reviewed as false positives or by design are excluded per rule and file in the root `pom.xml`, each with its reason (17 entries; `strategy.md` 13.3); the Boot 3 starter is left out of duplicate detection only (ADR 0008 copy). (2) The npm audit gate uses `--omit=dev`: the full audit fails on `main` with 10 high and 2 critical advisories in development tools (Vitest 3.2.7, Lighthouse 12.8.2, Puppeteer 24.43.1), fixed only in new major versions; the full audit runs as a reported, non-blocking step. (3) The licence check names the own reactor modules in a properties file because the plugin ignores group filters for reactor modules.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`): `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS, 986 unit and 1346 integration test cases, 0 failures, JaCoCo 94.4% of lines, 0 Checkstyle, 0 SpotBugs findings (the excluded method needs cgroup limits that nested Docker hides, as in B2). Sonar gate on the clean branch OK: coverage 90.1% (lines 93.2%, branches 83.7%), duplication 0.3%, 0 bugs, 0 vulnerabilities; on unchanged `main` ERROR (34 bugs, 13 vulnerabilities, 3.4% duplication). Broken states (reverted, not committed): Sonar ERROR on all four conditions; licence report exit 1 on `ojdbc11` (Oracle FUTC); `npm audit --omit=dev` exit 1 on `lodash@4.17.20`; Trivy exit 1 on the images before the pin; Checkstyle and a failing test exit 1 in `qopt-verdict`. Licence report: 404 third-party artifacts, all open source. Trivy: 5 images pass. actionlint 1.7.12 and shellcheck clean.
- Not checked: Dependency-Check (the proxy of this container refuses `services.nvd.nist.gov` and `www.cisa.gov`; no key, no cached data; the plugin fails with "No documents exist", so the job fails closed); any job on GitHub (billing); `scan-images.sh` building through `build-images.sh` here (the proxy needs a two-word `MAVEN_OPTS`, which `DOCKER_BUILD_ARGS` cannot carry; the images were built with the same `docker build` commands and scanned by the script).
- Files: `.github/workflows/ci.yml`, `.github/dependabot.yml`, `pom.xml`, `config/dependency-check/suppressions.xml`, `config/license/own-modules.properties`, `scripts/ci/{sonar-gate.sh,scan-images.sh}`, `qopt-ingest/.../StatementFingerprints.java` and test, `qopt-worker/.../{Fingerprints,FilterPredicates,NPlusOneAdvisor,AnalysisRepository,VerificationRepository}.java` and two tests, `qopt-replay/.../SnapshotDatabase.java`, `qopt-platform/.../{SnapshotRepository,ErrorPageRenderer}.java`, `docs/testing/{README.md,strategy.md}`, `PLAN.md`, `LOG.md`.
- Next: owner adds the repository secret `NVD_API_KEY`; first CI run records the Dependency-Check result; B16 makes the deploy job need `sonar`, `dependency-scan` and `image-scan`; B11 removes the S2254 exclusion with `qopt-platform`; a separate change upgrades Vitest, Lighthouse and Puppeteer so that the full npm audit can block.
- Open questions: accept the npm audit scope (`--omit=dev`) until the tool upgrade? The Sonar thresholds and the accepted findings are proposals for review.
## 2026-11-25 - coding role (back-end step B10: verifications and analyses)
- Done: step B10 of `docs/backend/implementation-plan.md` in `qopt-api` on branch `feat/b10-verifications` (from `main` at 55d4612). Operations `getVerificationOptions`, `startVerification`, `listVerifications`, `getVerification`, `cancelVerification` (`PATCH /verifications/{id}` with `CANCELLED`), `getVerificationResult`, `startAnalysis` (202, publishes `AnalysisRequested`) and `getLatestAnalysis`; contract diff clean for their paths (10 of 26 operations implemented now). Logic ported by reading the platform's `JdbcVerificationService` and `VerificationController` and the worker's `VerificationRepository.request` and `summary`; no platform code changed. Start: one transaction checks the suggestion (404), a copy (`NO_SNAPSHOT`), copy and workload of the suggestion (422 `FORMAT`), recorded requests in the period (`NO_WORKLOAD`), inserts QUEUED (warm-up 3, random seeds, requesting user) and publishes `VerificationRequested` after the commit; the unique index `verification_run_one_active_uq` gives 409 `VERIFICATION_RUNNING` with `runningVerificationId` (read in a second transaction). Cancel: compare-and-set `UPDATE ... SET status = 'CANCELLED' WHERE status = 'QUEUED'` (only the `UPDATE (status)` right of V14), own job or any job for TECH_LEAD, else 403; 409 `VERIFICATION_NOT_CANCELLABLE`. Kafka (`config/KafkaConfig`, `messaging/EventPublisher`, `EventCodec`): JSON without type headers, key = project, observation on (trace context in `traceparent`), failed publishes counted in `qopt_events_publish_failures_total`; listeners for `VerificationCompleted` and `AnalysisCompleted` evict the Redis caches `recordedRequests` and `latestAnalysis` (`config/CacheConfig`, prefix `qopt:api:`); unreadable events go to `<topic>.DLT`. New read-only entities `VerificationMeasurementEntity`, `AnalysisRunEntity` (architecture section 5 updated). `config/ContractSchemas` and `ContractExamples` give the generated document the contract's shape (shared enums and `Problem`, nullable enum references as `oneOf`, `Suggestion` as `allOf`, path parameters on the path item, no `int32`/`double` formats, shared responses and examples).
- Decisions (implementation level, no ADR): workload ID `<endpoint>|24h|7d|30d`, only checked, not stored (no column), so `VerificationResult.workload` is empty; `step` is 4 for DONE and null otherwise, `run` and `secondsLeft` null (the worker records no progress); problem title = type + endpoint ("Full table scan in GET /owners"); `listVerifications` of an unknown project is an empty page (the contract has no 404 there); `PATCH` with another status is 422 `FORMAT` on `status`.
- Tests: Kafka 4.1.1 Testcontainer added to the IT JVM (`EventBroker`), `PlatformFixtures` (rows as `app_admin`), `KafkaRecords`. `VerificationApiIT` (19): options with counts and masked names, start with DB row, audit actor and Kafka record whose `traceparent` carries the trace ID of the HTTP response header, 409 with running ID and no event, NO_SNAPSHOT/NO_WORKLOAD/field errors, start role matrix, CSRF, status/queue position, paging and statement counts (same maximum for 1 and 6 rows), cancel own/other/tech lead/admin/DBA, 409 after claim, body checks, result after the worker's writes (claim, measurements, verdict trigger -> DONE, VERIFIED) and cache eviction by a `VerificationCompleted` record, unreadable record to the DLT. `AnalysisApiIT` (7): 202 with trace ID in the record, role matrix, 404s, latest run cached, served without statements, evicted by `AnalysisCompleted`. Unit tests for rules, workloads, plans, mappers, codec, publisher failures, customizers, topics, cache error handler.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, Maven 3.9.11 because the wrapper could not download 3.9.16, commit 9b9255d): `mvn -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 12 min 1 s; 2568 test cases from the Maven summaries, 0 failures, 0 errors; coverage gate met in all 12 modules with a gate (`qopt-api` 97.4% of lines from `mvn verify -pl qopt-api`, gate 80%); 0 Checkstyle, 0 SpotBugs findings. Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps` (nested-Docker cgroup limits).
- Not checked: CI on GitHub; the real worker completing a job against this API in one test (the IT performs the worker's writes and publishes its completion event; the cross-service IT is B11's); a deployed stack (B13).
- Files: `qopt-api/{pom.xml,README.md}`, `qopt-api/src/main/resources/application.yml`, `qopt-api/src/main/java/**/{verification,analysis,messaging}/**`, `config/{KafkaConfig,KafkaTopicsProperties,CacheConfig,CacheProperties,ContractSchemas,ContractExamples}.java`, `ApiResponseTexts.java`, tests under `qopt-api/src/test/**` (`AbstractApiIT` and `EntityMappingIT` edited additively), `.env.example`, `docs/backend/architecture.md`, `PLAN.md`, `LOG.md`.
- Next (merge notes for B8/B9, running in parallel): B8 can reuse `EventPublisher` for `ProjectKeyRotated` and add its caches to `CacheConfig` (only one `CachingConfigurer` may exist); B9's `Suggestion`/`SuggestionSummary` schemas are kept by `ContractSchemas` when present, and its problem title rule should match `VerificationRules.problemTitle` or replace it; `ContractSchemas` (shared `Problem`, path-parameter and `int32` handling) is likely needed by B8/B9 too.
- Open questions: (1) store the workload period with the job (needs a migration) so the result can show it? (2) should the worker record progress (step, run) so SCR-08 can show it?
## 2026-11-25 - coding role (back-end step B9: problems and suggestions)
- Done: step B9 of `docs/backend/implementation-plan.md` in `qopt-api` on branch `feat/b9-problems-suggestions` (from `main` at 55d4612): operations `listProblems`, `getProblem`, `listSuggestions`, `getSuggestion`, `decide` in the feature packages `problem/` and `suggestion/`, following the `role/` template of B6 and `@Allowed` of B7 (`VIEW` for reads, `DECIDE` for decisions). Logic ported by reading `qopt-platform` (`ProblemBrowser`, `Labels`, `JdbcVerificationService.decide`); no platform code changed.
- Lists: JPQL on the view entities `ProblemListView` and `RecommendationOverviewView` with the new evidence entities `NPlusOneEvidenceEntity`, `FullScanEvidenceEntity` joined by key; filters, search (LIKE wildcards escaped), sort and page/size as in the contract; page query plus count. Details: one query per fetch plan (problem row with evidence; suggestion rows with their kind tables through the JOINED inheritance), the sample request of an N+1 problem as one native query, the latest finished verdicts and the status histories (masked names from `v_user_account_masked`) as one query each for all shown suggestions.
- `decide`: `PESSIMISTIC_WRITE` on the new `RecommendationStatusEntity` (root table only), compare `expectedStatus`, `set_config('qopt.status_reason', ..., true)`, change the status, flush; the trigger checks the transition and writes the history. 409 `DECISION_CONFLICT` with `currentStatus`, `decidedBy`, `decidedAt` for a stale status, a no-op decision and a transition the trigger refuses (SQLSTATE 23514); 422 for REJECT without a reason of 10 characters (`REQUIRED`/`TOO_SHORT`, `TOO_LONG` above 500) and for ACCEPT without the verdict IMPROVES. Found while testing: locking the JOINED entity makes Hibernate lock the kind table too (`... from index_recommendation ... for no key update`), which needs an `UPDATE` grant `svc_api` does not have; `Locking.Scope.ROOT_ONLY` did not change that, hence the root-table entity.
- Contract document: `config/ContractSchemas` adds the shared schemas (`ProblemType`, `ProblemStatus`, `Period`, `SuggestionKind`, `SuggestionStatus`, `Verdict`, `Problem` from `ErrorCode`/`FieldErrorCode`) and the error responses (`Unauthorized`, `Forbidden`, `NotFound`, `ValidationFailed` with its example); `config/ContractShape` writes the contract's notation (path parameters on the path item, `allOf` for `ProblemDetail` and `Suggestion`, `oneOf` with `type: 'null'`, no `minLength: 0`); `ApiDocs` holds the names. Each adds a component only if absent. Observed: openapi-diff treats `int32` against no format as a type change, and compares an example from a referenced response (a map) unequal to an inline one (a JSON node), hence the response references.
- Shared files, additive: `ArchitectureTest` allows `com.fasterxml.jackson.annotation` in `web` (`@JsonInclude` for optional members that the contract does not allow as null); `EntityMappingIT` lists the three new entities.
- Tests: `ProblemsApiIT`, `SuggestionsApiIT`, `DecisionConcurrencyIT` on their own fixture projects (`testsupport/ProblemFixtures`), unit tests for texts, query building, decision rules, change rendering and `ContractShape`. Concurrency: the test holds the row lock, sends two decisions, waits until both wait in `pg_locks`, releases; result one 200 and one 409, one new history row. Statement counts equal for 1 and 50 rows: problem list 4, problem detail 7, suggestion list 4 (also with the verdict filter), suggestion detail 5, each including the `set_config` of the current user.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, commit ae7be10): `./mvnw -B -ntp verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 10 min 50 s; 2593 test cases from the Maven summaries, 0 failures, 0 errors; coverage gate met in all 12 modules with a gate; 0 Checkstyle violations; SpotBugs passed. `qopt-api` line coverage 98.0% (1436 of 1465 lines, JaCoCo report of `./mvnw -B -ntp -pl qopt-api verify`), `OpenApiContractIT`: "No differences" for the implemented paths. Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps` (cgroup limits not visible in nested Docker).
- Not checked: CI on GitHub; the SPA against the real API (B12).
- Files: `qopt-api/src/main/java/**/{problem,suggestion}/**`, `ApiDocs.java`, `config/{ContractSchemas,ContractShape}.java`, tests under `qopt-api/src/test/java/**/{problem,suggestion,config,testsupport}/**`, `architecture/ArchitectureTest.java`, `persistence/EntityMappingIT.java`, `qopt-api/README.md`, `PLAN.md`, `LOG.md`.
- Next: B8 and B10 can reference the shared error responses through `ApiDocs` and add their composites to `ContractShape.COMPOSITES`; if they added their own `Problem` schema or error responses, keep one definition when merging. B12 shows `problemTitle`, `change` and `diff` as built here.
- Open questions: (1) a decision the database refuses is answered 409 `DECISION_CONFLICT` (the contract's only 409 code of `decide`); a separate code would need a contract change. (2) `noSuggestionReason` and `FullScanEvidence.plan` are not stored by the worker; the API sends null and leaves `plan` out. (3) `expectedEffect` is filled only for rewrites (their explanation); the N+1 estimate of the mock ("21 -> 8 queries") is not computed.

## 2026-11-25 - coding role (step B9 rebased onto B10)
- Done: `feat/b9-problems-suggestions` rebased onto `main` at feda16a (B10 merged) on request of the coordinating session; the two `ContractSchemas` (B9 and B10, both added in parallel) merged into one customizer per concern: `ContractSchemas` adds the shared component schemas only (B10's four enums and `Problem`, plus `ProblemType`, `ProblemStatus`, `Period`); `ContractShape` does every notation rewrite once (B10's path parameters on the path item, `Nullable<Name>` references and removal of `int32`/`double`, B9's removal of `minLength: 0` and generic `allOf` for `ProblemDetail` and `Suggestion`; the verification result's `VerificationResultSuggestion` now always points to the suggestion feature's `Suggestion`, so B10's fallback composition was removed); `ContractExamples` (B10) sets the examples, now also those of `decide`, and the shared error responses. B9's `ApiDocs`, its own error-response components, the `NullRef`/`VerdictRef` stand-ins, the `@ExampleObject` annotations and the `BigInteger`/`format = ""` workarounds were removed; B9's controllers use `ApiResponseTexts` like B10. One `PageInfo` record (moved from `verification/web/dto` to the root package) serves problems, suggestions and verifications. Tests of both kept: `ContractCustomizersTest` and `ContractShapeTest` call the class that now owns each transformation; B10's fallback-composition test became "the result suggestion is the Suggestion of the suggestion feature" plus a test that nothing changes without it.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1): `./mvnw -B -ntp -o -pl qopt-api verify` BUILD SUCCESS, 191 unit and 201 integration tests, 0 failures, coverage gate met (98.1% of lines, 1981 of 2020), 0 Checkstyle violations, SpotBugs passed; `OpenApiContractIT` "No differences" for all implemented paths (B6, B7, B9, B10). Whole-repository result in the pull request.
- Open question: the verification result builds the problem title with `VerificationRules.problemTitle` ("Full table scan in GET /owners"), the suggestion pages with `ProblemTexts.title` ("Full scan of owners"); the same suggestion shows two titles. Proposal: the verification feature calls `ProblemTexts` (needs the problem's query text and scanned table in its query); not changed here because it is B10's code and tests.
- Files: `qopt-api/src/main/java/**/config/{ContractSchemas,ContractShape,ContractExamples}.java`, `PageInfo.java` (moved), `problem/web/**`, `suggestion/web/**`, `verification/web/{VerificationMapper.java,dto/VerificationList.java}` (import only), `config/{ContractCustomizersTest,ContractShapeTest}.java`, `qopt-api/README.md`, `LOG.md`.

## 2026-11-25 - coding role (back-end step B8: projects, connection, keys, database copies, users, roles)
- Done: step B8 of `docs/backend/implementation-plan.md` in `qopt-api` on branch `feat/b8-projects-users` (from `main` at 55d4612), following the `role` template of B6 and the security of B7. Operations: `listProjects`, `registerProject`, `getProject`, `getConnection`, `createAccessKey`, `listEndpoints`, `listSnapshots`, `addSnapshot`, `listUsers`, `addUser`, `deactivateUser` (`PATCH /users/{id}`); `listRoles` now cached in Redis (`roles`, prefix `qopt:api:`, TTL `QOPT_CACHE_ROLES_TTL`, Redis errors fall back to the database). Ported by reading `qopt-platform` (`ProjectService`, `ProjectTokens`, `SnapshotService`, `DumpHeader`, `UserAdminService`); platform code untouched. Feature packages `project`, `endpoint` (new read-only `EndpointEntity`), `snapshot`, `user`. Keys: 32 random bytes, base64url (43 characters, the shape `qopt-ingest` accepts), SHA-256 digest and 4-character hint stored, key shown once with `Cache-Control: no-store`; `createAccessKey` publishes `ProjectKeyRotated` after commit (`@TransactionalEventListener(AFTER_COMMIT)`, failures counted in `qopt_events_publish_failures_total{topic}`, no retry in the request). List figures and connection status: one native statement each. Snapshots: plain file name directly in `QOPT_SNAPSHOT_DIR`, custom-format header, server versions 9.2 to 18, SHA-256 and size read outside the transaction; codes `SNAPSHOT_EXISTS` (409), `SNAPSHOT_NOT_IN_FOLDER`, `SNAPSHOT_FORMAT`, `SNAPSHOT_VERSION` (422, as in the contract). Users: list from `v_user_account_masked` (others masked, own row in clear, docs/database/security.md section 5), active first then id, `page`/`size` envelope; `addUser` creates the Keycloak user (verified e-mail, temporary password) and then the platform account with roles in one service method, deleting the Keycloak user again if the insert fails; Keycloak 409 -> `EMAIL_TAKEN`, password-policy 400 -> 422 on `temporaryPassword`; deactivation disables account and Keycloak user in one transaction and ends the Redis sessions after commit (`OWN_ACCOUNT` for the own account); unknown members of the PATCH body -> 422 (`additionalProperties: false`). Audit rows carry the acting user (`CurrentUserJpaTransactionManager`). Shared, additive: `config/{KafkaConfig,EventPublishing,EventProperties,CacheConfig,CacheProperties,ProblemDocsConfig,ContractShapeConfig}`, `error/ProblemResponses`, `KeycloakAdminClient` (HTTP status on refusals), `ArchitectureTest` (Jackson annotations allowed in `web`), `EntityMappingIT`, `AbstractApiIT` (Kafka, snapshot folder), `application.yml`, `.env.example` (`QOPT_COLLECTOR_URL`, `QOPT_CACHE_ROLES_TTL`).
- Contract: 404 `NotFound` added to `listEndpoints`, `listSnapshots`, `addSnapshot` (unknown project); MSW handlers, `schema.gen.ts` and the mock contract test updated. `OpenApiContractIT`: no differences for the implemented paths.
- Tests: `ProjectsApiIT`, `EndpointsApiIT`, `SnapshotsApiIT`, `UsersApiIT` (Keycloak Testcontainer), `ProjectAndUserRoleMatrixIT` (11 operations x 4 roles + guest), `RolesApiIT` (cache: 1 statement on a miss, 0 on a hit), statement counts equal for 1 and 50 rows on every list; unit tests for keys, service logic, compensation, event publishing, dump checks, contract shape.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, commit a7dbe39): `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 10:44 min; 2702 test cases from the Maven summaries, 0 failures, 0 errors; coverage gate met in every module with a gate (`qopt-api` 97.7% of lines from `target/site/jacoco/jacoco.csv`, gate 80%); 0 SpotBugs findings, no Checkstyle violations. Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps` (nested-Docker cgroup limits). `qopt-web`: format, lint, typecheck, `api:check`, Vitest 451/451, `build:demo` pass; `test:e2e` 209 passed, 32 failed, all of them screenshot comparisons in `e2e/adaptive/visual.spec.ts` (2-9% of pixels differ), run with the container's headless shell build 1243 linked in place of the pinned 1255; not checked with the pinned browser.
- Not checked: CI on GitHub; a running stack (B13).
- Next: B11 (all 26 contract operations are now implemented in `qopt-api`), B12.
- Open questions: (1) the contract says user e-mails are masked "for others than administrators", the masking rule of security.md masks them for administrators too; B8 follows security.md, the contract text should be aligned. (2) `getConnection` stays `RECEIVING` after a key replacement (statements of the old key count), as in the mock. (3) The settings shown with a key contain a placeholder for `qopt.app-packages`.
- Merged `main` at acb70f9 (B9, B10) into the branch on request of the coordinating session (merge instead of rebase; the coordinating session squashes). B8 now uses the shared infrastructure of B9/B10 and its own copies are removed: `messaging/EventPublisher.publishAfterCommit` for `ProjectKeyRotated` (instead of `EventPublishing`, `KeyRotationPublisher`, `AccessKeyReplaced`), `KafkaConfig` (topic `qopt.project.key-rotated` added to the produced topics), `CacheConfig`/`CacheProperties` (cache `roles` and `roles-ttl` added), `ContractSchemas`/`ContractShape`/`ContractExamples` with `ApiResponseTexts` (instead of `ProblemDocsConfig`, `ContractShapeConfig`, `ProblemResponses`; `ContractShape` also drops `maxLength: 2147483647`), the shared `PageInfo`, `EventBroker`. `OpenApiContractIT`: 26 of 26 operations implemented, no differences.
- Checked after the merge (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1, commit 6eeb3a3): `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 11:36 min; 2889 test cases from the Maven summaries, 0 failures, 0 errors; coverage gate met in every module with a gate (`qopt-api` 98.1% of lines); 0 SpotBugs findings. Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps`. `qopt-web`: `api:check` and Vitest 451/451 pass on the merged tree; end-to-end tests not rerun.

## 2026-11-25 - coding role (back-end step B11: remove qopt-platform)
- Done: step B11 of `docs/backend/implementation-plan.md` on branch `feat/b11-remove-platform` (from `main` at 58d422d).
  - `qopt-platform` deleted (server pages, static assets, `web/*`, form sign-in, `AdminBootstrap`, `HomeController`, its API and services); root and coverage POMs, licence list, CI paths of the module (`ci.yml`: Playwright cache keyed on its POM, contract artifact path, PIT module list), README, `.env.example` and the compose files follow.
  - Tests still worth keeping moved into the services: `DatabaseRulesIT` (`qopt-migrate`: rules, procedure, views, masking), `IngestTransactionsIT` (`qopt-ingest`: a refused batch stores nothing, parallel batches create no duplicate shared rows), `AnalysisMigrationIT`, `WorkloadMigrationIT` and two tests in `PetClinicAnalysisIT` (`qopt-worker`: migrated data give the same analysis, a failed run stores nothing, an N+1 fix without parent table), the verdict history row in `VerificationIT`, the relative snapshot folder in `DumpFileTest`, and a check that `qopt-api` and `qopt-ingest` connect as their own role without superuser rights. Tests of the deleted pages, form sign-in and the platform's own API are not moved.
  - Role `qopt_app` removed: migration `V18__retire_platform_role.sql` revokes every right of `app_write` (also default privileges and `TEMPORARY`); `01_roles.sql` and the bootstrap script no longer create `qopt_app`. A migration cannot drop a role (`app_admin` has no `CREATEROLE`): on an existing server the DBA runs `DROP ROLE qopt_app` once, and V18 warns while it exists. `app_write` stays as an empty group because V4_1 to V12 grant to it. Reference DDL, `run_all.sh`, `security.md`, `design.md` and `DatabasePrivilegesIT` follow; V18 adds no object, so the data dictionary is unchanged. `90_check_constraints.sql` now runs as the owner with 24 cases; its four privilege cases are checked for every service role in `DatabasePrivilegesIT`.
  - Duplicated code: one `StatementFingerprint` in `qopt-service-commons` used by ingest and the worker (ADR 0029, amends ADR 0017 and 0028); the regression test for an IN list of 50,000 placeholders and the property tests are kept; `V7_1FingerprintTest` moved to `qopt-migrate` and compares the frozen V7_1 copy with the shared class; `IngestFingerprintTest` dropped because there is nothing left to compare. The verification feature uses `ProblemTexts.title` and `ProblemTexts.isReadQuery` (a problem now has the same title on all screens, e.g. "Full scan of owners" instead of "Full table scan in GET /owners").
  - `OpenApiContractIT` compares the whole contract and allows no difference; JaCoCo gate 0.80 in the parent POM (module overrides removed); Sonar exclusions for deleted files removed (S2254 `WebAuthenticationEntryPoint`, S2077 `ProblemBrowser`; strategy section 13.3). `scripts/testing/load/run.sh` stops with a message until B17, because its system under test was the platform jar.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, tree of commit 1fd9620): `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 10:45 min; 2406 test cases from the Maven summaries, 0 failures, 0 errors; "All coverage checks have been met" in all 11 modules with a gate (JaCoCo lines: api 98.1%, ingest 97.4%, worker 96.4%, migrate 96.7%, service-commons 90.4%, replay 89.4%, collector-core 91.0%, protocol 95.3%, verdict 100%, both starters 80.3%); `qopt-api/target/contract/openapi-diff.md`: "No differences". Excluded: only `ReplayIT#indexVariantPrefixLikeWithTextPatternOps` (cgroup limits not visible in nested Docker). `docs/database/run_all.sh` on a throwaway `postgres:18.0`: ALL CHECKS PASSED. `grep -ri "thymeleaf|htmx"` outside Markdown: no match; Markdown matches are LOG, PLAN, ADRs, the plan text and the front-end docs that record the replacement.
- Not checked: CI on GitHub; a running stack.
- Not changed (coordinated with B12, which edits `ci.yml` in parallel): the header comment of `ci.yml` (still says 70 percent, accessibility check, platform analysis) and the unused `QOPT_DB_APP_PASSWORD` in the `database-scripts` job (harmless: `run_all.sh` no longer reads it).
- Next: B12; B15 follow-up (CI header comment); B17 replaces the load test.
- Open questions: (1) drop `qopt_app` on any server created before B11 (only local volumes are known). (2) `qopt-worker/.jqwik-database` is tracked in Git; it should be removed and jqwik pointed at `target/` as in the other modules.
## 2026-11-25 - coding role (back-end step B12: SPA on the real API, system test)
- Done: step B12 of `docs/backend/implementation-plan.md` (ADR 0011, 0019, 0025) on branch `feat/b12-spa-real-api`, rebased onto `main` at 58d422d (B9, B10), then `main` at b142f2a (B8, B11) merged in (force-push not available; the coordinating session squashes). (1) Known gap of B13b fixed in `qopt-api`: no OpenID discovery any more (`security/IdentityProviderConfig`, `OidcProperties`, `qopt.security.oidc.*`); authorization and end-session endpoints on the browser issuer `QOPT_OIDC_ISSUER_URI`, token, JWK set and user-info calls on `QOPT_KEYCLOAK_URL` + the issuer's path, ID and Bearer tokens checked against the browser issuer; empty `QOPT_KEYCLOAK_URL` = issuer address (production may use the public address for both). The Keycloak Testcontainer now runs with `KC_HOSTNAME` on the unresolvable host `keycloak.invalid` and `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true` (fixed host port); only the test `Browser` maps that host to localhost, so every sign-in IT shows that the service never calls the browser address. (2) `qopt-web`: real-API builds leave out `mockServiceWorker.js` (Vite plugin); `scripts/check-production-build.mjs` (`npm run check:production`, part of `npm run verify` and of the image build) fails when MSW, its code or the demo session is in `dist/`; `npm run dev:stack` (`.env.stack`) proxies `/api`, `/oauth2`, `/login/oauth2`, `/logout` to the stack and keeps the Host header. (3) System test `qopt-web/e2e/system/` (Playwright, own config, ignored by `npm run test:e2e`) started by `scripts/system/system-test.sh`: fresh secrets, a `pg_dump -Fc` copy from the PetClinic bench data of qopt-worker's tests (20,000 owners) in the snapshot folder, compose up under its own project name and ports, six serial steps: first administrator signs in on Keycloak's page and replaces the temporary password; sign-out form with `_csrf` ends both sessions; administrator registers the project on SCR-03 and adds an engineer (DEVELOPER, TECH_LEAD, DBA) through the API; engineer signs in (temporary password), registers the copy, PetClinic-shaped batches (the statements of `PetClinicAnalysisIT`) go to the real ingest endpoint with the project key; Projects and Problems show 3 problems (N+1 on visits with 17 repeats in `OwnerController.processFindForm()`, 2 full scans); a verification of the owner count statement started on SCR-07 reaches DONE and SCR-09 shows the result. (4) CI job `system` appended to `ci.yml` (build images, run the script, report, traces and service logs on failure).
- Defect found by the system test and fixed: `qopt-worker` declared `testcontainers-postgresql` with test scope, which overrode the compile scope it has in `qopt-replay`; the worker image had no Testcontainers jars and the first analysis with a copy died with `NoClassDefFoundError: org/testcontainers/postgresql/PostgreSQLContainer`, which also stopped the batch listener container. Now compile scope (dependency tree: `testcontainers-postgresql`, `-jdbc`, `-database-commons`, `testcontainers` compile).
- Decisions (small, no ADR): (1) the dev server's redirect address is not added to the realm; `docs/frontend/README.md` says to start the stack with `QOPT_PUBLIC_URL=http://localhost:5173` (or add the address in the admin console), so the realm file and `check-realm.sh` stay unchanged. (2) The system test verifies the count statement, not the list statement: the spike data give the list statement two parameter shapes for one placeholder (the masked ESCAPE literal), which the worker refuses (REFUSED, seen on the first run). (3) The scenario uses a second account because the administrator may neither register copies (DBA) nor start verifications.
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`, Node 22.23.5): system test on images built from the rebased branch (qopt-worker rebuilt with the scope fix) `QOPT_IMAGE_TAG=b12b QOPT_CHROMIUM_PATH=/opt/pw-browsers/chromium-1243/chrome-linux64/chrome scripts/system/system-test.sh`: 6 passed in 32.0 s (script 08:33:16-08:35:18 UTC, teardown included); verification DONE, 10 repetitions, 26 measurement rows, 13.4 s from start to finish (an earlier run). Dev proxy: `npm run dev:stack` against the stack, sign-in through Keycloak, `GET /api/v1/session` 200, sign-out back to `/sign-in`, session 204 (realm client given the 5173 addresses by `kcadm` for the check). Security ITs with the split addresses: 43 passed (`BrowserSignInIT`, `BearerTokenIT`, `SignInRefusalIT`, `KeycloakAdminClientIT`, `AdminBootstrapIT`, `SecurityIT`). `npm run verify` steps: format, lint, types, contract types, 451 unit tests, `check:production` ("no mock API in the build"), demo build: pass; e2e with the preinstalled Chromium 1243 (the project pins Playwright 1.65.1, whose browser download is not in this container): 208 passed, 32 visual snapshots differ, and they differ identically on unchanged `main` with the same browser (font rendering of another Chromium build); the zoom test failed once under the parallel Maven run and passed 60 of 60 afterwards on the branch and on `main`. actionlint 1.7.7 clean on `ci.yml`, shellcheck 0.10.0 clean on `scripts/system/system-test.sh`. After merging `main` at b142f2a (B8, B11) as 05e8f12: `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 10 min 12 s, 2419 test cases from the Maven summaries, 0 failures, coverage gate (80%) met in all 11 modules with a gate, 0 Checkstyle, 0 SpotBugs; excluded only that method (nested-Docker cgroup limits). System test on images built from 05e8f12 (`QOPT_IMAGE_TAG=b12c`): 6 passed in 34.9 s, script 09:28:01-09:30:07 UTC. `npm run verify` steps on the merged tree as above (451 unit tests, no mock in the build), e2e project `chromium` 31 passed.
- Found, not fixed (pre-existing, for the coordinating session): `VerificationApiIT.optionsListWorkloadsWithRecordedRequestsAndTheProjectsCopies` failed once in a full `clean verify` (cache entry `recordedRequests` absent right after the call) and passed alone and in the resumed build; likely a completion event from another test class evicting the Redis cache in between. An `Error` thrown in a worker listener stops the listener container for good (no restart), so one bad analysis stops all later batch-triggered analyses until the worker restarts.
- Not checked: CI on GitHub (job `system` has not run there); the visual snapshots with Playwright's own Chromium; production deployment with an empty `QOPT_KEYCLOAK_URL` (covered by a unit test only).
- Files: `qopt-api/src/main/java/.../security/{IdentityProviderConfig,OidcProperties,SecurityProperties}.java`, `qopt-api/src/main/resources/application.yml`, `qopt-api/src/test/**` (testsupport `IdentityProvider`, `Browser`, `TestSecrets`, `AbstractApiIT`; `BrowserSignInIT`, new unit tests), `qopt-api/README.md`, `qopt-worker/pom.xml`, `qopt-web/{.env.stack,Dockerfile,package.json,vite.config.ts,playwright.config.ts,scripts/check-production-build.mjs,e2e/system/**}`, `scripts/system/system-test.sh`, `.github/workflows/ci.yml`, `docker-compose.yml`, `deploy/compose.prod.yml`, `.env.example`, `docs/backend/{keycloak,deployment}.md`, `docs/frontend/README.md`, `docs/run-locally.md`, `docs/testing/README.md`, `PLAN.md`, `LOG.md`.
- Next: first run of job `system` on GitHub; B11 (remove `qopt-platform`); B16 can use `scripts/system/system-test.sh` as the pre-deployment check.
- Open questions: (1) add the dev server's redirect address to the realm (second placeholder) instead of the `QOPT_PUBLIC_URL` note? (2) Should the collector send one parameter shape per real placeholder for `like ? escape '\'` (the spike data and the worker disagree), so that the list statement can be verified too?

## 2026-11-25 - architecture role (coordination of the back-end waves, continued)
- Done: reviewed, verified and merged B5 (#165), B7 (#167), B13 stack (#170), B14 code (#169), B15 (#171), B16 (#168), B10 (#172), B9 (#173), B8 (#174), B11 (#188), B12 (#191), Dependabot scope (#186), criterion status (#189). Branches that could not be rebased by their sessions were squashed onto `main` (one commit per step, owner as author). With B8-B10 all 26 operations of `docs/api/openapi.yaml` run against the database; with B11 `qopt-platform` is gone and the line coverage gate is 80% in every module.
- Fixes made during review: worker connects as `qopt_worker` (advisory lock instead of `FOR UPDATE` on `project`; endpoint statistics refreshed through `refresh_endpoint_daily_stats()`; tests read the API's views as the owner); platform tests adapted after B4 and B5; compose files use the variable names of `qopt-api`; `deployment.md` runbook renumbered to section 11; ADR 0024 and 0025 amended (smoke check on `/` and `/api/v1/session`, deploy gated by `workflow_run`); flaky SPA search test waits for the filtered list.
- Decisions under the owner's delegation (owner reviews): ADR 0028 (frozen fingerprint in `V7_1`), ADR 0029 (fingerprint in the shared contract), error codes `MALFORMED_REQUEST`, `METHOD_NOT_ALLOWED`, `NOT_ACCEPTABLE`, `UNSUPPORTED_MEDIA_TYPE` (#166), blocking `npm audit` on production dependencies only, Dependabot without major versions, one problem title in every feature.
- Checked: each merge with `./mvnw verify` on JDK 25 and Docker in the coordinating container (full or per module, as stated in each pull request), except #191 whose Java run was cut off when the container's Docker daemon reached its time limit (the producing session's full run is the evidence); `npm` checks for the contract and SPA changes.
- Not checked: any job on GitHub (Actions billing); a deployment (Coolify, domain, secrets); Dependency-Check with a real NVD key.
- Next: B17 load test; worker listener resilience and the ESCAPE parameter shape; owner tasks in `docs/backend/deployment.md` section 11.1; the 11 open Dependabot pull requests (#175-#185, not merged; #182 and #184 should be closed).
- Open questions: none beyond the owner tasks.

## 2026-11-25 - coding role (B12 follow-up: worker listener resilience, ESCAPE parameter shape)
- Done (branch `fix/worker-listener-resilience`, `main` at 3fe3b99 merged in): the two defects of the B12 entry ("Found, not fixed", open question 2).
  (1) Listener resilience (ADR 0030, amends ADR 0018 and 0012). Cause: Spring Kafka's `DefaultErrorHandler` handles exceptions only; an `Error` that reaches the container stops it for good (`ListenerContainerErrorTest.anErrorThatReachesTheContainerStopsIt` shows it on a real container with a mock consumer). Rule `FatalErrors`: fatal = every `VirtualMachineError` except `StackOverflowError` (`OutOfMemoryError`, `InternalError`, `UnknownError`); every other `Error` is contained. `VerificationWorker` ends the job FAILED with `<ErrorClass>: <message>`; for a fatal error it ends the job too and throws on. Each handler of `WorkerListeners` contains a non-fatal `Error`: logged at ERROR with topic, partition, offset and key, counted in `qopt_worker_listener_errors_total{listener}` (registered with 0 at start-up), rethrown as `ListenerErrorException`, which the error handler does not retry and publishes to `<topic>.DLT`; the container goes on. Out-of-memory ends the process through the image's existing `-XX:+ExitOnOutOfMemoryError`.
  (2) ESCAPE parameter shape. Cause: the collector's `SqlNormalizer`, not ingest or the worker. Hibernate's `like ? escape '\' fetch first ? rows only` contains `\'`, which the normalizer treated as ambiguous and masked from the quote to the end, so `escape '\' fetch first ? rows only` became one `?`: two SQL placeholders for two JDBC parameters, but the second `?` was the escape literal, and the replay (which restores `escape ?` as `'\'`) saw 1 placeholder for 2 shapes and refused. Fix (Java 17, no protocol change): the normalizer lexes the text in both readings of `\'` and uses the standard reading (PostgreSQL's default `standard_conforming_strings=on`) when it is the only one that terminates every literal; otherwise it still fails closed. Now `like ? escape ? fetch first ? rows only`. Stored rows keep their old SQL and fingerprint and stay REFUSED with the "placeholders but parameter shapes" reason; new data from an updated collector gets a new statement fingerprint.
- Tests: `FatalErrorsTest`; `VerificationWorkerTest` (NoClassDefFoundError and StackOverflowError end FAILED and the next job runs; OutOfMemoryError ends the job and is thrown on); `MessagingUnitTest` (all three listeners, fatal errors not contained); `ListenerContainerErrorTest` (real `KafkaMessageListenerContainer` with the worker's error handler on a `MockConsumer`: records 1 and 2 throw, record 3 is handled, 2 records on the DLT, container running); `ListenerErrorIT` (Testcontainers Kafka: a verification whose replay throws `NoClassDefFoundError` ends FAILED and the next one is DONE; an automatic analysis throwing `StackOverflowError` is counted, its record is on `qopt.ingest.batch-received.DLT`, the next project is analysed; all listener containers running). PetClinic owner list regressions: `SqlNormalizerTest`, `CollectorTest.petClinicOwnerListKeepsOnePlaceholderPerParameter` (through the proxy: SQL `... like ? escape ? fetch first ? rows only`, shapes `1:VARCHAR`, `2:INTEGER`), `ParameterSynthesizerPlanTest.petClinicOwnerListHasOneShapePerRealPlaceholder`, `PetClinicAnalysisIT.ownerListAsTheCollectorNowSendsItIsPlannedWithItsPageSize` (generic plan on PostgreSQL 18: Limit over a Seq Scan of owners).
- Checked (2026-11-25, this container, Docker 29.9.3, Temurin 25.0.5.1 copied from `eclipse-temurin:25-jdk`): `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 9 min 41 s, 2444 test cases from the Maven summaries, 0 failures, 0 errors, coverage gate (80%) met in all 11 modules with a gate, 0 Checkstyle, 0 SpotBugs; excluded only that method (nested-Docker cgroup limits).
- Not checked: the system test (`scripts/system/system-test.sh`) with rebuilt images; CI on GitHub.
- Decisions: ADR 0030 (error rule). The collector change needs no ADR (ADR 0004 only requires that literals are masked; the fail-closed detail lives in `qopt-collector-core/README.md`, updated).
- Files: `qopt-worker/src/main/java/.../{FatalErrors,messaging/WorkerListeners,messaging/ListenerErrorException,messaging/KafkaConfig,verification/VerificationWorker}.java`, worker tests above, `qopt-collector-core/src/main/java/.../SqlNormalizer.java` and tests, `qopt-replay/src/test/.../ParameterSynthesizerPlanTest.java`, `docs/decisions/0030-errors-in-worker-jobs.md`, `docs/backend/{architecture,observability}.md`, `qopt-worker/README.md`, `qopt-collector-core/README.md`, `qopt-replay/README.md`, `PLAN.md`, `LOG.md`.
- Next: rerun the system test with rebuilt images; the system test can stay on the count statement.
- Open questions: (1) The owner list is now refused for its page size (`$2 is a FETCH FIRST value ... supply a fixed value`): the collector records shapes, not values, so the worker has no page size. Should the worker use a configured page size (a proposal, with an ADR, because the limit changes the measured effect), or keep refusing? (2) Alert on `qopt_worker_listener_errors_total`, and a health indicator for stopped listener containers?
## 2026-11-25 - coding role (back-end step B17: load and stress test; flaky VerificationApiIT)
- Done: step B17 of `docs/backend/implementation-plan.md` (ADR 0020, 0023) on branch `feat/b17-load-test`, against the local compose stack (no production deployment exists). `scripts/testing/load/`: k6 scripts `api-reads.js` (problems, suggestions, verifications of a seeded project with a client-credentials token of `qopt-scripts`), `ingest.js` (the PetClinic batches of the system test through the proxy with a key created through SQL), `seed.js`, `lib.js`, `profiles.js` (load: 20 users for 120 s; stress: +20 users every 20 s up to 400, abort on guard), `run.sh` (fresh stack, seed through SQL and API incl. one verification to DONE, phases, `docker stats`, restarts, out-of-memory events, Prometheus targets, Grafana screenshots), `analyze-stress.py` (break point per 20-s window), `summarize.py`, `grafana-screenshot.cjs`. `QOPT_VIRTUAL_THREADS` (default true) in qopt-api and qopt-ingest, set by compose from `QOPT_API_VIRTUAL_THREADS` / `QOPT_INGEST_VIRTUAL_THREADS`; compose passes `QOPT_SCRIPTS_ACCOUNT_EMAIL` to qopt-api (both files) and `POSTGRES_EXPORTER_PASSWORD` to PostgreSQL (local file), so that `qopt_monitor` exists with the observability stack. Results: `docs/testing/load/README.md` section 1 and `docs/testing/load/results/`.
- Found by the load test and changed: (1) qopt-api was killed by the kernel at its 512 MB limit three times in 2.5 min at 20 users (heap 75 %, metaspace about 162 MiB for about 29,500 classes, non-heap and native about 300 MiB or more); heap 50 % alone still killed. Now heap 50 % of the limit for all Java images (`docker/java-service.Dockerfile`), qopt-api 768 MB in both compose files. (2) The local Traefik was killed at 64 MB at 100 users: now 256 MB (local file only). Exploratory runs kept in `results/exploratory/`.
- Measured (2026-11-25, this container: 4 vCPU Xeon 2.30 GHz, 15 GiB, Docker 29.9.3; images `ec68149`, scripts `d65d461`; one run per mode, observability on): load profile reads 1,050 req/s p95 34 ms (VT on) / 1,009 req/s p95 38 ms (off), ingest 446 req/s p95 71 ms / 508 req/s p95 68 ms, 0 errors. Stress: VT on, reads p95 over 1 s at 380 users without errors, ingest broke at 320 users when the local Traefik was killed at 256 MB; VT off, qopt-api killed at 768 MB at 320 users (reads), qopt-ingest killed at 512 MB at 180 users (ingest). No claim beyond these runs (README 1.5, 1.6).
- Flaky test: `VerificationApiIT.optionsListWorkloadsWithRecordedRequestsAndTheProjectsCopies`. Cause: `VerificationEventsListener` cleared the whole `recordedRequests` cache on any `VerificationCompleted`; Kafka delivers at least once and the group `qopt-api` is rebalanced whenever Spring Framework 7 pauses or resumes a cached test context (LoggingIT and OpenApiContractIT have their own contexts in the same group; the logs show revocations and reassignments at every switch), so a redelivered or unrelated completion removed the entry of another test's suggestion. The trigger in the failing full run was not captured (no log kept); the mechanism is shown by the new test `aCompletionEventEvictsOnlyTheOptionsOfItsOwnSuggestion`, which failed with the old listener. Fix: the listener looks up the verification's suggestion (`VerificationRunRepository.findRecommendationId`) and evicts only that key. `VerificationApiIT` 10 times in a loop: 10 of 10 green (20 tests each).
- Checked: `./mvnw -B -ntp clean verify '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps' -Dfailsafe.failIfNoSpecifiedTests=false` BUILD SUCCESS in 7 min 27 s, 2,420 tests, 0 failures (Temurin 25.0.5.1 from `eclipse-temurin:25-jdk`); excluded only that method (cgroup limits in nested Docker). After merging `main` at 461147b (worker listener resilience): the same command BUILD SUCCESS in 7 min 25 s, 2,445 tests, 0 failures. shellcheck 0.10.0 clean on `run.sh`; `k6 inspect` of the scripts.
- Not checked: the Hetzner VM; CI; repeated runs; native memory tracking (the thread-stack explanation of the kills with virtual threads off is a hypothesis); the 11-21 s single ingest requests above 220 users with virtual threads on (possibly `QOPT_INGEST_MAX_CONNECTIONS=200`).
- Files: `qopt-api/src/main/java/.../verification/{service/VerificationEventsListener,persistence/VerificationRunRepository}.java`, `.../config/CacheConfig.java`, `qopt-api/src/test/.../verification/VerificationApiIT.java`, `qopt-{api,ingest}/src/main/resources/application.yml`, `qopt-{api,ingest}/README.md`, `docker/java-service.Dockerfile`, `docker-compose.yml`, `deploy/compose.prod.yml`, `scripts/testing/load/*`, `.gitignore`, `docs/testing/load/**`, `docs/testing/{README,strategy}.md`, `docs/backend/deployment.md`, `PLAN.md`, `LOG.md`.
- Next: B18; repeat `run.sh` on the VM after the first deployment.
- Open questions: (1) `POSTGRES_EXPORTER_PASSWORD` is not passed to PostgreSQL in `deploy/compose.prod.yml` either (not changed here, B16 area). (2) Should the memory limits of qopt-ingest and qopt-worker be revisited, given qopt-ingest at 96 % of 512 MB after the stress phase with virtual threads on?

## 2026-11-25 - architecture role (end of the back-end run)
- Done: merged the worker resilience and ESCAPE fix (#193, ADR 0030) and B17 (#194: load and stress test on the local compose stack, `qopt-api` memory limit 768 MB and heap at 50% of every limit after measured out-of-memory kills, flaky `VerificationApiIT` fixed). This pull request passes `POSTGRES_EXPORTER_PASSWORD` to PostgreSQL in `deploy/compose.prod.yml`, adds the measured memory note to `architecture.md` section 12, and updates `PLAN.md` and `docs/backend/criterion-status.md`.
- Checked: #193 unit tests of collector, replay and worker in the coordinating container; #194 `qopt-api` unit tests (242); full verifies of both by their producing sessions (the coordinating container's Docker daemon had reached its time limit). Both squashed with identical trees.
- State: steps B1-B17 merged; all 26 contract operations on the real database; three services, Kafka, Redis, Keycloak, observability, quality gates, deploy and rollback workflows written. Nothing has run on GitHub Actions and nothing is deployed.
- Next (owner): `docs/backend/deployment.md` section 11.1; review of ADR 0028, 0029, 0030 and the amendments of 0024 and 0025; Dependabot pull requests. Next (thesis): T1-T4 of the implementation plan; the FETCH FIRST parameter of the owner list.
- Open questions: none.

## 2026-11-27 - writing role (local run guide on the services)
- Done: owner's request to bring `docs/run-locally.md` in line with `main` after steps B11-B17. The guide already described the services; added the addresses of the local stack (8088, Keycloak 8180 with its admin console, PostgreSQL 55433) and their port variables, the first administrator's password change, status, logs and shutdown commands, running a single service against `docker compose up -d postgres`, the demo data command of `qopt-migrate`, the optional observability stack (Grafana 3000, Prometheus 9090, Alertmanager 9093), and what `generate-env.sh` sets besides secrets (`QOPT_ADMIN_USER`, `DOCKER_GID`, exporter and Grafana passwords).
- Checked: against `docker-compose.yml`, `docker-compose.observability.yml`, `deploy/compose.observability.yml`, `.env.example`, `scripts/docker/generate-env.sh`, `qopt-migrate/pom.xml` and `qopt-migrate.yml`, `qopt-web/package.json`, `docs/backend/deployment.md`; the stack was not started.
- Files: `docs/run-locally.md`, `LOG.md`.
- Next: owner reviews and merges the branch `docs/run-locally-services`.
- Open questions: none.

## 2026-11-27 - coding role (generate-env.sh on colima)
- Done: found while starting the local stack on macOS with colima: `scripts/docker/generate-env.sh` read `DOCKER_GID` with `stat` on the host's `/var/run/docker.sock`, which does not exist there, so `set -e` stopped it after the header, and `> .env` had already emptied the file. The script now reads the group inside a container (the pinned Redis image of `docker-compose.yml`, `--network none`, socket mounted read-only), which is the group `qopt-worker` sees with Linux, Docker Desktop and colima; the host file is the fallback; when neither works it exits 1 with a message on stderr and prints nothing. The documented command is now `generate-env.sh > .env.new && mv .env.new .env` (README, `.env.example`, `docker-compose.yml`, `docs/backend/deployment.md`, `docs/run-locally.md`).
- Checked: on colima the script prints `DOCKER_GID=991` (the group inside the VM) and all 21 variables; `DOCKER_GID=1234` is kept; with an unreachable daemon it exits 1 with empty stdout and the safe redirect keeps the old file; `bash -n` and `shellcheck` clean. Not run on Linux CI or Docker Desktop.
- Files: `scripts/docker/generate-env.sh`, `README.md`, `.env.example`, `docker-compose.yml`, `docs/backend/deployment.md`, `docs/run-locally.md`, `LOG.md`.
- Next: owner reviews and merges the pull request.
- Open questions: none.

## 2026-11-27 - architecture role (API documentation, part 1: strategy and contract test scope)
- Done: epic #199 with a gap table against the university criterion "API documentation" and sub-issues #200-#206 (label `api-docs`). #200: ADR 0031 (texts and examples only in `docs/api/openapi.yaml`; `OpenApiContractIT` removes documentation-only metadata from both documents and compares structure); `ContractExamples` replaced by `SharedResponses` (no copies of examples in Java); Swagger UI shows the reviewed file (`/api-docs/openapi.yaml`, copied at build time) and the generated document, with the CSRF header for "Try it out"; `docs/api/README.md` and `docs/api/strategy.md`.
- Found: openapi-diff does not compare array item schemas in OpenAPI 3.1 documents (a property removed from `RoleInfo` is not reported; one removed from `ConnectionStatus` is). Pre-existing; recorded in ADR 0031 and the strategy, closed by #203.
- Checked: `./mvnw -B -ntp -pl qopt-api verify` on JDK 25 with Docker: 316 integration tests, 0 failures, coverage met.
- Files: `qopt-api/pom.xml`, `qopt-api/src/main/resources/application.yml`, `qopt-api/src/main/java/.../config/{SharedResponses,ContractSchemas}.java`, `.../security/SecurityConfig.java`, `qopt-api/src/test/java/.../contract/{OpenApiContractIT,DocumentationMetadata}.java`, `.../config/ContractCustomizersTest.java`, `.../security/SecurityIT.java`, `docs/decisions/{0021,0031}-*.md`, `docs/api/{README,strategy}.md`, `LOG.md`.
- Next: #201 (lint), then #202-#206.
- Open questions: none.

## 2026-11-27 - coding role (start page without projects)
- Done: found while signing in to the local stack on an empty platform (no projects, `lastProjectId` null): `SignedInRedirect` fell back to project 1, so the first page after sign-in was "Page not found", and `AppShell` then remembered the missing project in `localStorage`, so every later sign-in returned there. The same `?? 1` was in the navigation and in the way back from "Page not found" / "Access denied". Now `homePath` / `homeProject` (`entities/project/model/last-project.ts`) choose the project opened last in this browser, else the one the platform remembers, else none; without a project the start page and the project sections lead to the project list (SCR-02). `AppShell` remembers a project only after the platform returns it and forgets a remembered one that answers 404.
- Checked: two new App tests failed before the change and pass after it; `npm test` 453 passed; typecheck, ESLint and Prettier clean. On the local stack (`qopt-api` from the IDE, Vite in `stack` mode on 5174): the stored project 1 is forgotten, `/` opens Projects, the four project sections link to `/projects`; the console shows only the four expected 404 responses of the visit to project 1. Playwright end-to-end tests on the demo build: 199 passed, 415 skipped (checks limited to some device classes by `test.skip`, e.g. watch only, desktop zoom), 0 failed.
- Files: `qopt-web/src/entities/project/{index.ts,model/last-project.ts}`, `qopt-web/src/app/router/guards.tsx`, `qopt-web/src/widgets/app-shell/{AppShell.tsx,nav-items.ts,ProjectSwitcher.tsx}`, `qopt-web/src/widgets/system-message/messages.tsx`, `qopt-web/src/app/App.test.tsx`, `LOG.md`.
- Next: owner reviews and merges the pull request.
- Open questions: none.
## 2026-11-27 - architecture role (API documentation, part 2: lint)
- Done: #201. `docs/api/package.json` (pinned `@redocly/cli` 2.77.0, `@stoplight/spectral-cli` 6.17.1), `redocly.yaml` (`recommended-strict` plus naming, example validation and unused components; `info-license` off because the repository has no licence, an owner decision), `.spectral.yaml` (custom rules: operationId, schema, property, path, path parameter, enum, tag and time-property naming; Problem Details for every 4xx/5xx; JSON for 2xx; descriptions, roles and examples as warnings until #202 and #203), `lint-tests/` (fixture and check that each custom error rule reports it). CI job `api-docs`; listed as a deploy gate in `deploy.yml`; Dependabot for `docs/api`.
- Checked: `npm run lint` on the current file: 0 errors, 36 Redocly and 315 Spectral warnings; `npm run lint:test`: 11 of 11 rules report the fixture; `npm audit`: 0 vulnerabilities. CI YAML parses; actionlint not available in this container.
- Files: `docs/api/{package.json,package-lock.json,redocly.yaml,.spectral.yaml,lint-tests/*,README.md,strategy.md}`, `.github/workflows/{ci,deploy}.yml`, `.github/dependabot.yml`, `LOG.md`.
- Next: #202.
- Open questions: licence of the repository (owner).

## 2026-11-27 - architecture role (API documentation, part 3: complete reference)
- Done: #202. `docs/api/openapi.yaml` 0.3.0: summary and description for all 26 operations, a description for every parameter, schema and property, an error code table in `Problem.code`, `x-qopt-roles` on every operation, and every status the server actually sends (new shared responses `MalformedRequest` 400, `NotAcceptable` 406, `UnsupportedMediaType` 415, `InternalError` 500; 401 and 403 on every operation, 422 wherever a body or parameter exists). Code: `CommonResponses` (springdoc operation customizer) declares the same responses and the roles from `@Allowed`/`@OpenToGuests`; `OpenApiContractIT` compares `x-qopt-roles` of both documents.
- Accuracy fixes found by reading the code field by field (30 findings): no project membership (every user with a role sees every project; `listProjects` and `NOT_FOUND` texts were wrong); the server applies all problem filters; `q` searches SQL, endpoint, class and method, not the title; `diff` is +/- lines, not a unified diff; `addSnapshot` duplicate check is by content; masking applies to every row but the caller's; `ConnectionStatus` counts all statements; `fullScanStatus` SKIPPED/PARTIAL meanings; DECISION_CONFLICT cases; `Verification.step/run/secondsLeft`, `workload`, `lastProjectId` reserved or always null. Structural fixes in code and file together: nullable `Suggestion.diff`, `VerificationResult.workload/planBefore/planAfter`; required `hasSnapshot`, `totalDurationMs`, `isReadQuery`, `statementCount`, `snapshotName`, `neutralLower/Upper`, `cvLimit`; `VerificationPatch` no longer claims `additionalProperties: false` (unknown members are ignored); `listRoles` `security: []`.
- Lint: description, roles and 4xx rules are now errors; only the example rules stay warnings (#203).
- Checked: `npm run lint` 0 errors (48 example warnings); `./mvnw -B -ntp -pl qopt-api verify` 243 unit and 317 integration tests, coverage met; `qopt-web`: `api:check`, typecheck, ESLint, Prettier, 450 tests incl. the mock contract test.
- Suggested follow-ups (not in this pull request): 422 instead of 500 for an overflowing `page * size`; server-side refusal of verifying a data-changing suggestion.
- Files: `docs/api/{openapi.yaml,.spectral.yaml,redocly.yaml,strategy.md}`, `qopt-api/src/main/java/.../{ApiResponseTexts,config/{CommonResponses,SharedResponses,OpenApiConfig},role/web/RoleController,*/web/dto/*}.java`, tests, `qopt-service-commons/.../ErrorCode.java` (javadoc), `qopt-web/src/shared/api/schema.gen.ts`, two SPA files, `LOG.md`.
- Next: #203 (examples from real responses).
- Open questions: none.
## 2026-11-27 - coding role (failing tests on the self-hosted runner)
- Done: fixed three failures seen on the self-hosted Linux runner. (1) `ReplayIT` compared the recorded JVM (`SnapshotEvidence.javaVersion`, from `java.vm.vendor` and `java.runtime.version`) with a hard-coded "21"; the field records the JVM that ran the replay and `qopt-replay` is a Java 17 library, so the test now compares it with the running JVM's properties and `Runtime.version().feature()`. (2) `VerificationPage.test.tsx`, queued-then-cancel test: the title assertion could run before the page's title effect, while the document still held the title of the previous test, and the mock job advanced on every poll; the test now answers polls with the stored state, waits for the title while the page is queued, and `src/test/setup.ts` resets `document.title` after every test. (3) `system-test.sh`, `stack-smoke.sh` and `scripts/testing/load/run.sh` built the image tag with `$([[ ... ]] && echo -dirty)`, which stops `set -e` on a clean tree; they now use the if-block of `build-images.sh`.
- Checked: ReplayIT on JDK 25 and JDK 21 (with the two cgroup v2 assertions disabled locally, see open question); the web test file 20/20 runs, also 20/20 with all CPUs busy; `npm test` 451/451, typecheck, lint, prettier; `bash -n` on the three scripts; `system-test.sh` on a clean tree now prints the tag without `-dirty` and reaches the image check (images not built here), the old script exits 1 without output.
- Files: `qopt-replay/src/test/java/io/github/akulebyakin/qopt/replay/ReplayIT.java`, `qopt-web/src/pages/verification/VerificationPage.test.tsx`, `qopt-web/src/test/setup.ts`, `scripts/system/system-test.sh`, `scripts/docker/stack-smoke.sh`, `scripts/testing/load/run.sh`, `LOG.md`.
- Next: owner reviews and merges the pull request; confirm on the self-hosted runner.
- Open questions: `ReplayIT` asserts cgroup v2 values (`cpu.max`, `memory.max`) and fails on a Docker host with cgroup v1, where the replay records null and a note by design. Keep requiring cgroup v2 for the integration test (and document it), or accept the null-and-note evidence on cgroup v1 hosts?

## 2026-11-27 - coding role (page bound of the paged lists)
- Done: the follow-up suggested in part 3 of the API documentation. `?page=2147483647&size=200` answered 500 `INTERNAL` in all four paged operations, not only the two named in the strategy: `listProblems` and `listSuggestions` overflowed in `Math.multiplyExact(page, size)`, `listVerifications` and `listUsers` in Spring Data's offset check. `page` now has `@Max(PageInfo.MAX_PAGE)`, where `MAX_PAGE = Integer.MAX_VALUE / MAX_SIZE` (10737418), so `page * size` fits into an `int` for every allowed size and a larger page answers 422 `VALIDATION_FAILED` with field `page` and code `OUT_OF_RANGE`. `PageInfo.MAX_SIZE` replaces the repeated 200 (and `UserController.MAX_SIZE`). `docs/api/openapi.yaml` 0.3.1: `components/parameters/Page` has `maximum: 10737418`; the "Known gaps" bullet in `docs/api/strategy.md` is removed; `qopt-web` types regenerated.
- Checked: new `PageBounds` helper, called from `ProblemsApiIT`, `SuggestionsApiIT`, `VerificationApiIT` and `UsersApiIT` (overflow and `MAX_PAGE + 1` give 422 with `fieldErrors[0].field == "page"`; `MAX_PAGE` with size 200 gives 200 and no items). The four tests failed with 500 before the controller change. `./mvnw -B -ntp -pl qopt-api verify` on JDK 25 with Docker: 243 unit and 321 integration tests, 0 failures, coverage met (includes `OpenApiContractIT`). `npm run lint` in `docs/api`: 0 errors, 48 example warnings as before; `npm run api:check` and Prettier in `qopt-web` clean.
- Files: `qopt-api/src/main/java/.../api/{PageInfo,problem/web/ProblemController,suggestion/web/SuggestionController,verification/web/VerificationController,user/web/UserController}.java`, `qopt-api/src/test/java/.../api/{testsupport/PageBounds,problem/ProblemsApiIT,suggestion/SuggestionsApiIT,verification/VerificationApiIT,user/UsersApiIT}.java`, `docs/api/{openapi.yaml,strategy.md}`, `qopt-web/src/shared/api/schema.gen.ts`, `LOG.md`.
- Next: owner reviews and merges the pull request.
## 2026-11-27 - architecture role (API documentation, part 4: examples from real responses)
- Done: #203. `ApiExamplesIT` (own Failsafe execution `api-examples`, so its own JVM and freshly loaded demo data) calls all 26 operations for typical and edge or error cases and captures 58 examples (requests and responses) into `docs/api/examples/<operationId>/<status>-<case>.json`; normal runs compare each response with its file (instants and `reference` by form) and fail on a difference, a stale file or a response that does not validate. `ContractDocument` validates every captured response against the contract schema (JSON Schema 2020-12 with networknt 1.5.9, Apache 2.0, test scope) and reports undeclared properties, which closes the openapi-diff array gap for these responses. `ApiDatabase.shiftTimesToAnchor` moves the demo data's times so that 2026-11-27 is "today" on every run. `ExampleReferencesTest` ties each file to the operation and status that reference it. `openapi.yaml` references the files (`examples:` with `$ref`) for every request and response body, shared responses included; one hand-written example (500). Spectral example rules are errors now.
- Found: Problem Details carry the RFC 9457 member `instance`, which the contract did not declare; now declared in the file and in `ContractSchemas`.
- Checked: record run, then a verify run on a second fresh database (all equal); `./mvnw -B -ntp -pl qopt-api verify`: 246 unit, 317 integration and 13 example tests; `npm run lint` 0 errors, 0 warnings; `qopt-web` `api:check` and mock contract test.
- Files: `qopt-api/pom.xml`, `qopt-api/src/test/java/.../contract/{ApiExamplesIT,ContractDocument,ExampleFiles,ExampleReferencesTest}.java`, `.../testsupport/ApiDatabase.java`, `.../config/ContractSchemas.java`, `docs/api/{openapi.yaml,.spectral.yaml,README.md,strategy.md,examples/**}`, `qopt-web/src/shared/api/schema.gen.ts`, `LOG.md`.
- Next: #204 (guides).
- Open questions: none.

## 2026-11-27 - writing role (API documentation, part 5: guides)
- Done: #204. `docs/api/guides/getting-started.md` (token from Keycloak with client credentials, first calls, reading responses and Problem Details, TypeScript for a script and for the browser with the session cookie and CSRF header), `tutorial-verify-a-suggestion.md` (register, connect the collector, database copy, analysis, problems, verification with polling, result, decision; every response linked to its captured example; error table per step), `authentication.md` (both flows with Mermaid sequence diagrams, lifetimes from the realm file and `application.yml`, role table generated from `x-qopt-roles`, error table, security warnings). `RolesTableTest` keeps the role table equal to the contract. `Problem.reference` description corrected (it is the first eight digits of the trace id in `X-Trace-Id`).
- Checked against code: worker analysis after every ingest batch and on request; full-scan check uses the worker's analysis database, not the registered copy; no token refresh in the session after sign-in; `qopt-ingest` answers 401 for an unknown key; sign-in refusal codes. Not run: the curl and TypeScript commands against a running stack (the bearer flow itself is covered by `BearerTokenIT`; responses come from `ApiExamplesIT`).
- Files: `docs/api/guides/*.md`, `docs/api/{README.md,openapi.yaml}`, `qopt-api/src/test/java/.../contract/RolesTableTest.java`, `LOG.md`.
- Next: #205 (topic pages, changelog, overview and diagrams, cross-service contracts).
- Open questions: none.

## 2026-11-27 - writing role (API documentation, part 6: topics, contracts, diagrams)
- Done: #205. `docs/api/reference/`: `errors.md` (structure, field codes, all 22 codes with status, meaning, recovery and example, retry rules), `pagination.md` (paged and unpaged lists, offset paging and why, filters, sorting), `long-running-operations.md` (verification state diagram and sequence, polling table, analysis on demand), `idempotency-and-concurrency.md` (per-operation repeat behaviour, optimistic `expectedStatus`, queue claims), `caching-and-rate-limits.md` (HTTP caching, Redis caches with eviction and TTL, no rate limit stated, existing limits), `versioning.md` (breaking-change table, deprecation, change procedure), `ingest.openapi.yaml` (ingest API of `qopt-ingest`, linted with Redocly and Spectral); `docs/api/CHANGELOG.md` (0.1.0-draft, 0.2.0, 0.3.0 from the git history); `guides/overview.md` (system context, components and dependency map, resource model, request lifecycle with validation, authorization and error mapping, cross-service contracts with the Kafka event table).
- Corrected: the automatic analysis runs at most once per `qopt.analysis.min-interval` per project, not after every batch (tutorial and #216's text); `LengthBucket` has six values.
- Checked: all 10 Mermaid diagrams of `docs/api` render with mermaid-cli 11.4.2 (two had `;` in sequence messages, fixed); `npm run lint` 0 errors for both API documents.
- Files: `docs/api/{README.md,strategy.md,CHANGELOG.md,package.json,redocly.yaml,.spectral.yaml}`, `docs/api/reference/*`, `docs/api/guides/{overview,authentication,tutorial-verify-a-suggestion}.md`, `LOG.md`.
- Next: #206 (site, publishing, README map).
- Open questions: none.

## 2026-11-27 - architecture role (API documentation, part 7: site, publishing, README)
- Done: #206. VitePress 1.6.4 site of `docs/api` (`.vitepress/config.mts`: sidebar, local search, Mermaid through vitepress-plugin-mermaid with mermaid 11.17.2; links rewritten for the site: OpenAPI documents open their Redoc pages, files outside `docs/api` open on GitHub, the README is the home page); `scripts/build-reference.mjs` renders both OpenAPI documents with `redocly build-docs` and copies the examples; `scripts/check-diagrams.mjs` renders every Mermaid block with mermaid-cli 11.4.2 (system Chrome, no download, `.puppeteerrc.cjs`). CI job `api-docs` runs the diagram check and the site build (fails on a dead link) and uploads the site; `pages.yml` publishes it under `/docs/` next to the SPA demo; `npm run deploy:cloudflare` uploads it to the Cloudflare Pages project `qopt-api-docs` (owner's account). Traefik routes Swagger UI and the contract to `qopt-api` in both compose files (ADR 0025 amendment). Root `README.md`: where the documentation, the site and Swagger UI are, how to check them, and the criterion map. Also: `pagination.md` and `CHANGELOG.md` updated for 0.3.1 (the bounded `page` of #217, which did not change them).
- Checked: site builds with base `/` and with the Pages base `/bsc-diploma-query-optimizer/docs/`; 417 internal links of the built site resolve; screenshots of the home page, the overview with diagrams and the Redoc page; `npm run lint` 0 errors; diagram check fails on a broken diagram and passes on all 10.
- Not run: the Pages and Cloudflare publication (Actions billing; the owner's Cloudflare login); the compose files with the new routes were not started (Docker Hub rate limit in this container).
- Files: `docs/api/{.vitepress/config.mts,scripts/*,.puppeteerrc.cjs,.gitignore,package.json,package-lock.json,README.md,strategy.md,CHANGELOG.md,reference/pagination.md}`, `.github/workflows/{ci,pages}.yml`, `deploy/compose.prod.yml`, `docker-compose.yml`, `docs/decisions/0025-*.md`, `README.md`, `LOG.md`.
- Next (owner): publish the site (Pages or `npm run deploy:cloudflare`), then add its address to `docs/api/README.md` and the root README; after the deployment, add the live Swagger UI address.
## 2026-11-27 - coding role (server-side refusal of verifying a data-changing suggestion)
- Done: `startVerification` now refuses a suggestion whose statement is not a read query (`changesData`, I-06) with 422 and the new code `STATEMENT_CHANGES_DATA`, checked right after the 404 and before the copy and workload checks; no job row and no event are written (ADR 0032). Contract: `startVerification` description, its 422 text, `Suggestion.changesData`, and the `Problem.code` table and enum in `docs/api/openapi.yaml`; the sentence about the gap is removed from "Known gaps" in `docs/api/strategy.md`. SPA mock answers the same; `schema.gen.ts` regenerated.
- Also fixed: `ErrorCodeTest` (qopt-service-commons) failed on `main` since #202 because the code table in `Problem.code` stands between `type` and `enum`; its pattern now skips the description.
- Checked: `qopt-service-commons` 97 tests; `VerificationApiIT` (new test `aSuggestionWhoseStatementChangesDataIsRefusedWithoutAJob`) and `OpenApiContractIT` pass; full `qopt-api` verify (see pull request); `docs/api` lint 0 errors (48 example warnings, unchanged); `qopt-web`: `api:check`, mock contract test, typecheck, ESLint, 452 tests.
- Files: `qopt-service-commons/.../error/ErrorCode.java`, `ErrorCodeTest.java`, `qopt-api/.../verification/{service/VerificationService,web/VerificationController}.java`, `VerificationApiIT.java`, `docs/api/{openapi.yaml,strategy.md}`, `docs/decisions/0032-refuse-verification-of-data-changing-statements.md`, `qopt-web/src/mocks/handlers.ts`, `qopt-web/src/shared/api/schema.gen.ts`, `LOG.md`.
- Next: owner reviews the pull request.
- Open questions: none.

## 2026-11-27 - architecture role (finishing #220 on main)
- Done: took over #220 (refuse verifying a data-changing suggestion, ADR 0032) on a branch from `main`, because it was based on `main` before #217 and the documentation PRs: resolved the conflicts in `openapi.yaml` (enum, lines within 120 characters) and `strategy.md` (kept the removal of the fixed overflow gap), raised the contract to 0.4.0 (new error code, additive) in the file and `OpenApiConfig`, and added the code to `reference/errors.md`, the tutorial's error table and `CHANGELOG.md`.
- Checked: `npm run lint` 0 errors; `qopt-web` `api:check`, typecheck, ESLint, Prettier, 452 tests; `./mvnw -B -ntp -pl qopt-service-commons,qopt-api -am verify` BUILD SUCCESS (qopt-api 248 unit, 322 integration, 12 example tests; coverage met).
- Files: those of #220, plus `docs/api/{openapi.yaml,strategy.md,CHANGELOG.md,reference/errors.md,guides/tutorial-verify-a-suggestion.md}`, `qopt-api/.../config/OpenApiConfig.java`, its test, `qopt-web/src/shared/api/schema.gen.ts`, `LOG.md`.
- Next: close #220 as superseded.
- Open questions: none.

## 2026-11-27 - coding role (CI on the single self-hosted runner)
- Done: PR #198 (part of #214). Every job runs on `[self-hosted, linux, hetzner-ci]`. Pull request runs only the fast set of the touched parts (Java compile, unit tests, Checkstyle, SpotBugs with `-T 1C`, no JaCoCo, no integration tests, no fat jars; for a subset of modules the upstream modules are installed without tests and only `-pl <changed> -amd` is tested; web lint, types, contract types, component tests with 3 forked workers; api-docs only when `docs/api/**` or `ci.yml` changed). Main set (push to main, label `full-ci`): integration tests, coverage gates, Playwright `chromium`, system, observability, secret-scan, database-scripts, `libraries-jdk17` only when a Java 17 library or a build file changed, and on main the SonarQube gate as a step of `java` right after `verify` (no second test run, no artifact transfer; 91 s in the first full run). Nightly schedule (02:30 UTC) and manual runs add mutation, the adaptive UI on 11 devices, dependency-scan and image-scan. Heavy jobs wait for `java` and `web` and are skipped when one fails. Removed every cache upload (`setup-java`/`setup-node` `cache:`, `actions/cache` for the NVD and Trivy databases): the runner keeps them on disk; the tool cache is hit for JDK 25 and Node 22. Mermaid check falls back to Chromium in the Playwright image when the host has no Chrome.
- Fixed on the way (both were broken on main, unnoticed while hosted runners were blocked): `ErrorCodeTest` contract parser (main fixed it the same way; merged) and `qopt-web/src/shared/api/schema.gen.ts` regenerated.
- Measured: pull request run (worst case for a PR, `ci.yml` changed, so whole reactor, web and api-docs) 5 min 32 s before the merge of main, 7 min 37 s of job time after it (api-docs grew by the diagram check and the site build from main). Full set on one runner: java with integration tests 18 min 49 s of `verify` (qopt-api 6 min, qopt-worker 5 min), mutation 6 min 48 s, libraries-jdk17 4 min 7 s, system 4 min 2 s, image-scan 3 min 21 s.
- Not checked on CI: the subset path (`-pl <changed> -amd` after installing the upstream modules), because this pull request always changes `ci.yml`; the nightly schedule (fires only from main).
- Files: `.github/workflows/{ci,deploy,pages,rollback}.yml`, `.github/actionlint.yaml`, `docs/testing/README.md`, `qopt-web/src/shared/api/schema.gen.ts`, `LOG.md`.
- Next: owner merges #198; second CI server with a second runner (jobs then run in parallel); optionally `-T 2` for the full Java set (qopt-api and qopt-worker are independent) once memory headroom is measured.
- Open questions: secret-scan, dependency-scan and image-scan fail on the self-hosted runner (non-blocking, `TODO(ci-scans)`); follow-up pull request.

## 2026-11-28 - coding role (defect E2E-1: N+1 suggestions written by the worker answered 500)
- Done: branch `fix/n-plus-one-orm-changes`. Cause: `qopt-worker` wrote `orm_fix_recommendation.orm_changes` as `{kind, text}` with prose, `qopt-api` reads the documented `{type, target, snippet}`. One record `OrmChange(type, target, snippet)` in `qopt-service-commons` now serves both services (ADR 0033); the worker writes `type` BATCH_SIZE / DEFAULT_BATCH_FETCH_SIZE / JOIN_FETCH, `target` = association (`pets -> visits.pet_id`), `snippet` = code only (`@BatchSize(size = 32)`, `spring.jpa.properties.hibernate.default_batch_fetch_size=32`, `left join fetch pets.visits`); where each snippet goes is in the summary. The worker's read model reads the column strictly, like `qopt-api`.
- Old rows: migration `V19__orm_changes_documented_format.sql` (chosen over a tolerant reader: one format in the database, readers stay strict, and the new elements are rebuilt without loss from columns of the same row, exactly as the corrected worker writes them). No object or right added (security checklist: nothing to grant); structure unchanged, so `docs/database/sql/` unchanged.
- Tests: `OrmChangeTest` (commons, JSON shape, old format refused); `NPlusOneAdvisorTest` (new format, snippets are code, every change has the association as target); `OrmChangesDataMigrationIT` (V18 -> V19 with old, mixed, documented and empty arrays); cross-service `WorkerWrittenNPlusOneIT` in `qopt-api`: one PetClinic request stored as ingest stores it, the worker's own `AnalysisService` run as `qopt_worker`, then `GET /problems/{id}`, `GET /suggestions/{id}` (change and diff are code), `verification-options` 200 and `POST .../verifications` 201; plus a row put back into the old format answers 500, V19 turns it into exactly what the worker writes, and it answers 200 again. `qopt-api` has `qopt-worker` as a test dependency without transitive dependencies. Playwright system test: new step for the N+1 suggestion through the API and the SPA up to the Verify form.
- Checked: with the old worker jar from `main` the new IT fails with the reported error (500, `Unrecognized field "kind"`); with the fix `./mvnw -pl qopt-service-commons,qopt-migrate,qopt-worker,qopt-api clean install` BUILD SUCCESS (all unit and integration tests, coverage gates, Checkstyle, SpotBugs); `qopt-web` typecheck, ESLint, Prettier for the system spec. `qopt-replay`'s `ReplayIT` fails in this container only because its Docker host uses cgroup v1 (not touched by this change).
- Not checked: the system test itself (building the images here needs the proxy CA in the Dockerfiles; CI job `system` runs it), and the owner's live stack (its computer does not offer the folder to this session). Owner, after merging and restarting `qopt-migrate`/the services from IntelliJ: `GET /api/v1/problems/3` and `GET /api/v1/suggestions/3` must answer 200; in http://localhost:5174 projects/2/problems the N+1 pane shows the suggestion and the Verify form opens; rerun D1 (PetClinic tag `qopt-e2e-d1`, `docs/testing/e2e-petclinic-2026-11-27/scripts/`), start a verification of the N+1 suggestion and record its status (REFUSED for `= any (?)` or `fetch first ?` is E2E-2, not this task).
- Files: `qopt-service-commons/.../suggestion/OrmChange.java` and test, `qopt-worker/.../analysis/{NPlusOneAdvisor,AnalysisRepository,Recommendation}.java` and tests, `qopt-api/.../suggestion/persistence/{OrmChange (removed),OrmFixRecommendation}.java`, `.../suggestion/service/SuggestionChanges.java`, `.../verification/persistence/VerificationQueriesImpl.java`, `qopt-api/pom.xml`, `qopt-api/src/test/.../{suggestion/WorkerWrittenNPlusOneIT,testsupport/ApiDatabase}.java`, `qopt-migrate/.../V19__orm_changes_documented_format.sql`, `OrmChangesDataMigrationIT.java`, `docs/database/{data-dictionary.md,design.md,README.md,tools/gen_data_dictionary.py}`, `docs/decisions/0033-orm-change-format-in-the-shared-contract.md`, `docs/testing/README.md`, `qopt-web/e2e/system/system.spec.ts`, `PLAN.md`, `LOG.md`.
- Next: owner reviews the pull request and checks the live stack as above; then E2E-2 (replay of `fetch first ?` and `= any (?)`).
- Open questions: none.

## 2026-11-28 - coding role (defect E2E-2: replay of `fetch first ?` and `= any (?)`)
- Done: branch `fix/replay-fetch-first-and-any`. Causes in `qopt-replay`: a pagination parameter (`LIMIT ?`, `OFFSET ?`, `FETCH FIRST ? ROWS`) was refused unless the caller supplied a value, and the worker never does; `col = any (?)` was not recognised by `ColumnInference` (taken for a malformed `IN` list). The collector records no values, so the owner chose fixed, documented values (2026-11-28): `SynthesisConfig.rowLimit` 20 (Spring Data's default page size), `rowOffset` 0, `arrayElements` 16; a caller's fixed value still wins. `= any (?)` (only with `=`) is a new operator `ANY`: an array of consecutive tuples of the deterministic sampling order, bound with `createArrayOf` and the column's type (`SqlArray`; the serial-type mapping is shared with `NPlusOneWorkload`). The worker's evidence JSON records the three values under `synthesis`. ADR 0005 amendment with the options and limitations; `qopt-replay/README.md` updated.
- Limitation stated in the ADR: the effect holds for the configured values; PetClinic's real `@BatchSize` arrays held about 4 ids, so 16 overstates the work per statement for small batches on both variants.
- Tests: `ColumnInferenceTest` (Hibernate batch statement with `= any (?)`; `<> any(?)`, `any(?) = col` and `any(array[?, 2])` stay unresolved), `ParameterSynthesizerPlanTest` (configured offset and row limit, other settings, array source and NULL array), `ParameterSynthesizerSamplingTest` (array slices per set, element type from the result metadata, bound as a JDBC array; `SqlArray` value semantics), `ChangeValidationTest` (new limits), `ReplayIT.indexVariantWithPaginationAndAnyArrayNeedsNoValuesFromTheCaller` (PostgreSQL 18 snapshot: owner search with `offset ? rows fetch first ? rows only`, `owners.city = any (?)`, `owners.id = any (?) fetch first ? rows only`, no caller values; 10 + 10 measured runs, same rows on both variants, after plan uses the new index; verdict INCONCLUSIVE, ratio 0.63, baseline CV 12.8% in this container), `VerificationIT` (the three values in the stored evidence).
- Checked: `./mvnw -pl qopt-replay,qopt-worker clean install '-Dit.test=!ReplayIT#indexVariantPrefixLikeWithTextPatternOps'` BUILD SUCCESS (all unit and integration tests, coverage gates, Checkstyle, SpotBugs); the excluded method reads cgroup v2 limits and fails here only because this container's Docker host uses cgroup v1.
- Not checked: the owner's live stack. Owner: rerun the verification of the index suggestion of the PetClinic owner list (and any statement with `= any (?)`) on the local stack and record the status; it should now be DONE instead of REFUSED. N+1 suggestions are still refused by the worker ("replays index suggestions only"), which is T1 in PLAN.md, not this defect.
- Files: `qopt-replay/src/main/java/.../params/{SynthesisConfig,SqlArray,ParameterBinding,ColumnInference,ParameterSynthesizer}.java`, `.../workload/NPlusOneWorkload.java`, replay tests above, `qopt-worker/.../verification/VerificationRepository.java`, `VerificationIT.java`, `qopt-replay/README.md`, `docs/decisions/0005-replay-design.md`, `PLAN.md`, `LOG.md`.
- Next: owner reviews the pull request and reruns the verification; then E2E-3 (parameter shape from the latest execution only).
- Open questions: none.

## 2026-11-28 - coding role (defect E2E-3: parameter shapes from the latest execution only)
- Done: branch `fix/replay-shapes-most-frequent`. Cause: `ReplaySpecs` took `statement_event.params` of the newest execution of the statement (`ORDER BY e.id DESC LIMIT 1`), so one atypical last request (an empty search with a match-all pattern, a NULL, a leading wildcard that is refused) decided what a verification measured. Now one grouped query picks the combination of shapes that the most recorded executions had, the newest on a tie; `ReplaySpec` carries `shapeExecutions` and `recordedExecutions`, and the stored evidence has `shapes` (executions with these shapes, recorded executions, the rule). ADR 0012 amendment.
- Tests: `ReplaySpecsIT` (three prefix searches win over a later match-all and a later "contains" search; a tie goes to the newest shapes; no recorded execution gives no shapes); `VerificationWorkerTest` updated for the new `storeResult` call.
- Checked: `./mvnw -pl qopt-worker clean install` BUILD SUCCESS (184 unit, 37 integration tests counted by the last summaries, coverage gate, Checkstyle, SpotBugs).
- Not done, stated in the ADR: a statement split between several shape groups is measured with the dominant group only; the workload period of the request is not stored with the job, so all recorded executions count.
- Files: `qopt-worker/.../verification/{ReplaySpec,ReplaySpecs,VerificationRepository,VerificationWorker}.java`, `ReplaySpecsIT.java`, `VerificationWorkerTest.java`, `docs/decisions/0012-verification-job-as-a-scheduled-worker.md`, `PLAN.md`, `LOG.md`.
- Next: E2E-4 to E2E-7 (UI and texts); they need the report (branch `docs/e2e-petclinic-test`), which is not on the remote.
- Open questions: none.

## 2026-11-28 - coding role (defects E2E-4, E2E-5 and E2E-7: UI states and texts)
- Done: branch `fix/ui-error-state-and-texts`, `qopt-web` and the UX specification only.
  - E2E-4: the problem pane, the full problem page, the Verify page and the verification page had no error branch, so a failed load left them empty. They now show an error banner with "Try again". For a server error (5xx) the banner shows ERR-19 with the `reference`, as a failed action already does; other failures show ERR-11. Helper `serverErrorReference` in `shared/api`; `InlineError` takes an optional `reference`. List pages are unchanged (ERR-11, as section 7 of the specification says).
  - E2E-5: the API always sends `workload: null` (contract: not stored). The header and "Conditions of the run" now say "recorded requests of the query". The mock now sends null as the API does, so the tests see the real case.
  - E2E-7:
    - I-05 no longer claims an execution plan is shown above (it is shown only for full scans with a plan).
    - The connection page breadcrumb falls back to "Project", not "the application", while the project loads.
    - The result page speedup is now 1 / ratio of geometric means, labelled "Speedup (geometric mean)". Before, it was the ratio of medians, which differed from both the 95% range and the speedup column of the suggestion list (7.9x against 7.6x in the PetClinic test). The specification (I-05, SCR-09 header and metric rows) was changed in the same commit.
- Tests: new Vitest cases for the pane, Verify page (suggestion and options) and result errors with the reference, for the workload text and for the speedup label and value (mock 0.22 -> 4.5x). The Playwright expectation in `sc2-problem-to-result.spec.ts` is now 4.5x.
- Checked:
  - `qopt-web`: `vitest run` (39 files, 457 tests), ESLint, `tsc -b`, Prettier, `build:demo`;
  - Playwright `sc2-problem-to-result.spec.ts` (2 passed).
- Not checked: the owner's live stack.
- Not done: E2E-6 (duplicate index suggestions). A recommendation belongs to exactly one problem (`recommendation.problem_id`, key from problem key + kind + change), so collapsing identical DDL across problems changes the data model and how a verification picks its statement. It needs an ADR and the owner's choice first: group in the read model, or one recommendation per DDL linked to several problems.
- Files: `qopt-web/src/shared/{api/errors.ts,api/index.ts,ui/InlineError.tsx,config/messages.ts}`, `qopt-web/src/pages/{problems/ProblemPane.tsx,verify/VerifyPage.tsx,verification/VerificationPage.tsx,settings/ConnectionPage.tsx}` and tests, `qopt-web/src/widgets/verification-result/VerificationResultView.tsx`, `qopt-web/src/mocks/handlers.ts`, `qopt-web/e2e/sc2-problem-to-result.spec.ts`, `docs/ux/ux-specification.md`, `PLAN.md`, `LOG.md`.
- Next: owner reviews the pull request; the decision and ADR for E2E-6; the test report itself (branch `docs/e2e-petclinic-test`) is still not on the remote.
- Open questions: E2E-6, grouping in the read model or linking one recommendation to several problems.

## 2026-11-27 - coding role (two Maven threads for the full Java set)
- Done: job `java`, full set (push to main, label `full-ci`, nightly, manual), runs `./mvnw -B -ntp -T 2 verify` instead of a sequential `verify`; `qopt-ingest`, `qopt-api` and `qopt-worker` (independent of each other) now overlap. The step samples used memory, available memory and the container count every 10 s (`target/ci-memory.log`) and prints the peak in the job summary. SonarQube still starts at the beginning of the job: the measured headroom did not call for moving it after `verify`.
- Measured (manual run 45986473667 on the branch, SonarQube running at the same time, the worst case for memory): `verify` 13 min 34 s (before 18 min 49 s, run 45976223440), java job 15 min 48 s (before 20 min 46 s); peak 6409 MB used, 1341 MB available, 9 containers; no Testcontainers start failure, no kernel OOM kill (the only `OutOfMemoryError` in the log is thrown on purpose by `VerificationWorkerTest`). Pull request run with `full-ci` (no SonarQube): `verify` 12 min 2 s, java job 12 min 26 s. All tests pass.
- Files: `.github/workflows/ci.yml`, `docs/testing/README.md`, `LOG.md`.
- Next: owner reviews and merges the pull request; watch the peak line on later main runs, since 1.3 GB of headroom is the margin for growth of the test suites.
- Open questions: none.

## 2026-11-27 - review role (manual end-to-end test on Spring PetClinic)
- Done: exploratory system test of the whole platform with a real application, report in `docs/testing/e2e-petclinic-2026-11-27/README.md` with 22 screenshots and the Playwright, load and start scripts. PetClinic `main` (Boot 4.1.0, Hibernate 7.4.1) with `qopt-spring-boot4-starter` on the scaled data set (100,010 owners, 901,592 visits); baseline plus three injected defects, one project each: D1 N+1 (batch fetching off), D2 missing index on `visits.pet_id`, D3 `LIKE '%value%'` search. All three defects and the natural owner full scan were detected; the two replayable index fixes were verified IMPROVES (0.131 and 0.028 after/before) with Seq Scan → Index Scan; one was accepted.
- Found: E2E-1 critical, the worker writes `orm_changes` as `{kind, text}` while `qopt-api` and the data dictionary expect `{type, target, snippet}`, so every detected N+1 answers 500 on the problem, suggestion and verification endpoints; E2E-2 replay refuses Hibernate 7 shapes `fetch first ? rows only` and `= any (?)`; E2E-3 the parameter shape is taken only from the latest execution; E2E-4..7 minor UI and text issues (empty pane on error, "Workload: null", duplicate index suggestions, texts).
- Local state kept for the owner: projects 1-4, test account `qa.tester@example.org` (password in `private/qa-tester-password.txt`), container `petclinic-pg` with databases `petclinic` and `petclinic_d2`, dumps in `docker/snapshots/`, PetClinic branch `qopt-e2e-test` (tags per defect), videos and raw screenshots in `private/e2e-petclinic-2026-11-27/`.
- Files: `docs/testing/e2e-petclinic-2026-11-27/**`, `LOG.md`.
- Next: fix E2E-1 with a test that reads a worker-written N+1 recommendation through `qopt-api`; then E2E-2 and E2E-3 in `qopt-replay`; rerun D1 to verify the N+1 fix.
- Open questions: is a baseline variation limit of 10 % right for local runs (INCONCLUSIVE with 10 and 20 runs on a laptop, IMPROVES with 30 and 40)? Belongs to Exp.2.
- Update 2026-11-30: the report is committed with the status of the fixes (E2E-1 to E2E-5 and E2E-7 merged in PRs 224-227, E2E-6 in PR 228) and `manual-check-2026-11-30.md`, the steps for checking them on the local stack (the IntelliJ services run `fix/ui-error-state-and-texts`, database at V19).

## 2026-11-30 - review role (plan update after the manual recheck)
- Done:
  - `PLAN.md`: two items marked done that were finished earlier (JSON API, B12 follow-up PR #193); the E2E-6 status set to PR #228.
  - New section "Next engineering phase": T1 to T4 with scope and order, and two defects found during the owner's manual recheck (roles of an existing user cannot be changed; empty no-suggestion reason for a leading-wildcard `LIKE`).
- Checked by hand on the local stack:
  - E2E-1: problem and suggestion 3 answer 200.
  - N+1 is detected on a new project fed by PetClinic run from IntelliJ.
  - The N+1 verification is still refused (T1).
- Files: `PLAN.md`, `LOG.md`.
- Next: T1 and T4, then the two defects, then T2 and T3.
- Open questions: whether the BA document was sent by 2026-10-30; the item in `PLAN.md` is still open.

## 2026-11-30 - coding role (T1: replay of N+1 suggestions)
- Done: branch `feat/n-plus-one-replay`, ADR 0035. The verification job no longer refuses `N_PLUS_ONE_FIX`:
  - `SnapshotReplayRunner` maps the stored fix to `Verifier.verifyNPlusOne`: child statement = `before_sql`; parent statement = most frequent text and shapes of the parent fingerprint of the problem's latest detection (`ReplaySpecs`); batch statement = the stored `IN ({ids})` template as `= any (?)`, the form Hibernate sends for `@BatchSize` on PostgreSQL; batch size = `orm_fix_recommendation.batch_size`. Refused with the worker's own note when it stored no after-variant, and when no parent statement was recorded.
  - `qopt-replay`: `NPlusOneChange.ParentKey` (label or foreign key); the foreign key is resolved on the copy (referenced column, else the parent table's single-column primary key, else refused) and the id is read by table and column from the result metadata, because PetClinic's pets statement returns `p1_0.id` and `t1_0.id`. `NPlusOneWorkload` sends batches of at most the batch size.
  - Latency: the worker now applies `verification_run.latency_ms` (it used 0 and ignored the column shown under "Conditions"); `qopt-api` stores `qopt.verification.n-plus-one-latency-ms` (`QOPT_VERIFICATION_N_PLUS_ONE_LATENCY_MS`, default 0) for N+1 suggestions and 0 for index suggestions.
  - Evidence: `batch_form` = `ANY_ARRAY`; `evidence.nPlusOne` (batch form and size, latency per statement, representativeness of the parent statement, replayed requests, statements per request before and after).
  - "Queries per request" (`VariantStats.queriesPerRequest`) is per replayed request (one workload execution divided by its parameter sets); before it was the average per measured run, which grew with the repetitions. Contract 0.5.1 (text only), CHANGELOG; the SPA formats the value with at most one decimal.
- Tests: `WorkloadExecutionTest` (batches of the given size in both forms, key column by table with repeated labels), `ChangeValidationTest`, `ReplayIT.nPlusOneParentKeyFromTheForeignKeyWhenLabelsRepeatAndBatchesOfTheGivenSize` (PostgreSQL 18), `SnapshotReplayRunnerTest` (mapping and refusals), worker `NPlusOneVerificationIT` (the spike-shaped PetClinic owner list stored as ingest stores it, the worker's analysis writes the fix, the job replays it on a dump of the same database to DONE with `ANY_ARRAY`, latency 0.2 ms applied, 1 + pets statements per request before and 2 after, same ids and rows), `VerificationRulesTest` (statements per request), `WorkerWrittenNPlusOneIT` and `VerificationApiIT` (stored latency per kind), `format.test.ts`.
- Observed, not a result: with latency 0 in this container the first replay of the pets/visits pair (4 owners, batches of 2) was INCONCLUSIVE (ratio 0.86, interval 0.70-1.05, baseline variation 17.5 %); the existing ReplayIT case with 0.2 ms per statement was IMPROVES (ratio 0.73). The N+1 effect depends on the latency model; ADR 0035 and the evidence say which one was used.
- Files: `qopt-replay/src/main/java/.../{NPlusOneChange,Verifier}.java`, `.../workload/NPlusOneWorkload.java`, replay tests, `qopt-replay/README.md`, `qopt-worker/.../verification/{ReplaySpec,ReplaySpecs,SnapshotReplayRunner,VerificationRepository,VerificationWorker}.java`, worker tests, `qopt-api/.../verification/{persistence/QueuedRun,persistence/VerificationRunEntity,service/VerificationService}.java`, `qopt-api/.../config/OpenApiConfig.java`, `application.yml`, API tests, `docs/api/{openapi.yaml,CHANGELOG.md}`, `qopt-web/src/{shared/lib/format.ts,shared/lib/format.test.ts,widgets/verification-result/VerificationResultView.tsx,shared/api/schema.gen.ts}`, `docs/decisions/0035-replay-of-n-plus-one-suggestions.md`, `docs/database/design.md`, `PLAN.md`, `LOG.md`.
- Next: T4 (loop-closing evidence per problem type). Owner: rerun the N+1 verification of D1 on the local stack (it should be DONE now) and note the latency setting used.
- Open questions: which per-statement latency the evaluation (Exp. 2) should use; no measured value of the owner's deployment exists.
## 2026-11-30 - coding role (defect E2E-6: one index suggestion for several problems)
- Done: branch `fix/one-recommendation-per-index`. The owner chose option B on 2026-11-30: one recommendation per index, linked to every problem it addresses, not grouping in the read model (ADR 0034).
  - Database, `V20__one_index_recommendation_per_ddl.sql`:
    - new table `recommendation_problem` (append-only: `svc_worker` SELECT, INSERT; `svc_api` SELECT);
    - new column `recommendation.merged_into_id`;
    - `svc_worker`'s table-wide UPDATE on `recommendation` becomes column UPDATE (problem_id, summary, before_sql, status), so no service can set `merged_into_id`;
    - `v_recommendation_overview` gets `merged_into_id`;
    - existing copies are merged: one survivor per project and DDL (decided first, then verified, then the oldest), the others keep their evidence and point to the survivor;
    - the survivor and every single index recommendation get the new key `sha256("CREATE_INDEX\n" + DDL)`.
    - Reference DDL, grants, the data dictionary (regenerated) and `DatabasePrivilegesIT` were changed with it.
  - Worker: the key of a `CREATE_INDEX` recommendation no longer contains the problem key. `saveRun` stores one recommendation per DDL with the most expensive problem of the run as primary (its statement is the replayed `before_sql`) and links the other problems. The primary problem and the statement move together when the order changes.
  - API, contract 0.5.0:
    - `problemIds` on `SuggestionSummary` and `Suggestion`;
    - `mergedIntoId` on `Suggestion`;
    - a problem lists its own and its linked suggestions;
    - merged duplicates are left out of lists and problems, but still open by id;
    - `startVerification` and `decide` answer 409 `SUGGESTION_MERGED` for a merged duplicate (new code in `ErrorCode`, contract, errors page, changelog);
    - each read of suggestions sends one more statement (the links), still a constant number.
  - Web:
    - the suggestion card says "Also addresses N other problems" with links;
    - the suggestion list adds "and N more" to the problem;
    - the result page of a merged duplicate shows I-12 with a link instead of the decision panel;
    - the UX specification (SCR-06, SCR-10, I-12) was changed with it.
- Tests:
  - `IndexRecommendationMergeMigrationIT`: V19 -> V20, decided survivor, verified-then-oldest rule, links, keys, other kinds untouched;
  - `PetClinicAnalysisIT`: new test for one index and two problems, with the primary moving on rerun; the spike now has 2 recommendations instead of 3, because both owner scans share one index;
  - `OneIndexSuggestionApiIT`: list, both problems, 409 for a merged duplicate;
  - statement counts, `EntityMappingIT` and the unit tests were updated;
  - examples: only the new fields were added to the recorded files, and times and references were kept;
  - new Vitest cases for the card and the merged result.
- Checked:
  - `./mvnw -pl qopt-service-commons,qopt-migrate install` with the migration ITs, `DatabasePrivilegesIT` and `SchemaMatchesDocumentationIT`;
  - `./mvnw -pl qopt-worker verify` (184 unit, 38 integration tests, coverage);
  - `./mvnw -pl qopt-api verify` (249 unit, 330 integration, 12 example tests). In one of the runs `PlatformSessionsIT.endsEverySessionOfTheAccountAndNoOther` failed once (204 instead of 200); alone it passed 3 of 3 runs. It does not touch suggestions; recorded as flaky;
  - `docs/database/run_all.sh` on PostgreSQL 18: all checks passed;
  - `qopt-web`: Vitest, ESLint, `tsc -b`, Prettier, `api:check`, Playwright on the demo build (199 passed).
- Not checked: the owner's live stack. After V20 the local project 2 keeps suggestion 6 (ACCEPTED) and merges 5 into it; project 3 keeps 12 (VERIFIED) and merges 7, 8 and 11; projects 1 and 3 merge their duplicate owner indexes.
- Limitation (ADR 0034): a verification replays only the statement of the primary problem.
- Files: `docs/decisions/0034-one-index-recommendation-for-several-problems.md`, `qopt-migrate/.../V20__one_index_recommendation_per_ddl.sql`, `IndexRecommendationMergeMigrationIT.java`, `DatabasePrivilegesIT.java`, `docs/database/{sql/02_schema.sql,sql/04_views.sql,sql/05_grants.sql,data-dictionary.md,tools/gen_data_dictionary.py}`, `qopt-worker/.../analysis/{Recommendation,AnalysisRepository}.java`, `PetClinicAnalysisIT.java`, `qopt-service-commons/.../error/ErrorCode.java` and test, `qopt-api` suggestion and verification packages with their tests, `docs/api/{openapi.yaml,CHANGELOG.md,reference/errors.md,examples/}`, `docs/backend/architecture.md`, `qopt-web/src/...` (card, details, list, result view, messages, mocks, schema) and tests, `docs/ux/ux-specification.md`, `PLAN.md`, `LOG.md`.
- Next: the owner reviews the pull request and applies V20 locally. Thesis: state the single-statement replay as a limitation.
- Open questions: none.

## 2026-11-30 - review role (review and merge of the open pull requests)
- Done: merged #229 and #230 (Dependabot, CI green), #231 (E2E report; screenshots checked: access keys blurred or shown as the last four characters, names as initials, passwords only in `private/`), #232 (plan; `LOG.md` conflict resolved). #228: CI `java` failed in `LogicScriptsTest`; fixed on the branch together with two more failures found by running the integration tests: `05_grants.sql` appends the grants of V20 like those of V15 and V16 (the in-place edit broke the rule that the script holds the migrations' grants), `LogicScriptsTest` expects 04 = V11 with the overview of V20, `DatabaseRulesIT` no longer writes `kind` as the worker (V20 narrowed its UPDATE), `EntityMappingIT` creates its own linked problem instead of depending on `OneIndexSuggestionApiIT` running first.
- Checked: `./mvnw -pl qopt-service-commons,qopt-migrate,qopt-worker,qopt-api install`: commons 101, migrate 13 + 235, worker 184 + 38, api 249 + 330 tests; the only failures were `EntityMappingIT` (fixed, rerun green) and `ReplayIT.indexVariantPrefixLikeWithTextPatternOps` (cgroup v1 of this container, known).
- Not merged: #211 (Maven group update): moves jqwik to 1.10, against the pin in `pom.xml`, and Spring Boot to 4.2 with springdoc 3.2.1 (Jackson 3 in swagger-core); needs its own branch and the full CI set.
- Files: `docs/database/sql/{04_views,05_grants}.sql`, `LogicScriptsTest.java`, `DatabaseRulesIT.java`, `EntityMappingIT.java`, `PLAN.md`, `LOG.md`.
- Next: owner decides on #211 (ignore jqwik 1.10 in `.github/dependabot.yml`, separate Spring Boot 4.2 upgrade).
- Open questions: none.

## 2026-11-30 - coding role (scripts account added by an administrator was refused)
- Found while running T4 end to end: the setup of `docs/api/guides/getting-started.md` (an administrator adds a user, its e-mail goes into `QOPT_SCRIPTS_ACCOUNT_EMAIL`) cannot work. `addUser` links the new account to its own Keycloak user at once, and `AccountSignIn` took the scripts account only while it was unlinked, so every bearer call answered 401 ("linked to another subject"). Only an account written by SQL worked, which is what `BearerTokenIT` used.
- Done: branch `fix/scripts-account-created-by-api`, ADR 0037. For tokens issued to `qopt-scripts`, the configured account is used whatever its link; an existing link is kept, an unlinked account is still linked to the service account on first use. Browser sign-in is unchanged. `authentication.md` sequence diagram text updated.
- Tests: `AccountSignInTest` (linked account used, link kept), `BearerTokenIT.aScriptTokenActsAsItsAccountAlsoWhenAPersonIsLinkedToIt` (Keycloak); full `qopt-api` verify (see pull request).
- Files: `qopt-api/.../user/service/AccountSignIn.java`, `AccountSignInTest.java`, `BearerTokenIT.java`, `docs/api/guides/authentication.md`, `docs/decisions/0037-scripts-account-linked-to-a-person.md`, `PLAN.md`, `LOG.md`.
- Next: T4 continues with this fix merged into its branch.
- Open questions: none.

## 2026-11-30 - coding role (item 4: no-suggestion reason for a full scan)
- Found: `IndexAdvisor` already returned a reason when it proposed no index, but nothing stored it, and the API documented `noSuggestionReason` as "reserved; always null"; a contains search (`'%value%'`, project D3) fell into the generic "no equality, range or prefix LIKE predicate" case anyway, because the advisor never looked at leading wildcards.
- Done: branch `fix/no-suggestion-reason`, ADR 0040 (first numbered 0039, renumbered because the attribution check took 0039). Migration `V21__full_scan_no_suggestion_reason.sql` adds `full_scan_evidence.no_suggestion_reason` (security checklist in the file: evidence stays append-only, no values in the text, table grants cover the column); reference DDL, generator and data dictionary changed with it. The worker counts leading-wildcard executions per parameter (`LikeShapes`), names them in the reason, and stores the reason of every full scan without an index. `qopt-api` serves it as `noSuggestionReason` while the problem has no suggestion. Contract 0.6.1 (text only; numbered after 0.6.0 of #239).
- Tests: `IndexAdvisorTest` (contains search named, a prefix execution still wins), `PetClinicAnalysisIT.aContainsSearchIsAFullScanWhoseReasonForNoIndexIsStored` (PostgreSQL 18 with the PetClinic copy), `ProblemsApiIT.aFullScanWithoutSuggestionServesTheReasonOfItsDetection`, `SchemaMatchesDocumentationIT` and the migration tests (see pull request).
- Files: `qopt-migrate/.../V21__full_scan_no_suggestion_reason.sql`, `docs/database/{sql/02_schema.sql,data-dictionary.md,tools/gen_data_dictionary.py}`, `qopt-worker/.../analysis/{IndexAdvisor,AnalysisRepository,AnalysisService,Problem}.java`, worker tests, `qopt-api/.../problem/{persistence/FullScanEvidenceEntity,service/ProblemDetails,service/ProblemService,web/ProblemMapper}.java`, `ProblemsApiIT.java`, `OpenApiConfig.java`, `docs/api/{openapi.yaml,CHANGELOG.md}`, `qopt-web/src/shared/api/schema.gen.ts`, `PLAN.md`, `LOG.md`.
- Next: T2 (scenario documents, ADR 0026).
- Open questions: none.
## 2026-11-30 - coding role (item 3: role changes for an existing user)
- Done: branch `feat/change-user-roles`, ADR 0038, contract 0.6.0. New operation `setUserRoles` (`PUT /users/{userId}/roles`, `{"roles": [...]}`), ADMINISTRATOR only; `PATCH /users/{userId}` stays deactivation only, so its clients need no change. Rules: at least one role (V-14); the own account keeps ADMINISTRATOR (409 `OWN_ACCOUNT`); the same set again writes nothing; when the set changes, the user's sessions end after commit (a session keeps the authorities of its sign-in), a bearer token gets the new roles on its next request. No migration: `qopt_api` already had `INSERT` and `DELETE` on `user_role`, and the audit trigger records each change with the acting administrator.
- SPA: "Change roles" on every row of SCR-13, dialog with the role checkboxes preselected, I-13 and I-14 (UX specification), mock handler, `put` in the API client.
- Tests: `UserAdministrationTest` (change and sessions, same set, own account, unknown id), `UsersApiIT` (replacement and audit rows, own account, validation, 404, 403 for other roles), `ProjectAndUserRoleMatrixIT` (new row), `OpenApiContractIT` (27 operations), `RolesTableTest` (now reads PUT and DELETE rows), `ApiExamplesIT` (two captured examples), SPA `UsersPage.test.tsx` and the mock contract test.
- Files: `qopt-api/.../user/{persistence/UserAccountEntity,service/UserAdministration,web/UserController,web/dto/UserRolesRequest}.java`, `OpenApiConfig.java`, API tests, `qopt-service-commons/.../error/ErrorCode.java`, `docs/api/{openapi.yaml,CHANGELOG.md,README.md,strategy.md,examples/setUserRoles/*,guides/authentication.md,guides/overview.md,reference/errors.md}`, `qopt-web/src/{shared/api/client.ts,shared/api/types.ts,shared/api/schema.gen.ts,shared/config/messages.ts,entities/user/*,features/manage-users/*,pages/admin/*,mocks/handlers.ts,mocks/contract.test.ts}`, `docs/ux/ux-specification.md`, `docs/decisions/0038-changing-the-roles-of-a-user.md`, operation counts in `README.md`, `CONTEXT.md`, `docs/backend/criterion-status.md`, `docs/testing/strategy.md`, `PLAN.md`, `LOG.md`.
- Next: item 4 (no-suggestion reason for a leading-wildcard LIKE).
- Open questions: none.
## 2026-11-30 - review role (T4: loop-closing evidence on PetClinic)
- Done: branch `feat/loop-closing-evidence`. `docs/experiments/loop-closing/`: scripts (`platform.sh` starts the compose infrastructure and the services from their jars, `petclinic.sh` builds PetClinic `500158f` with the starter and loads the scaled data, `load.sh` the request mix of the manual test, `loop.sh` every step through the web API with the `qopt-scripts` token), raw results per step and run, and the report (`README.md`, experiment template).
- Results (2026-11-30, one cloud container, 4 CPUs):
  - full scan: 2 problems, 1 index suggestion, IMPROVES with 20 runs (ratio 0.0187, 0.0172-0.0203, variation 5.3 %), accepted, index created, new copy, both problems NOT_DETECTED;
  - N+1 at latency 0: INCONCLUSIVE three times (20, 20 and 40 runs; ratios 0.62, 0.71, 0.68 with intervals below 0.85; baseline variation 13.7-42.2 % above the 10 % limit); not accepted, not applied;
  - N+1 at the 0.2 ms model: IMPROVES with 20 runs (ratio 0.56, 0.52-0.60, variation 9.2 %), accepted, batch size 32 applied, NOT_DETECTED after the 2-minute window. Queries per request 4.0 to 2.0.
- Found and fixed on the way (separate commits, ADRs): every analysis read all recorded statements, so a fixed N+1 never became NOT_DETECTED (analysis window, ADR 0036, `QOPT_ANALYSIS_WINDOW`, default 24 h as a proposal); the documented scripts account was refused with 401 (ADR 0037, PR 237).
- Tests: `PetClinicAnalysisIT.aFixedNPlusOneIsNotDetectedOnceItsStatementsLeaveTheAnalysisWindow`, `AnalysisPropertiesTest`; worker and API unit tests adapted to the window; full `qopt-worker` and `qopt-api` verify (see pull request).
- Files: `qopt-worker/.../analysis/{AnalysisProperties,AnalysisRepository,AnalysisService}.java`, `qopt-worker.yml`, worker tests, `WorkerWrittenNPlusOneIT.java`, `docs/decisions/0036-analysis-window.md`, `docs/experiments/loop-closing/**`, `PLAN.md`, `LOG.md`.
- Next: item 3 (role changes for an existing user).
- Open questions: which per-statement latency Exp. 2 uses (no measured value exists); the 24 h default of the analysis window is a proposal.

## 2026-11-30 - coding role (T2: verification scenario documents, stage 1)
- Done: branch `feat/scenario-documents`, ADR 0026 amendment. New module `qopt-scenario` (Java 17, no Spring): `scenario.schema.json` (JSON Schema 2020-12, version 1: snapshot file, index or N+1 change, measurement, synthesis, container and verdict settings, defaults of ADR 0005 and ADR 0006, unknown members refused); `ScenarioReader` validates a document with `networknt/json-schema-validator` (Jackson 2 inside this module only) and resolves it into the settings of qopt-replay and qopt-verdict; `ScenarioRunner` and the command line `validate|run` (executable jar) run it with the same `Verifier` as the verification job and write a result document with the SHA-256 of the scenario, the verdict, every run time and the evidence. The worker stores the scenario of each verification in `evidence.scenario` (`ScenarioExport`), so a stored verdict can be rerun headless. User documentation and two examples in `docs/scenarios/`.
- Found on the way: the first index example used `like ? escape ?`; the runner refused it ("1 placeholders but 2 parameter shapes"), because since PR #193 the collector records Hibernate's `escape '\'` as a literal. The example now has the recorded form.
- Tests: `ScenarioReaderTest` (defaults, every member, examples, label and IN-list form, refusals of the schema and of the engine), `ScenarioCommandTest` (exit codes), `ScenarioRunIT` (both examples run headless on PostgreSQL 18 through the command line), `NPlusOneVerificationIT` and `VerificationWorkflowIT` (the stored scenario is valid and resolves to the replayed change).
- Build and CI: module in the parent, the coverage aggregate, the Java 17 library lists (`libraries-jdk17` job and its change filter, `check-class-versions.py`, README).
- Files: `qopt-scenario/**`, `pom.xml`, `qopt-coverage/pom.xml`, `qopt-worker/{pom.xml,.../verification/ScenarioExport.java,.../verification/VerificationRepository.java}`, worker tests, `docs/scenarios/**`, `docs/decisions/0026-verification-scenario-documents.md`, `docs/database/design.md`, `.github/workflows/ci.yml`, `scripts/checks/check-class-versions.py`, `README.md`, `docs/testing/README.md`, `PLAN.md`, `LOG.md`.
- Next: T3 (AI assistant, ADR 0027, Could); T2 stage 2 stays open in PLAN.md.
- Open questions: none.
## 2026-11-30 - coding role (attribution check)
- Done: on the owner's request, a check that blocks the merge of a pull request with attribution to AI tools
  (AGENTS.md, "Commits and branches"; ADR 0039). `scripts/ci/check_attribution.py` checks title, description, commit
  authors, committers and messages, comments and reviews, and added lines (thesis, university rules, AGENTS.md exempt);
  `.github/workflows/attribution.yml` runs it on pull request, comment and review events and sets the commit status
  `attribution`. 13 unit tests. Tried on real pull requests: #198 passes; #233 fails on merge commit 3ab985c, whose
  author and committer is an AI tool (not made by the coding role; it appeared on the branch on 2026-11-30).
- Files: `scripts/ci/check_attribution.py`, `scripts/ci/test_check_attribution.py`,
  `.github/workflows/attribution.yml`, `docs/decisions/0039-attribution-check-on-pull-requests.md`,
  `docs/testing/README.md`, `LOG.md`.
- Next: after the merge, branch protection of `main` requires the status `attribution`; open pull requests need a
  manual run (workflow `attribution`, input `pr`) or a new push to get the status.
- Open: `main` has ten older commits whose author is an AI tool; they stay (no history rewrite).

## 2026-11-30 - coding role (git identity of agent sessions)
- Found: the commits with an AI tool as author and committer (since 2026-11-25, UTC timestamps, SSH-signed and shown as
  verified for that tool's GitHub account) come from cloud agent sessions, not from the local machine: the local git
  config and every local worktree use the owner's identity.
- Done: shared `.claude/settings.json` with `attribution` switched off (commit trailer, pull request footer, session
  link) and `env` setting `GIT_AUTHOR_*`/`GIT_COMMITTER_*` to the owner's GitHub no-reply address; rule added to
  AGENTS.md. On the owner's request the nine commits of open pull request #241 were rewritten to the owner's identity
  (same tree, messages and dates) and the footer was removed from its description; older commits on `main` stay.
- Not verified: whether cloud sessions apply `env` to the author of their commits; the next cloud commit shows it.
  If not, the same variables go into the cloud environment's settings (owner).
- Files: `.claude/settings.json`, `AGENTS.md`, `LOG.md`.

## 2026-11-30 - coding role (attribution check on a hosted runner)
- Done: the job of `.github/workflows/attribution.yml` runs on `ubuntu-latest` instead of the self-hosted runners; it
  takes seconds and its status waited 10-20 min behind full CI runs. Public repository, so hosted minutes are free.
- Files: `.github/workflows/attribution.yml`, `docs/testing/README.md`, `LOG.md`.
- Also in this pull request: two ADRs were numbered 0039 on `main` (no-suggestion reason, merged first, and the attribution check, cited by AGENTS.md, its workflow and script). The no-suggestion ADR is renumbered to 0040, which needs fewer references changed.

## 2026-11-30 - coding role (T3: AI assistant, stage 1 against a recorded provider)
- Done: branch `feat/assistant-stub`, ADR 0027 amendment, migration V22. The owner asked for T3 against a stub, so no model is called and no key is needed. In `qopt-worker`, package `assistant`: provider interface `AssistantClient` with the provider `recorded` (answers are files named by the prompt's SHA-256; a prompt without a file has no answer); `AssistantPrompt` (statement with placeholders, scanned table and estimate, scan filter, no-suggestion reason, endpoint, code location; no values, no rows); `AssistantAnswer` (format check: INVALID; single `CREATE INDEX` on the scanned table or single `SELECT`/`WITH` without writing keywords: UNSAFE); `AssistantRepository` (answers, candidates as recommendations with origin ASSISTANT, status UNVERIFIED, summary "Generated, unverified ...", links; an index equal to an existing one is linked, not duplicated); `Assistant` runs after every analysis when `QOPT_ASSISTANT_ENABLED=true`, at most 5 problems per project and run, each prompt once. Off by default.
- Migration V22: `assistant_answer` and `assistant_recommendation`, evidence (worker SELECT, INSERT; API SELECT; no UPDATE or DELETE), checklist in the file; reference DDL, grants, `security.md`, generator and data dictionary (regenerated from `run_all.sh` on PostgreSQL 18, which passed); `DatabasePrivilegesIT` decisions.
- Found on the way: the analysis read model (`v_problem_list`) is readable only by the owner, so the assistant has its own query over the tables the worker may read; it stores a recorded statement text as `before_sql`, as the detector does, so a verification finds the executions.
- Tests: `AssistantAnswerTest` (format, unsafe candidates, literals), `AssistantPromptTest` (content, stable hash, summary label), `AssistantIT` (PetClinic analysis copy: one recorded answer with the detector's index and a rewrite, one prompt without answer, second run asks nothing), migration tests (see pull request).
- Files: `qopt-worker/.../assistant/*`, `qopt-worker/.../analysis/StatementRow.java` (`known()` public), `qopt-worker.yml`, worker tests, `qopt-migrate/.../V22__assistant_answers.sql`, `DatabasePrivilegesIT.java`, `docs/database/{sql/02_schema.sql,sql/05_grants.sql,security.md,data-dictionary.md,tools/gen_data_dictionary.py}`, `docs/decisions/0027-ai-assistant-behind-the-verification-gate.md`, `PLAN.md`, `LOG.md`.
- Not done (T3 stage 2 in PLAN.md): a real provider and its key (owner's decision), token budget, result-equivalence check for rewrites (rewrites stay unverifiable: the job refuses QUERY_REWRITE), origin in the API and the web interface.
- Open questions: which provider, if any, the thesis uses for B3; recorded answers from it would make Exp. 3 repeatable.

## 2026-11-30 - writing role (shorter adaptive UI documentation)
- Done: `AGENTS.md`: branch names must not name the tool or agent (owner request); this work moved to branch `docs/shorten-adaptive-ui-docs`. `docs/adaptive-ui/README.md` shortened from 183 to about 125 lines for human readers: shorter prose, compact tables, one results paragraph (final Linux run of 2026-11-25), shorter limitations. Breakpoints, screenshots, Figma node ids and the anchor `#where-each-requirement-is-met` (linked from `docs/ux/figma.md`) are kept. Dropped details remain in git history and `LOG.md`. `docs/testing/README.md` shortened from 142 to 90 lines the same way: merged rows of the command table, CI as a table and short list, shorter system test and quality gates; the SonarQube gate is now named as a step of `java` (there is no `sonar` job) and the scans are marked as non-blocking (`continue-on-error`), as in `ci.yml`.
- Then shortened, keeping every numbered section and linked heading: `docs/testing/strategy.md` 315 -> 264, `docs/frontend/README.md` 159 -> 128, `docs/backend/architecture.md` 417 -> 368, `criterion-status.md` 57 -> 55, `deployment.md` 499 -> 403, `keycloak.md` 200 -> 136, `observability.md` 256 -> 211 lines. Stale statements corrected against the sources: no `sonar` CI job (SonarQube is a step of `java` on `main`), `mutation`/`dependency-scan`/`image-scan` run nightly, scans run with `continue-on-error`; strategy known gaps (N+1 replay exists since ADR 0035, system test exists); frontend intro (production build calls `qopt-api`), breakpoints per ADR 0014, no DRAFT mark in `openapi.yaml`; Keycloak variable names `QOPT_OIDC_ISSUER_URI`/`QOPT_KEYCLOAK_URL` (no `QOPT_KEYCLOAK_REALM`), Swagger routes on the proxy; Grafana roles `grafana-admin`/`grafana-viewer` in claim `grafana_roles`, observability items 4 and 5 done.
- Files: `docs/adaptive-ui/README.md`, `docs/testing/{README,strategy}.md`, `docs/frontend/README.md`, `docs/backend/{architecture,criterion-status,deployment,keycloak,observability}.md`, `AGENTS.md`, `LOG.md`.
- Next: none.
- Then `docs/backend/criterion-status.md` refreshed against GitHub Actions (owner request): evidence now names CI runs on the self-hosted runner. Findings: SonarQube gate in CI is ERROR (reliability E, 13 bugs; security D, 11 vulnerabilities; coverage 93.3 %), unlike the B15 local run; `secret-scan` reports 26 gitleaks findings on every run; nightly Trivy finds 2 HIGH, Dependency-Check fails without `NVD_API_KEY`, so licences and npm audit are skipped; all of these are non-blocking (`continue-on-error`). `deploy` pushes images to GHCR but skips Coolify (secrets not set). The last three `ci` runs on `main` failed (`system` twice, `IngestIT.rotatedKeyIsRefusedRightAfterTheEvent` once), not analysed. Also noticed: the header comments of `ci.yml` still say a 70 % JaCoCo gate, the root `pom.xml` has 80 %.
- Analysed the red `ci` runs on `main`: (1) `system` fails on every run on runner `hetzner-ci-2` since 2026-11-29 because host port 127.0.0.1:28190 (PostgreSQL of port base 28188) is already allocated on the shared host; passes on `hetzner-ci`. (2) `IngestIT.rotatedKeyIsRefusedRightAfterTheEvent` asserts 3 `ingest_batch` rows, but each `await()` poll with the old key before the rotation event is consumed is accepted and writes a row (4 in the failed run): test timing, not a product defect. Recorded in `criterion-status.md` section 3.
- Open questions: who fixes the SonarQube and scan findings before `TODO(ci-scans)` is lifted; owner frees port 28190 on the CI host (or the coding role makes `system-test.sh` pick free ports); coding role fixes the `IngestIT` row count.

## 2026-11-30 - coding role (replayable primary problem of an index, ADR 0041)
- Found: the CI system test failed on `main` (seen on PR 243, the first run of `system` since PR 228): the verification of the owners index ended REFUSED ("1 placeholders but 2 parameter shapes"). Since ADR 0034 (E2E-6) the list and the count statement share one index recommendation, and its primary problem was the list statement (more time), whose recorded executions carry a shape for the masked ESCAPE literal. Before, the count statement had its own recommendation and the verification was DONE. The `system` job did not run on PR 228, so the regression reached `main`.
- Done: branch `fix/replayable-primary-problem`, ADR 0041 (amends 0034). `AnalysisRepository.saveRun` takes as primary problem of each DDL the draft with the largest total time among those whose statement is replayable, else among all; `replayable` compares the placeholders (`ColumnInference`) with the shapes of the most frequent recorded execution, as `ReplaySpecs` and `ParameterSynthesizer.plan` do. No migration: the next analysis run moves the primary through the upsert.
- Tests: `PetClinicAnalysisIT` asserts the count statement as the replayed statement and `replayable` for both statements; full `qopt-worker` verify.
- Files: `qopt-worker/.../analysis/AnalysisRepository.java`, `PetClinicAnalysisIT.java`, `docs/decisions/0041-replayable-primary-problem-of-an-index.md`, `docs/decisions/0034-one-index-recommendation-for-several-problems.md`, `LOG.md`.
- Fix after the full CI run: `qopt-api`'s `WorkerWrittenNPlusOneIT` loads the worker's analysis classes without their dependencies and failed with `ClassNotFoundException: ParamShape`; `qopt-api/pom.xml` now has `qopt-replay` (brings `qopt-protocol`) in test scope. The test and `ArchitectureTest` pass locally.
- Next: PR 243's `system` job turns green once this is merged and PR 243 takes `main`.
- Open questions: none.

## 2026-11-30 - coding role (T2 stage 2: stored scenario versions)
- Done: branch `feat/scenario-versions` (on top of `feat/assistant-stub`, PR 250, because both add a migration), ADR 0042, amendment of ADR 0026, migration V23, contract 0.7.0.
- Decisions (ADR 0042): a version belongs to one suggestion, not to a project, and must describe that suggestion's change (kind, index DDL and replayed statement, or child and parent statement, parent key, batch form and size of an N+1 fix); editable are name, measurement, synthesis, container and verdict settings, parameter shapes and fixed values. Otherwise a verdict could be stored for a change other than the suggestion's, and any user who may verify could run arbitrary DDL in the replay container. The draft to edit is the scenario of the suggestion's newest finished verification, which the worker already stores (stage 1); generating one in the API would have copied the worker's mapping. The web interface edits JSON, validated by the API with the same reader as the command line, instead of a form generated from the schema (no new library).
- Migration V23: `scenario_version` (append-only: API SELECT, INSERT; worker SELECT; checklist in the file) and `verification_run.scenario_version_id` (composite foreign key with `recommendation_id`, so a job can only reference a version of its own suggestion); reference DDL, grants, `security.md`, design 3.4 (the five `jsonb` columns, including `assistant_answer.answer` of V22, which was missing there), generator and data dictionary regenerated from `run_all.sh` on PostgreSQL 18 (passed).
- API: `listScenarios`, `createScenario` (422 `INVALID_SCENARIO` with `scenarioErrors`), `startVerification.scenarioVersionId` (runs, warm-ups, seeds and latency copied from the version), `conditions.scenarioVersionId`; `neutralLower`, `neutralUpper` and `cvLimit` of a result are now the values the verdict used. The classes live in the `verification` feature (the architecture test allows a feature to use only its own persistence). `qopt-api` depends on `qopt-scenario` without Testcontainers.
- Worker: a job with a version replays the version's document with the registered copy, after `SnapshotReplayRunner.differences` found no difference to the derived change (else REFUSED with the difference); the evidence holds the scenario it ran and `scenarioVersionId`.
- Web: Verify form with "Scenario" (default settings or a stored version), "Edit scenario" (JSON editor, server messages as a list, "No draft yet" without a verification); runs per variant come from the version when one is selected. Found and fixed while testing: selecting a just-stored version before the refreshed list had its option fell back to the default.
- Tests: `ScenarioApiIT` (6), `ApiExamplesIT` (new examples recorded), `OpenApiContractIT` (29 operations), `EntityMappingIT`, `SnapshotReplayRunnerTest` (5 new), `VerificationWorkflowIT` (a stored version replayed with its settings; a version with another index REFUSED), `VerifyPage.test.tsx` (3 new), mock contract test (6 new entries); full `qopt-migrate`, `qopt-api` and web suites passed (worker: see pull request).
- Files: `qopt-migrate/.../V23__scenario_versions.sql`, `DatabasePrivilegesIT.java`, `LogicScriptsTest.java`, `docs/database/**`, `qopt-api/.../verification/**`, `ContractSchemas.java`, `OpenApiConfig.java`, `ErrorCode.java`, `docs/api/**`, `qopt-worker/.../verification/{ReplaySpec,ReplaySpecs,SnapshotReplayRunner,ScenarioExport,VerificationRepository}.java`, `qopt-worker/pom.xml`, `qopt-web/src/{features/start-verification,entities/verification,mocks,shared/api}/**`, `docs/ux/ux-specification.md`, `docs/scenarios/README.md`, `docs/decisions/{0026,0042}-*.md`, `PLAN.md`, `LOG.md`.
- Not done (T2 stage 3 in PLAN.md, Could): parameter rules per column, a scenario generated without a verification, a form generated from the schema. The Figma frames of SCR-07 do not show the scenario select and editor.
- Open questions: whether Exp. 2 should store its settings as scenario versions, so that the platform shows them as the conditions of each run.
## 2026-11-30 - coding role (CI on two self-hosted runners)
- Done: a second runner (`hetzner-ci-2`, separate server, same label) is online. The heavy jobs of `ci.yml`
  (`libraries-jdk17`, `system`, `mutation`, `dependency-scan`, `image-scan`) now need only `changes` instead of
  `changes, java, web`, so they run on one runner while `java` runs on the other. Header comment of `ci.yml` and
  `docs/testing/README.md` updated (also removed a stray duplicated comment line).
- Trade-off: a failing `java` no longer skips the heavy jobs; the run still fails and deploy still waits for it.
- Files: `.github/workflows/ci.yml`, `docs/testing/README.md`, `LOG.md`.
- Next: measure a full run on two runners (estimate ~16-18 min, before ~33 min of summed job time) and the PR run.
- First full run of this PR (46376033464): `java` failed in `QoptStarterIT` (boot3) on `doesNotContainPattern("(?<![0-9])4111")`:
  the stub collector got the random port 41117 and its URL is in the start-up log. Flaky test, not the runner; both
  starter ITs now mask `collector.url()` before the marker checks.
- Open: the new server starts with empty `~/.m2` and npm cache, so its first runs are slower than steady state.

## 2026-11-30 - coding role (deploy tool version)
- Done: the live demo was redeployed from `main` (dc3691f); the two older Cloudflare Pages deployments of `qopt-demo` (a32d3ca0, 68e09210) were deleted at the owner's request (ce20bb6d was already gone). Wrangler 4.20.0 has no command to delete deployments, so both `deploy:cloudflare` scripts (`qopt-web`, `docs/api`) now pin wrangler 4.169.1.
- Checked: `npm run deploy:cloudflare` in `qopt-web` with 4.169.1 deployed the demo (ce21b86a, the same files as before); the flags `--project-name`, `--branch` and `--commit-dirty` are unchanged. The API docs script was not run.
- Files: `qopt-web/package.json`, `docs/api/package.json`, `LOG.md`.
- Next: none.
- Open questions: none.

## 2026-11-30 - coding role (CI on main: secret-scan and system)
- Found: since the merges of 2026-11-25 every run on `main` was red in two jobs that the changes did not touch. `secret-scan` (gitleaks over the whole history) reported 26 findings, 13 distinct, all checked: access tokens in `setup_data` of the k6 summaries of the load test (issued by the Keycloak of a deleted throwaway stack, expired), and `generic-api-key` matches on `qopt-api:8081/actuator/prometheus`, an image tag `qopt-api:2bd47805aef1`, `keycloak-db:5432/keycloak` and the fixed test subject in `DatabasePrivilegesIT`. `system` failed with "Bind for 127.0.0.1:28190 failed: port is already allocated": a stack of a stopped run (no teardown) still held the port block of runner 2.
- Done: branch `fix/ci-secret-scan-and-system-port`.
  - `.gitleaks.toml`: default rules plus two allowlists, each limited to one rule: the JWTs only in the two load-test commits and only in `*-summary.json` of the results; the four `generic-api-key` matches by their exact text.
  - `setup_data` removed from the 7 committed summaries (only that block; the rest of each JSON compared equal); `scripts/testing/load/run.sh` drops it from every new summary.
  - `secret-scan` is blocking now (no `continue-on-error`); `ci.yml`, `deploy.yml` and `docs/testing/README.md` say so.
  - `scripts/system/system-test.sh` first removes any `qopt-system-*` stack that publishes one of the runner's ports (containers, volumes, network) and stops with a clear message when another container holds one.
- Checked: `gitleaks git` and `gitleaks dir` with the new config: no leaks. The cleanup on a simulated stale stack on port 28190 (removed with its volume and network) and on a foreign container (stops, exit 1). `bash -n` and shellcheck (no new finding). The `system` job itself runs only on `main` or with the label `full-ci`.
- Not changed: `IngestIT.rotatedKeyIsRefusedRightAfterTheEvent` failed once on `main` (run of PR 237) and passes otherwise; not investigated here.
- Files: `.gitleaks.toml`, `.github/workflows/{ci,deploy}.yml`, `docs/testing/README.md`, `docs/testing/load/results/**/*-summary.json` (7), `scripts/testing/load/run.sh`, `scripts/system/system-test.sh`, `LOG.md`.
- Next: watch the first run on `main` after the merge.
- Open questions: none.

## 2026-11-30 - coding role (red CI runs on main: system test ports, IngestIT row count)
- Found (analysis in pull request #241, `docs/backend/criterion-status.md` section 3): job `system` fails on every run on runner `hetzner-ci-2` because host port 127.0.0.1:28190 is already allocated on the shared host; `IngestIT.rotatedKeyIsRefusedRightAfterTheEvent` asserted an absolute row count that depends on how many `await()` polls run before the key-rotation event is consumed.
- Done: `scripts/system/system-test.sh` checks the three host ports (a listener answers, or a container publishes the port) and moves to the next block of 1000 up to four times; `IngestIT` counts the rows before the last two requests and expects exactly one more after them, and checks that the old key stays refused.
- Checked: the port selection with a listener on 28090 and a stub `docker` that reports 29090 published (picks 30088); `bash -n`. Not run here: `IngestIT` and the system test (no Docker and no JDK 25 in this session); the pull request carries the label `full-ci`.
- Files: `scripts/system/system-test.sh`, `qopt-ingest/src/test/java/io/github/akulebyakin/qopt/ingest/IngestIT.java`, `LOG.md`.
- Next: owner checks what holds port 28190 on the CI host; `scripts/docker/stack-smoke.sh` and `scripts/testing/load/run.sh` take fixed ports the same way and could reuse the check.
- Open questions: none.

## 2026-11-30 - coding role (ci-scans: Sonar, Dependency-Check, Trivy, database-scripts)
- Causes: Dependency-Check got an empty `NVD_API_KEY` (secret not set) and a 403 from cisa.gov for the KEV list; Trivy
  found CVE-2026-54399 (HIGH) in httpcore5 5.3.6 shaded inside docker-java-transport-zerodep 3.7.1 (latest release,
  brought by Testcontainers for the snapshot container, ADR 0007); the Sonar gate had reliability E (14 bugs) and
  security D (12 vulnerabilities); database-scripts already passed.
- Done: empty key unset before the scan; KEV list from CISA's mirror on GitHub (`knownExploitedUrl`); `.trivyignore.yaml`
  with the CVE, its reason and expiry 2027-02-28; `sonar-gate.sh` lists the open bugs and vulnerabilities. Fixed in code:
  Kafka producer factories take serializer suppliers (S2095, api and ingest), null-safe reference in
  `ApiExceptionHandler`, null user in `PlatformOidcUserService`, `Optional` in `VerificationService`, ids of
  `IngestRepository` and `AnalysisRepository`, `BindException` property in both starters, session of
  `RestoredAnalysisDatabase`. Accepted with reasons (pom.xml, strategy.md 13.3): S2077 in the two JPQL list queries,
  S4502/S3330 in `qopt-api` `SecurityConfig`, S5845 in one test. `continue-on-error` removed from the Sonar step,
  dependency-scan, image-scan and database-scripts.
- Not checked yet: the full run of the branch after these fixes. The adaptive UI test fails on iphone-15 for SCR-09
  (four screenshots); it runs only nightly and is not part of this change.
- Files: `pom.xml`, `.trivyignore.yaml`, `.github/workflows/ci.yml`, `.github/workflows/deploy.yml`,
  `scripts/ci/sonar-gate.sh`, `scripts/ci/scan-images.sh`, nine Java files, `docs/testing/README.md`,
  `docs/testing/strategy.md`, `LOG.md`.

## 2026-12-02 - coding role (front-end review R1: plan overflow)
- Done: reproduced the review's finding with a new Playwright test `e2e/plans.spec.ts` (expanded plans with a 50-key
  IN-list line widen the page to 2303 px at a 1440 px window; 1024 and 390 px were fine because the narrow layout
  already used `minmax(0, 1fr)`). The two plan columns are now `minmax(0, 1fr)`, each plan scrolls in its own block,
  and long values in "Conditions of the run" wrap. The test passes at 1440, 1024 and 390 px; the desktop e2e suite
  (34) and the adaptive layout checks pass; 481 unit tests pass.
- Found while reading the plan code (not fixed here, PLAN.md R2): the API returns only the first recorded plan, which
  for an N+1 fix is the parent statement and is the same before and after; the mock plans are text while the API
  sends `EXPLAIN (FORMAT JSON)`; plans have no actual time because the replay does not run `EXPLAIN ANALYZE`.
- Files: `qopt-web/src/widgets/verification-result/VerificationResult.module.css`,
  `qopt-web/src/widgets/verification-result/VerificationResultView.tsx`, `qopt-web/src/mocks/data.ts`,
  `qopt-web/e2e/plans.spec.ts`, `PLAN.md`, `LOG.md`.
- Next: R2 (ADR for the plan tree and the list of plans in the contract).
- Open questions: R3 (report per project and period) is a Could; the owner decides.

## 2026-12-02 - coding role (front-end review R2: plan trees)
- Decision: ADR 0043. The API sends every recorded plan as pairs before/after by position
  (`VerificationResult.plans`, contract 0.8.0; `planBefore`/`planAfter` deprecated, unchanged). The SPA builds the
  trees from `EXPLAIN (FORMAT JSON)` and matches nodes by position; a node is "Changed", "Only before", "Only after"
  or the same (with "estimate changed" when cost or rows differ).
- Found and fixed: for an N+1 fix the page showed only the parent statement's plan, the same on both sides; the plan
  that changed (child against batch) was never shown. The mock API sent text plans while the real API sends JSON.
- Not done, stated on the page: actual time per node. The replay runs `EXPLAIN` without `ANALYZE`; adding it changes the
  replay protocol (ADR 0012) and stays open. Matching by position over-marks a plan where a node is inserted above
  others (seen in the mock vets N+1 plan: the `Index Scan` under a `Nested Loop` is "Changed" against a `Hash`).
- Checked: `PlansTest` (3), `VerificationMapperTest`, full `qopt-migrate` and `qopt-api` verify (259 unit, 347
  integration, 13 example tests), `getVerificationResult/200-improves.json` re-recorded with the plans of the test data
  (only the plan fields changed); Redocly and Spectral; 493 web unit tests, `planTree.test.ts` (7),
  `PlanComparison.test.tsx` (4); desktop e2e (34) including `e2e/plans.spec.ts` on the tree; adaptive layout and
  accessibility checks.
- Files: `docs/decisions/0043-execution-plan-trees.md`, `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`,
  `docs/api/examples/getVerificationResult/200-improves.json`, `docs/ux/ux-specification.md`,
  `docs/database/sql/20_test_data.sql`, `qopt-migrate/.../testdata/R__test_data.sql`, `qopt-api` (`Plans`, `PlanPair`,
  `PlanPairInfo`, result view, DTO, mapper, OpenAPI version, tests), `qopt-web` (`planTree.ts`, `PlanComparison.tsx`,
  styles, mocks, generated types, tests), `PLAN.md`, `LOG.md`.
- Next: R3 (report per project and period) waits for the owner's decision.
- Open questions: should the replay record `EXPLAIN (ANALYZE, BUFFERS)` once per variant for actual time per node?

## 2026-12-03 - coding role (front-end review R2b: actual time per node)
- Decision: ADR 0044, on the owner's decision. `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` runs after the measured runs
  (before them it would warm each variant once more and could change the first measured runs). Only SELECT statements
  are replayed and the explain transaction is rolled back, so ANALYZE changes no data. An explain that fails after the
  measurement leaves the plans out with a note instead of refusing the verification; a lost connection still fails.
- SPA: actual time, actual rows, loops and shared buffers per node; the note above the plans says they come from one
  instrumented execution with timing overhead and are not the measured times. Plans stored before this change keep
  estimates only. Mock plan of verification 302 has ANALYZE values.
- Checked: `qopt-replay` 170 unit tests; `ReplayIT` 5 of 5 with the new assertion (actual time and shared buffers in the
  after-plan), run once with the two cgroup assertions commented out locally because this sandbox's Docker does not
  report cgroup limits (not committed; CI runs them); `qopt-worker` verify; web 494 unit tests, `e2e/plans.spec.ts`.
- Files: `docs/decisions/0044-explain-analyze-after-measurement.md`, ADR 0043 (amended-by line),
  `docs/ux/ux-specification.md`, `qopt-replay` (`FocusedWorkload`, `JdbcRunExecutor`, `Verifier`, `Evidence`, tests),
  `qopt-web` (`planTree.ts`, `PlanComparison.tsx`, mocks, tests), `PLAN.md`, `LOG.md`.
- Next: R3 report.
- Open questions: none.

## 2026-12-03 - coding role (front-end review R3: project report)
- Decision: ADR 0045, after the owner asked for a simple form. A report page in the SPA, built from `listProblems`
  (period filter of the API), `listSuggestions` and `listVerifications`; no new API operation or contract version.
  Contents: problems found in the period, suggestions for them or tested in the period, verifications requested in the
  period, totals at the top. "Download CSV" writes one file with a `section` column (fields quoted per RFC 4180, a
  leading formula character neutralised); "Print" uses the browser's dialog, which can save as PDF; the print style of
  the app shell hides the navigation.
- Limits, stated on the page and in the ADR: periods are those of the analysis (24 h, 7 d, 30 d); each list is the
  first page of 200 items, as on the screens.
- Checked: `report.test.ts` (3), `ReportPage.test.tsx` (3), 500 web unit tests, desktop e2e (34), adaptive layout and
  accessibility checks; screenshots at 1440 and 390 px and in print media.
- Files: `docs/decisions/0045-project-report.md`, `docs/ux/ux-specification.md`, `qopt-web/src/pages/report/`,
  `qopt-web/src/app/router/routes.tsx`, `qopt-web/src/shared/config/routes.ts`,
  `qopt-web/src/pages/verifications/VerificationsPage.tsx`, `qopt-web/src/widgets/app-shell/AppShell.module.css`,
  `PLAN.md`, `LOG.md`.
- Next: the owner merges #254, #255, #256 and this pull request in that order.
- Open questions: none.

## 2026-12-03 - coding role (AI assistant / chatbot criterion)
- Decision: ADR 0046 (amends ADR 0027): an interactive, explaining assistant in qopt-api, separate from the worker's
  candidate assistant. It never writes recommendations or starts verifications, so the verification gate of the
  thesis is untouched. No migration: conversations, counters and feedback live in Redis.
- Back end (contract 0.9.0): `getAssistant`, `createConversation`, `getConversation`, `sendMessage`, `sendFeedback`;
  action `ASK_ASSISTANT` for every role; 404 for every operation while `QOPT_ASSISTANT_CHAT_ENABLED=false`.
  - OpenAI-compatible client on the JDK `HttpClient`; one retry on timeout, 429 or 5xx, then the fallback, then 503.
  - Five project-scoped read-only tools; `summarize_plan_change` is a Java plan diff.
  - Input guard: NFC, control characters, 1-2000 code points, 11 EN/RU injection patterns from configuration.
  - Per-user limits: 10 messages a minute and 200 000 tokens a day, answered with 429 and `Retry-After`.
  - History: the last 20 messages for 24 h.
  - Every answer has the label "Generated, not tested", `sources`, `containsSql` and `changesData`.
  - Logs carry ids only. Meters `qopt_assistant_*`.
- SPA: "Explain with AI assistant" on the problem screen, shown only when `GET /assistant` answers 200. The chat
  panel starts a conversation pinned to the problem and sends the prepared question. The static demo's mock answers
  503 and the panel says the assistant is unavailable there.
- Observability: dashboard `assistant.json`; alerts `QoptAssistantUnavailable`, `QoptAssistantSlow` and
  `QoptAssistantSpendHigh`, with promtool tests. `QoptApiLatencyHigh` now excludes the assistant endpoints.
- Not captured, reason "no key": dialogs with a real model, latency, tokens and cost, the k6 run with 10 users, and the
  Grafana screenshot. The provider pages were not reachable, so the model ids and prices are UNVERIFIED. Placeholders
  for 15 dialog cases were written by `scripts/assistant/capture-dialogs.py --not-captured "no key"`.
- Checked:
  - `./mvnw -pl qopt-service-commons,qopt-api clean verify`, including `AssistantApiIT` (10 concurrent users),
    `OpenApiContractIT`, `ApiExamplesIT` and `PromptDocumentationTest`;
  - web: format, lint, typecheck, api:check, 530 unit tests, production and demo builds, 37 desktop e2e, the adaptive
    layout/zoom/accessibility suites;
  - the visual references of SCR-06 were regenerated in the Playwright container (the button is new);
  - `scripts/ci/check-observability.sh`, Redocly, Spectral and the API site build.
- Files: `docs/decisions/0046-query-tuning-chat-assistant.md`, ADR 0027 (amended-by line), `docs/ai-assistant/`,
  `docs/api/` (contract, examples, changelog, authentication, caching and rate limits),
  `docs/backend/observability.md`, `docs/ux/ux-specification.md`, `qopt-service-commons` (`ErrorCode`),
  `qopt-api` (`assistant/`, `Action`, `ApiExceptionHandler`, `ContractSchemas`, `application.yml`, prompts, tests),
  `qopt-web` (`features/ask-assistant`, `ProblemDetails`, permissions, mocks, types, e2e, SCR-06 references),
  `deploy/` (compose.prod.yml, alerts, dashboard), `scripts/assistant/`, `scripts/testing/load/assistant.js`,
  `scripts/ci/check-observability.sh`, `.env.example`, `README.md`, `PLAN.md`, `LOG.md`.
- Next: the owner provides keys and verifies the model ids and prices; then capture the dialogs and benchmarks and
  deploy.
- Open questions: which vendors and models the owner chooses in the end; whether a Redis restart may lose the
  conversations (no persistence is configured for them).
## 2026-12-03 - review role and coding role (CI/CD criterion)
- Done: `docs/cicd/README.md`, the entry point for the CI/CD criterion: tool and runners, pipeline diagram (PR fast
  path, `main` and nightly, link to `deployment.md` 11.0 for CD), workflow and job table, artifacts, environments,
  secrets (names; Coolify settings not set), security scans, run evidence with real URLs, criterion map, known gaps,
  owner settings. One link line in the root `README.md`.
- Found: run 385, the last green `ci` on `main`, was green only because the SonarQube step still had
  `continue-on-error`; its gate was ERROR (14 bugs, security rating 4). Branch protection of `main` has no required
  review (`required_pull_request_reviews` empty, no ruleset); the brief's "configured 1-review rule" is therefore
  stated as not configured. `deployment.md` 11.0 still said the gates ran with `continue-on-error`; corrected.
- Sonar fix: (1) runs 388 and 390 lost the SonarQube container during the tests; the step now records its state,
  starts it again and `sonar-gate.sh` waits for it with `SONAR_START=never`. (2) A restarted server made "Sonar way
  comprehensive" the default Java profile (fresh server: "Sonar way core"), so `sonar-gate.sh` pins the profiles
  (`SONAR_PROFILES`); gate conditions unchanged. (3) The three bugs of run 394 fixed in `qopt-worker` assistant
  (S5998 regex, real `StackOverflowError` shown by a new test; S2259 twice).
- Checked locally: `qopt-worker` unit tests (208), Checkstyle, SpotBugs, `AssistantIT`; the two Sonar steps of
  `ci.yml` run with the container killed in between: restarted, UP, pinned profile, 0 bugs, 0 vulnerabilities
  (coverage not measured locally). Not verified on GitHub: the Sonar step runs only on `main`.
- Files: `docs/cicd/README.md`, `README.md`, `docs/backend/deployment.md`, `.github/workflows/ci.yml`,
  `scripts/ci/sonar-gate.sh`, `qopt-worker` (`AssistantAnswer`, `AssistantRepository`, `AssistantAnswerTest`),
  `PLAN.md`, `LOG.md`.
- Next: after the merge, check the first `ci` run on `main` and replace the "red" rows of `docs/cicd/README.md` with
  its URL if green; owner enables Pages.
- Open questions: should ADR 0024 record the pinned quality profiles? Should a review rule be switched on with one
  owner (it blocks own pull requests)? `docs/backend/criterion-status.md` and the Quality gates note in
  `docs/testing/README.md` still refer to `continue-on-error` (left to the testing pull request).

## 2026-12-03 - coding role (containerization criterion)
- Goal: materials for the EHU criterion "Containerization" (expert by 2026-12-04): `docs/containerization/` with the
  criterion map, image and container descriptions, variables, diagrams, minimum RAM/CPU and measured metrics.
- Trivy: nightly run 47006614567 failed on all five images (busybox CVE-2026-140044, openssl CVE-2026-107494,
  CVE-2026-124709). The base tags still shipped the old Alpine 3.24.4 packages; the runtime stages now run
  `apk upgrade --no-cache` (`--ignore nginx` in the web image: without it apk replaced the nginx.org package with
  Alpine's, which has no `/etc/nginx/conf.d`, and the build failed). `qopt-worker` also had CVE-2026-54428 (httpcore5-h2
  shaded in docker-java 3.7.1, latest release): accepted in `.trivyignore.yaml` with reason and expiry 2027-02-28.
  Local `scripts/ci/scan-images.sh` on the five images of `2ced2dc`: all passed. The nightly turns green only after merge.
- Compose: CPU limits next to the memory limits (local, prod, observability; replay stays 2.0), `json-file` with 10 MB x 3
  rotation on every service, `stop_grace_period` (30 s Java, 60 s postgres, kafka, keycloak), named networks `frontend`,
  `backend`, `data`, `observability` (none `internal:`: a container only on an internal network cannot publish a port,
  checked, and the local postgres publishes one), Alloy health check (bash `/dev/tcp`; `CMD-SHELL` runs dash in that
  image, the first version failed), `docker-compose.debug.yml` (JDWP of `qopt-api` on 127.0.0.1:5005).
- Scripts: `scripts/docker/measure-images.sh` (new), `scripts/docker/cleanup-ghcr.sh` (new, dry run by default; checked
  against a local API stub only), `build-images.sh` takes `BUILD_MAVEN_OPTS`; `generate-env.sh` writes
  `TELEGRAM_CHAT_ID=-1` instead of 0, because Alertmanager refuses chat 0 as missing and the local observability stack
  never became healthy with generated values.
- Measured (cloud build container, 4 vCPU, Docker 29.9.3; raw files under `docs/containerization/metrics/`): cold
  builds 37-87 s per image, warm 1.0-1.3 s, one-line change 17-46 s; size reduction 46-95 % against the build stage
  (total 4,764 → 1,890 MB); cold start 61.6 s (app) and 67.7 s (with observability); idle 1,930 MiB (app) and
  2,183 MiB (with observability). The first cold-start table was wrong (`compose up -d` blocks on `depends_on`, so
  polling started late); the script now polls while `up` runs and the start phase was rerun.
- Checked: `stack-smoke.sh` (all checks passed), the Playwright system test (7 of 7, verification `DONE`, so the
  worker's replay path works with the named networks), `docker compose config` of all files, gitleaks, attribution check.
- Not done: the repository is public, not private (owner); no measurement on the Hetzner VM; the replay container's
  memory; Coolify's handling of several networks (UNVERIFIED); pom-first layering (reason in the criterion README).
- Files: `docker/java-service.Dockerfile`, `qopt-web/Dockerfile`, `docker-compose.yml`, `docker-compose.debug.yml`,
  `deploy/compose.prod.yml`, `deploy/compose.observability.yml`, `.trivyignore.yaml`, `.env.example`,
  `scripts/docker/{build-images,generate-env,measure-images,cleanup-ghcr}.sh`, `docs/containerization/`,
  `docs/backend/deployment.md` (section 10 marked historical), `README.md` (one link), `PLAN.md`, `LOG.md`.
- Next: owner makes the repository private with read access for `id23cat`, merges, records the green nightly run id.
- Open questions: should `data` become `internal:` in production once Coolify's network handling is known?

## 2026-12-03 - coding role (Real-time analytics criterion: live ingest telemetry)
- Decision: ADR 0047 (proposed, for the owner's review). Live ingest telemetry, not problems, suggestions or
  verdicts: `qopt-api` reads `qopt.ingest.batch-received` in its own consumer group `qopt-api-live` (the worker's group
  and the event contract are unchanged), keeps 1- and 5-minute windows in a Redis sorted set seeded from
  `ingest_batch`, and fans snapshots out over Redis publish/subscribe to Server-Sent Events streams. Analysis interval,
  analysis and verification are unchanged.
- API: `GET /projects/{id}/live` (`getLiveIngest`) and `GET /projects/{id}/live/stream` (`streamLiveIngest`),
  `@Allowed(VIEW)`, contract 0.10.0; payload has counts and times only. Traefik: own router and service for the stream
  path with `flushinterval: -1` (local and production compose).
- SPA: "Live ingest" card on the Connection page; EventSource with backoff 1 s to 30 s, fallback poll every 5 s, banner
  "Live data is unavailable." (I-16, I-17; not ERR-13).
- Measured on the local compose stack (`scripts/testing/realtime/measure.sh`, results in
  `docs/realtime/results/2026-12-03T162437Z/`): 202 to SSE event median 26.2 ms, p95 39.7 ms, n = 250 (5 streams,
  50 batches). Browser check with screenshots in `docs/realtime/results/2026-12-03-ui-check/`; it found "1 statements",
  fixed. The Vite stack proxy passes the stream without buffering (checked with `curl -N`).
- Checked: `./mvnw -pl qopt-api clean verify` after merging `main` (321 unit, 376 integration, 15 example tests; an earlier run found a logger in the
  web layer, against `ArchitectureTest`, moved to `LiveMetrics` with counter `qopt_live_refresh_failures_total`);
  web format, lint, typecheck, `api:check`, all unit tests; gitleaks 8.30.1 over the history. Not run here:
  Playwright e2e; `ReplayIT` fails here only on its cgroup assertions, as recorded before (module unchanged).
- Files: `qopt-api` (`live/` package, `SecurityConfig`, `KafkaConfig`, `OpenApiConfig`, `application.yml`, tests),
  `docs/api/` (openapi.yaml, changelog, guides, counts), `docker-compose.yml`, `deploy/compose.prod.yml`, `qopt-web`
  (`entities/project/api/live.ts`, `widgets/live-ingest/`, Connection page, mocks, messages), `scripts/testing/realtime/`,
  `docs/realtime/`, `docs/decisions/0047-...`, `docs/backend/architecture.md`, `docs/ux/ux-specification.md`,
  `README.md` (one link line), `PLAN.md`, `LOG.md`.
- Next: owner reviews the pull request and ADR 0047, then sends `docs/realtime/README.md` to the expert.
- Open questions: the diploma application and US6.1 promise live execution time and p95 per endpoint; only counts and
  rates are live now. Extend the snapshot, or state the narrower claim to the expert?

## 2026-12-05 - coding role (Real-time analytics criterion: CI fixes for the pull request)
- `api-docs` failed on six Spectral errors in the live telemetry contract. Fixed: captured examples for `getLiveIngest`
  and for the `data` of the first `streamLiveIngest` event (`ApiExamplesIT`, compared like every other example),
  descriptions of three properties, and one override in `.spectral.yaml` that exempts only the 200 body of
  `streamLiveIngest` from "success bodies are JSON" (it is `text/event-stream` by design, ADR 0047). The override's
  JSON pointer needs `%7B`/`%7D` for the path braces, which Spectral otherwise reads as a glob.
- Merged `main` (containerization criterion); only `LOG.md` conflicted.
- Checked: `docs/api` lint (Redocly, Spectral, ruleset self-test), diagrams, site build; `./mvnw -pl qopt-api clean
  verify` (321 unit, 376 integration, 15 example tests); web `api:check`, format, mock contract tests.
- Files: `docs/api/openapi.yaml`, `docs/api/.spectral.yaml`, `docs/api/examples/getLiveIngest/`,
  `docs/api/examples/streamLiveIngest/`, `ApiExamplesIT`, `qopt-web/src/shared/api/schema.gen.ts`, `LOG.md`.
- Next: owner reviews and merges the pull request.
- Open questions: as before (live execution time and p95 per endpoint).

## 2026-12-03 - review role (testing criterion: evidence for "Qualitative or Quantitative Testing")
- Step 0: `main` red since 2026-11-30 20:04 (last green 46486622580, last red 47006614567). Causes from the job logs:
  Sonar gate (java:S5998 and S2259 in the assistant code), 14 outdated visual references, Trivy HIGH CVEs in the base
  images, empty `NVD_API_KEY`; earlier runs: no Sonar server on the runner. Fixed in separate commits: the regex
  recursion (reproduced first by a failing unit test: `StackOverflowError` within `MAX_SQL`) and the nullable id
  (2687c38; PR 258 fixed the same on `main` meanwhile, its version kept in the merge of `main`, both tests pass); the references, remade in the Playwright container (3975617). Environment causes recorded (DEF-21,
  DEF-22, DEF-23); no CI speed, runner or cache setting changed; `ci.yml` header now says 80 %.
- Cycle 1 (`main` 4ac0a48) and cycle 2 (this branch): Maven 996/671 → 997/687 tests, 0 failed; SPA 500 → 501
  component, 202 e2e, 0 flaky; Newman 232 assertions, 0 failed; PIT 99.0/97.7/95.4 %; Trivy red on both (DEF-21).
  The system test cannot run on macOS with colima (DEF-25: copy folder not readable in the VM); its result comes from
  the CI job `system`. Retest of E2E-1..7 on the `main` stack: 7 of 7 passed (Newman, Playwright UI script, tests).
- Found and fixed: DEF-26, the progress page printed the queue position as the number of jobs ahead (d945579, with a
  component test). Found, not fixed: DEF-24 (UX spec shows cancelling a running job), UX-01..UX-07 (heuristic
  evaluation; UX-06 major: a large speedup is shown on an inconclusive result).
- Added: `docs/testing/qa/` (plan, traceability, 60 cases with `check-test-cases.py`, test design with 17 new test
  inputs, execution report, defect log, metrics with `qa-metrics.py` and SVG charts, tools, heuristic evaluation,
  methods comparison, criterion mapping), `docs/testing/report/technical-report.md`, the Postman collection
  (`docs/testing/api/`, `scripts/testing/api/`); stale figures of `strategy.md` updated without renumbering.
- Files: `docs/testing/qa/**`, `docs/testing/report/technical-report.md`, `docs/testing/api/**`,
  `scripts/testing/{check-test-cases.py,qa-metrics.py,test_check_test_cases.py,test_qa_metrics.py}`,
  `scripts/testing/api/**`, `docs/testing/{README.md,strategy.md}`, `README.md`, `.github/workflows/ci.yml` (comment),
  `qopt-worker` (assistant fix and test), `qopt-migrate`/`qopt-api` tests, `qopt-web` (DEF-26 fix, references),
  `PLAN.md`, `LOG.md`.
- Next: owner reviews and merges the pull request, sets `NVD_API_KEY`, decides on the base images (DEF-21) and UX-06;
  the writing role aligns `docs/ux` with ADR 0021 (DEF-24).
- Open questions: should the Newman collection run in the CI job `system` (recommendation 1 of 10-methods-comparison)?
- Update 2026-12-05: CI run 47144580796 of the pull request failed in `web`: 4 component tests hit the 5 s Vitest
  timeout while the runner also ran the Java jobs (test files took 30-40 s; the same 4 files pass locally in 3 s; no
  test or timeout changed). `main` merged in again (PR 259 assistant, PR 261 containerization; LOG conflict only);
  after the merge the SPA checks, 531 component tests, 205 Playwright tests and the 42 visual comparisons in the
  Playwright container pass without new references. DEF-21 note added: PR 261 patched the images (not retested here).
- Update 2026-12-05 (later): CI run 47491980235 failed only in `system`: its `npm ci` step hung without output on
  the runner until the job was cancelled (no test ran). `main` merged in again (PR 262, LOG conflict only).
  PR 262 added the live ingest card to SCR-04 without new references: 6 SCR-04 comparisons failed in the Playwright
  container; only those 6 references remade (36 others unchanged and passing).

## 2026-12-07 - coding role (Sonar gate on `main`: live window and assistant plan comparison)
- Cause from the job log of the nightly `ci` run 47639759288 (`main` a974747): gate `qopt-overall` ERROR, reliability
  rating 3 (4 bugs) and security rating 3 (1 vulnerability); tests green, coverage 91.3 %. The findings came with the
  live telemetry (PR 262) and the assistant (PR 259), merged while the gate was already red.
- Fixed: java:S5998 in `PlanDiff` (string literal pattern recursed once per character; reproduced first by a failing
  test, `StackOverflowError` on a 200,000 character literal; possessive quantifiers, as in `AssistantAnswer`);
  java:S2259 three times in `LiveWindow` (the score is read once; `Member.parse` refuses a null member before using
  it; behaviour unchanged); text:S6389 in `InputGuardTest` (the right-to-left override and the other invisible
  characters of the test input are written as `\u` escapes; the input is the same).
- Checked: `./mvnw -pl qopt-api -am verify -DskipITs` (322 unit tests of `qopt-api`, Checkstyle, SpotBugs). Not run
  here: the integration tests (`LiveIngestApiIT` covers `LiveWindow.counts` against Redis) and the Sonar analysis
  itself; the gate result comes from the `ci` run of the pull request and of `main`.
- Not fixed: `dependency-scan` fails because the secret `NVD_API_KEY` is empty (DEF-22, owner); `pages` fails in its
  deploy step because Pages is not enabled for the repository (owner).
- Files: `qopt-api` (`PlanDiff`, `LiveWindow`, `PlanDiffTest`, `InputGuardTest`), `LOG.md`.
- Next: owner merges; then record the first green `ci` run on `main` in `docs/cicd/README.md` (it stays red until
  `NVD_API_KEY` is set).
- Open questions: none.

## 2026-12-07 - coding role (first production deployment on `diploma-prod-1`)
- Level: System. The platform runs at https://qopt.kulebiakin.com (Keycloak `qopt-auth`, Grafana `qopt-grafana`),
  images `4690cdc5acda`, deployed by hand through the Coolify API; details and the idle memory reading in
  `docs/backend/deployment.md` section 11.8.
- Done: DNS records (not proxied); Coolify project `qopt` and Docker Compose application `qopt-platform`; 26
  variables (16 generated secrets, kept only in Coolify); VM prepared (snapshot folder, placeholder Telegram token
  file, the two role files); owner made the five `ghcr.io` packages public and merged PR 263; `ci` on `main` green
  for the first time (run 47728993333).
- Found against Coolify 4.7.10 (the `UNVERIFIED` items of section 8): base directory must be `/deploy` for
  `include`; `${VAR:?message}` is refused in a volume source; label escaping must be off; mounts outside `deploy/`
  are not provided. `smoke-check.sh` expected 401 from `/api/v1/session`, which is open to guests (204); it now asks
  `/api/v1/projects`.
- Changed: `scripts/deploy/coolify-deploy.sh` and both workflows send the Cloudflare Access service token when it is
  set (Coolify is behind Access); `deploy/compose.prod.yml` (default for `QOPT_SNAPSHOT_HOST_DIR`);
  `scripts/deploy/smoke-check.sh`.
- Checked: deployment status `finished`; 15 containers healthy, `qopt-migrate` exited 0 (27 migrations); smoke check
  passes; sign-in redirect reaches the Keycloak form; ingest without a key answers 401. Not checked: an actual
  sign-in, ingest with a key, alerts, a pipeline deployment, `stack-smoke.sh` after the compose change (it runs in
  the `system` job of `ci`).
- Files: `deploy/compose.prod.yml`, `scripts/deploy/`, `.github/workflows/deploy.yml`, `rollback.yml`,
  `docs/backend/deployment.md`, `docs/containerization/env-vars.md`, `PLAN.md`, `LOG.md`.
- Next: merge; point the Coolify resource back to `main`; GitHub secrets for the pipeline; repository fix for the
  role files outside `deploy/`; Telegram bot.
- Open questions: should the pipeline use the Coolify API token shared with other projects, or a token of its own?
  Should the three hosts go behind the Cloudflare proxy once the certificates exist?

## 2026-12-07 - coding role (pipeline deployment: Traefik chose an unreachable network)
- Level: System. GitHub secrets for the pipeline set (Coolify URL, token, resource UUID, Cloudflare Access service
  token; variable `PUBLIC_HOST`); the owner chose the Coolify token shared with other projects. PR 264 merged; the
  Coolify resource follows `main`.
- First pipeline run (`deploy.yml` 47737442251, images `c110024ae618`): deployment `finished`, smoke check failed.
  `/api/**` and Keycloak timed out for about 15 minutes with all containers healthy. Cause shown from the proxy
  container: only the address in Coolify's network answers, Traefik had picked another network. Fix: label
  `traefik.docker.network: ${COOLIFY_RESOURCE_UUID}` on the five routed services; deployed from the fix branch,
  smoke check passes, 5 rounds over the four routes as expected.
- Files: `deploy/compose.prod.yml`, `deploy/compose.observability.prod.yml`, `docs/backend/deployment.md` (sections 8
  and 11.8), `PLAN.md`, `LOG.md`.
- Next: merge, resource back to `main`, a green pipeline run; then the open points of section 11.8.
- Open questions: a deployment recreates every container (about 3 minutes without service); acceptable for the
  diploma, or should stateful services be left running when only the application images change?


## 2026-12-07 - coding role (first green pipeline deployment)
- Level: System. PR 265 merged (`26f8d3b327a8`); the Coolify resource follows `main` again.
- `ci` run 47774787520 green, then `deploy.yml` run 47778424212 green: images built and pushed, `IMAGE_TAG` set,
  deployment `finished` after about 3 minutes, smoke check passed. For about 30 s after `finished` the API route
  answered 404 from the proxy; the smoke check waits through it. Checked afterwards: three rounds over the four
  public routes (200, 401, 200, 200), smoke check run by hand passes.
- Files: `docs/backend/deployment.md` (status line, 11.2 step 6, 11.8), `PLAN.md`, `LOG.md`.
- Next: the open points of `docs/backend/deployment.md` section 11.8 (first sign-in, Telegram bot, role files outside
  `deploy/`, ingest, copy, backup); `rollback.yml` has never been run.
- Open questions: unchanged (downtime of about 3 minutes per deployment).

## 2026-12-07 - coding role (database role files inside deploy/)
- Level: System. Coolify copies only `deploy/` to the server, so the two mounts of `deploy/compose.prod.yml` outside
  it had been served from files copied by hand (first deployment). `docker/db-init/01_roles.sh` moved to
  `deploy/db-init/01_roles.sh`; `deploy/db-init/01_roles.sql` is a copy of the reference script
  `docs/database/sql/01_roles.sql`, mounted only by the production compose file. The reference script stays where
  the tests, `run_all.sh` and the local stack read it.
- Decision (small, no ADR): a copy guarded by a check instead of moving the reference script or a symbolic link (the
  integration tests copy the file into containers by path; Coolify would not follow a link out of `deploy/`).
  `scripts/checks/check-deploy-copies.sh` runs as the first step of the `ci` job `changes`, on every run.
- Checked: the check passes and fails on a changed copy; `docker compose config` of both compose files resolves the
  new paths. Not checked locally: initialisation of an empty volume with the moved script (the `system` job of `ci`
  does it for `docker-compose.yml`); through Coolify no deployment has read the new mounts, the volume already exists.
- Files: `deploy/db-init/`, `deploy/compose.prod.yml`, `docker-compose.yml`, `scripts/checks/check-deploy-copies.sh`,
  `.github/workflows/ci.yml`, `docs/backend/deployment.md` (sections 8, 11.8), path in `README.md`, `.env.example`,
  `docs/run-locally.md`, `docs/database/security.md`, `docs/containerization/`, `docs/backend/observability.md`.
- Next: after the deployment, remove `/data/coolify/applications/docker` and `/data/coolify/applications/docs` on
  the server (needs SSH).

## 2026-12-07 - review role (criterion documents brought to the state of 2026-12-07)
- Level: System (documentation of the five Stage 4 criteria; no code changed).
- Reason: the entry documents still described 2026-12-03 (`main` red, no deployment, pull requests open), while
  `ci` on `main` is green since run 47728993333 and the platform runs at https://qopt.kulebiakin.com.
- CI/CD (`docs/cicd/README.md`): rewritten around the current state; the diagnosis of an earlier pull request and the
  owner settings that are done were removed (3,724 to about 2,850 words). Evidence: green `ci` runs 418, 420, 425;
  `deploy.yml` 77 (47778424212, commit `26f8d3b`) is the first pipeline run green from the images to the smoke check;
  failed runs kept as examples (ci 381, ci 416, deploy 76). Four screenshots in `docs/cicd/img/` (GitHub run pages
  and the sign-in page of the deployed platform, taken with Playwright without a sign-in).
- Testing, Containerization, Real-time analytics, AI assistant: status table and the map "criterion item, where, how
  to check" first; stale statements corrected (pull requests merged, repository public, deployment, Trivy job green in
  47639759288, Traefik network finding); existing charts and screenshots embedded. No measured value changed.
  Contract version in the assistant documents corrected to 0.10.0.
- Checked: relative links and anchors of the 21 changed Markdown files (0 problems); `check-test-cases.py` and the
  script unit tests; every run id against `gh run view`. Not checked: a sign-in on the deployed platform, the Live
  ingest card and the stream in production, the reproduction steps from a clean clone of `main`.
- Gaps against the experts' letters (not closed by this change): AI assistant has no dialog with a real model, is off
  in production, production has no project data and the expert has no account; Testing has no chartered exploratory
  session and no usability test with participants; Real-time has only counts and rates live (not execution time and
  p95 per endpoint) and no production latency; Containerization has no `internal:` network, no `read_only`/`cap_drop`,
  measurements not repeated on the VM; CI/CD: `rollback.yml` never run, Pages not enabled, Dependency-Check not rerun
  since `NVD_API_KEY` was set.
- Files: `docs/cicd/README.md`, `docs/cicd/img/`, `docs/testing/qa/` (README, CRITERIA_MAPPING, 06, 07),
  `docs/testing/report/technical-report.md`, `docs/containerization/` (README, containers, diagrams, images, metrics,
  resources), `docs/realtime/README.md`, `docs/ai-assistant/` (README, 04, 05, 08, 09, deployment, dialogs/README),
  `PLAN.md`, `LOG.md`.
- Next: owner sends CI/CD, Containerization, Testing and Real-time after reading the gap lists; AI assistant after the
  provider key (steps at the end of `docs/ai-assistant/README.md`).
- Open questions: run `rollback.yml` once and a manual full `ci` run (Dependency-Check with the key) before the
  letters? Extend the live snapshot with execution time and p95 per endpoint?

## 2026-12-07 - coding role (failed deployment: Coolify and a new single-file mount)
- Level: System. The deployment of the role files moved into `deploy/db-init/` (`ab2415e61bda`, `deploy.yml` run
  47827432319) failed in Coolify after the old containers were removed; all four routes answered 503 from about
  13:13 to 13:22 UTC. Cause, seen on the server: Coolify had created empty directories named `db-init/01_roles.sh`
  and `db-init/01_roles.sql` for the two new bind mounts, then could not copy `deploy/` over them.
- Restored through the Coolify API: resource pinned to `b49f7d8`, `IMAGE_TAG` back to `26f8d3b327a8`; deployment
  `finished`, smoke check passes, three rounds over the four routes (200, 401, 200, 200). The empty directories
  removed over SSH (temporary firewall rule, removed again).
- Fix: the two files are in `deploy/db-init/initdb/` and `deploy/db-init/sql/` and the production compose file mounts
  the directories. Rule recorded in `docs/backend/deployment.md` section 8: a mount added to
  `deploy/compose.prod.yml` has a directory as its source.
- Error of process: the earlier change was merged with "not checked through Coolify" in its own description, and
  the full `ci` set cannot check Coolify. A failed Coolify deployment leaves the platform down.
- Checked: `docker compose config` of both compose files, the copy check. Not checked: the deployment of this change
  through Coolify (assumption: Coolify creates the two directories and the copy fills them, as it does for the
  existing directory mounts).
- Files: `deploy/db-init/`, `deploy/compose.prod.yml`, `docker-compose.yml`, `scripts/checks/check-deploy-copies.sh`,
  `docs/backend/deployment.md` (sections 8, 11.8), `docs/containerization/containers.md`, path in other documents.
- Next: merge, set the resource back to `HEAD` before the deploy job starts, watch the deployment and roll back the
  same way if it fails; then remove the hand-made copies on the server.
- Open questions: should `deploy.yml` return the resource to the previous commit and tag when Coolify reports
  `failed`? Until then a failed deployment needs a person.
## 2026-12-07 - review role (CI/CD page: runs after the refresh)
- The pull request of the refresh (271) was merged before its last commit was pushed, so `main` lacked the runs of
  the afternoon. This change adds them to `docs/cicd/README.md` and `docs/testing/qa/`: `ci` 427 (component tests
  timed out), nightly `ci` 429 (Dependency-Check completes with `NVD_API_KEY` and fails on findings with CVSS 7.0
  or higher; SonarQube server not UP), `ci` 430 green, `deploy.yml` 80 failed in Coolify.
- Cause of deploy 80 taken from the entry "failed deployment: Coolify and a new single-file mount" of the coding
  role (pull request 272); not investigated a second time.
- Files: `docs/cicd/README.md`, `docs/testing/qa/README.md`, `docs/testing/qa/06-defect-log.md`, `LOG.md`.
- Next: after pull request 272 is deployed, record its `deploy.yml` run in `docs/cicd/README.md` section 9; triage
  the Dependency-Check findings.
- Open questions: none.

## 2026-12-07 - review role (CI/CD page: pipeline deployment green after the fix)
- `ci` run 47835056817 (437) on `0afce29` green, then `deploy.yml` run 47843776418 (83) green: `IMAGE_TAG`
  `0afce29823d5`, deployment `finished`, smoke check passed. Checked afterwards from outside: `/` 200,
  `/api/v1/projects` 401. Recorded in `docs/cicd/README.md` (status table, section 9, gap 6 reworded).
- Files: `docs/cicd/README.md`, `LOG.md`.
- Next: owner sends the CI/CD letter. Open on the page: `rollback.yml` never run, Pages not enabled,
  Dependency-Check findings not triaged.
- Open questions: none.

## 2026-12-07 - coding role (chat assistant switched on in production)
- Level: System. The owner set `QOPT_ASSISTANT_CHAT_ENABLED`, `_BASE_URL`, `_MODEL` (`gemini-3.5-flash-lite`),
  `_API_KEY`, `_INPUT_PRICE` 0.30 and `_OUTPUT_PRICE` 2.50 in Coolify. Deployment `uno6hdha0wp2l68npdt2vo5z` through
  the Coolify API: `finished` in about 3 minutes, smoke check passed, qopt-api started.
- Found: the Coolify resource is still pinned to commit `b49f7d8` while `IMAGE_TAG` is `bdd11d4528f4`; every
  deployment of today, the "green" pipeline run 83 included, used the compose file of `b49f7d8`. The mount fix of
  pull request 272 has therefore not been deployed through Coolify.
- Not checked: `GET /api/v1/assistant` with a token, a message to the model, tool calling through Gemini.
- Files: `docs/ai-assistant/deployment.md`, `docs/backend/deployment.md` (11.1 step 9), `LOG.md`.
- Next: owner sends one message in the SPA; then the checklist of `docs/ai-assistant/README.md`.
- Open questions: set the resource back to `HEAD` (first Coolify deployment of the new mounts) now or after the
  defense demo? Does `docs/cicd/README.md` need a correction about run 83?
- Later, 20:15 UTC, signed in as the demo account in the owner's browser: `GET /api/v1/assistant` 200; one opening of
  the assistant on problem 3 failed. Log of qopt-api: tool call `get_problem` ok, then `ModelRouter` "kind=CLIENT
  detail=HTTP 400". The key and the network path to the provider work; the request after a tool result is refused.
  Cause not confirmed (the log keeps no error message by design). Next: reproduce with the key outside the platform,
  then fix `OpenAiCompatibleClient` or change the model. The button is visible to the demo account and shows an error.
- Cause confirmed by the owner's run of a reproduction with the key: HTTP 400 "Function call is missing a
  thought_signature"; the same request with the provider's tool call unchanged answers 200. Fix: `ToolCall` keeps
  `extra_content` and `OpenAiCompatibleClient` sends it back; two tests added, 26 assistant unit tests green
  (`OpenAiCompatibleClientTest`, `ConversationServiceTest`, `ModelRouterTest`). Not run: the full build, the
  integration tests. Not committed, not deployed.
- Files: `qopt-api/.../assistant/service/llm/ToolCall.java`, `OpenAiCompatibleClient.java`,
  `OpenAiCompatibleClientTest.java`, `docs/ai-assistant/`.
- Next: commit on a `fix/` branch, pull request, deployment by the pipeline, then one dialog in production.

## 2026-12-07 - coding role (auto-merge workflow and the aggregate check ci-ok)
- Level: Implementation. Owner's task: auto-merge with squash as in his other repository, with checks split by path.
- Added job `ci-ok` to `ci.yml` and the workflow `auto-merge.yml`; ADR 0048 (proposed). Difference from the model:
  a token of the owner instead of the workflow token, because a merge by the workflow token starts no `ci` on
  `main` and so no deployment; and only the owner's own pull requests, because this repository is public.
- Checked: actionlint 1.7.12 on both files (no new finding), the condition of `ci-ok` on three cases by hand.
  Not checked: any run on GitHub; the mutation with a real token.
- Not done, owner's steps: create the token and the secret `AUTO_MERGE_TOKEN`; switch the required checks of `main`
  to `attribution` and `ci-ok` after this change is on `main` and the open pull requests contain it; create the
  labels `no auto-merge` and `blocked`.
- Files: `.github/workflows/ci.yml`, `.github/workflows/auto-merge.yml`, `docs/decisions/0048-...md`,
  `docs/cicd/README.md`, `AGENTS.md`, `LOG.md`.
- Open questions: none.

## 2026-12-07 - coding role (live statement time and p95 per endpoint, US6.1)
- Level: System. The live snapshot (`getLiveIngest`, events of `streamLiveIngest`) now carries `slowestEndpoints`:
  statements, distinct requests, mean and `percentile_cont(0.95)` of `duration_ns` per endpoint over the batches of
  the last five minutes, five endpoints, highest p95 first. One query per snapshot (`LiveIngestReads.endpointLatency`);
  no migration, index or Redis structure (ADR 0047, amendment). The card "Live ingest" shows them as a table.
- Checked on macOS with colima: `LiveIngestApiIT` (7 tests, among them 20 statements of 1 to 20 ms: mean 10.5 ms,
  p95 19.05 ms; a statement without an endpoint and a batch older than five minutes are left out),
  `OpenApiContractIT`, `ApiExamplesIT` (the two live examples recorded again); `qopt-web`: format, lint, types,
  contract types, 544 unit tests, demo build.
- Not done: Playwright e2e and the nightly visual snapshots of SCR-04 (the card is taller, so the six reference
  images must be made again on Linux); screenshot of the table; a run on production; latency with the new query.
- Files: `qopt-api/.../live/` (`LiveIngestReads`, `LiveIngestService`, `LiveSnapshot`, `LiveMapper`, `LiveIngest`),
  `LiveIngestApiIT`, `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`, two examples, `qopt-web` (`LiveIngestCard`,
  messages, mock, generated types), `docs/realtime/README.md`, ADR 0047, `docs/ux/ux-specification.md`, `PLAN.md`.
- Later the same day: the six SCR-04 reference images were regenerated in the Playwright container (6 passed).
- Next: take the screenshot of the table, check the card on production after the deployment.
- Open questions: ADR 0047 is still `proposed`; the owner has not reviewed it.

## 2026-12-07 - coding role (first dialog of the chat assistant in production)
- Pull request 275 merged 20:29 UTC; `deploy.yml` deployed image `4cbe45031ba6` (Coolify deployment
  `adpmrokkt4x7hh1vskczsykf`, `finished` 21:01 UTC). The deployment ended the sign-in session of the SPA.
- The owner opened the assistant on problem 3 of `petclinic-demo` from a phone at 21:45 UTC: answer shown. Log:
  `tool=get_problem ok=true`, `outcome=answered`, 3015 input and 304 output tokens, 2301 ms, no fallback.
- Seen: the answer's Markdown code fence is shown as plain text in the SPA. Not checked: other tools, a second
  message, Russian, the dashboard "QOPT assistant", the cost metric.
- Files: `docs/ai-assistant/README.md`, `05-limitations.md`, `deployment.md`, `LOG.md`.
- Next: checklist at the end of `docs/ai-assistant/README.md` (dialogs, benchmarks, evidence); decide on the
  rendering of code blocks; the Coolify resource is still pinned to `b49f7d8`.
- Open questions: none new.

## 2026-12-08 - review role (assistant evidence page brought to the state after the first dialog)
- `docs/ai-assistant/09-evidence.md` still said that the assistant is off in production and that no key is set. Now:
  the assistant is on, one dialog completed (figures from the log, no transcript or screenshot kept), model id and
  prices of the primary read on 2026-12-07. Still not captured: the 15 dialog cases, latency and cost, k6, the
  dashboard and chat screenshots; OpenAI ids and prices UNVERIFIED; no fallback configured.
- The reason "no key" replaced by "not run yet" in `README.md` (also the rows "Deployed application" and "Model through
  an API"), `08-benchmarks.md`, `01-description.md`, `02-architecture.md`, `dialogs/README.md`. The placeholder dialog
  files were not touched: only the capture script writes them.
- Nothing was checked in production for this change; the facts are those of the entry "first dialog of the chat
  assistant in production".
- Files: `docs/ai-assistant/` (README, 01, 02, 08, 09, dialogs/README), `LOG.md`.
- Next: checklist at the end of `docs/ai-assistant/README.md`.
- Open questions: none.

## 2026-12-08 - coding role (live demonstration traffic in production, card checked signed in)
- Level: System, for the criterion "Real-time analytics"; no thesis evidence. The expert signed in as the demo
  account saw only zeros in the "Live ingest" card: production has no monitored application, and the demo account
  cannot create a key. Decision of the owner: a generator of synthetic batches in production.
- `scripts/demo/live-traffic.py` (standard library; PetClinic-shaped batches, random durations, one batch per 10 s;
  tried against a local stub with a refused batch) and `scripts/demo/live-demo-server.sh` (project and key by SQL as
  `qopt_api`, container outside Coolify; the SQL tried on the local database in a rolled-back transaction).
- Why not a service of `deploy/compose.prod.yml`: the Coolify resource is still pinned to `b49f7d8`.
- Production, 08:37 UTC: project `live-demo` (id 4) created, container `qopt-live-demo` running, first batch
  accepted. Temporary firewall rule for SSH added and removed (checked: one source left on port 22).
- Checked signed in (owner signed in, demo account): snapshot 200 with `slowestEndpoints`, stream 200, card and table
  change without a reload; `qopt_live_publish_delay_seconds`: 14 events, sum 1.247 s, max 0.610 s.
- Found: a long endpoint name was cut in the card (fixed in CSS, not deployed yet); "Last batch" without a date;
  tab title "Problems" on the Connection page; the "Status" box does not follow the live counts. A deployment
  (docs-only pull request 280) ended the owner's sign-in session while they signed in.
- Wrong assumption, corrected the same day: this entry first said that the three projects of the test set have the
  public keys `test-token-<name>` of `docs/database/sql/20_test_data.sql` in production. It was read from the file
  and not checked. A request to the ingest URL with each of these keys answered 401 before anything was changed. The
  keys of the three projects and of `live-demo` were then replaced by random ones anyway (owner's decision, SQL as
  `qopt_api`, never printed; no application used them); the old values answer 401 afterwards as before. The key hint
  on the screenshots of section 7 belongs to the replaced key of `live-demo`.
- Files: `scripts/demo/`, `qopt-web/src/widgets/live-ingest/LiveIngestCard.module.css`, `docs/realtime/README.md`
  (status, section 5, new section 7, two screenshots), `docs/backend/deployment.md` (11.9), `PLAN.md`, `LOG.md`.
- Next: stop `qopt-live-demo` after the review; the Coolify pin; delay to the browser in production.
- Open questions: none.

## 2026-12-08 - coding role (no deployment for a change of documentation alone)
- Level: Implementation (pipeline). Cause of the sign-outs during the review: a deployment recreates every
  container, Redis included, and Redis holds the sessions without persistence (ADR 0022). Pull request 280
  (documentation only) signed the owner out while they signed in.
- `deploy.yml` has a first job `changes`; `scripts/deploy/deployment-needed.sh` compares the commit with the one of
  the last successful deployment and answers `deploy=false` when only `docs/` or root Markdown files changed.
  ADR 0049 (proposed).
- Checked: `actionlint`, `shellcheck`; the script on the commits of pull requests 280 (false) and 281 (true) and on
  five edge cases (no deployment known, unknown commit, not an ancestor, same commit, documentation then code); the
  lookup of the last deployment against the API (found `ad196b1`). Not checked: a run of the workflow itself, which
  is read from `main` only.
- Files: `.github/workflows/deploy.yml`, `scripts/deploy/deployment-needed.sh`, ADR 0049,
  `docs/backend/deployment.md` (11.0), `docs/cicd/README.md`, `LOG.md`.
- Next: owner merges by hand (auto-merge skips changes of `.github/workflows/`); watch the first two runs, one with
  documentation only. Later: Redis persistence (option C of ADR 0049).
- Open questions: none.

## 2026-12-08 - writing role (real-time page shortened)
- `docs/realtime/README.md` cut from 3171 to 2186 words at the owner's request; the page is the one sent to the
  expert, so the section numbers and titles are unchanged. New at the top: how to see the live card in production in
  one minute, and a status table of five short rows with one row "Not done".
- Shortened: the criterion map (commands of the local Kafka tools removed, the Maven command given once), the
  latency results (one table), the scaling and security paragraphs, the production section and the captions of the
  screenshots. Removed as repetition: the second statement of the limits per endpoint, the Grafana row, the browser
  check of 82 ms, the machine details that are in `results/2026-12-03T162437Z/environment.txt`.
- No fact added. Checked: relative links and anchors (0 broken).
- Files: `docs/realtime/README.md`, `LOG.md`.
- Next: owner reads the page before the merge (draft pull request).
- Open questions: none.

## 2026-12-08 - coding role (the deployment decision skipped a deployment of code; fixed)
- First run of the job `changes` (`deploy.yml` run 48032087054, after `ci` of `f600dcd`): the checked-out commit is
  older than `scripts/deploy/deployment-needed.sh`, the script was not found, the step stayed green with an empty
  output, and `images` and `deploy` were skipped. The log entry of the first version said "fails open"; for this
  case that was wrong and had not been tried.
- State of production because of it and of the next point: still the images of `ad196b1`. Pull requests 281 (card
  style), 282 and 283 are on `main` and not deployed.
- `ci` of `11d6ef4` (push, run 48028587439) failed in `java`: the SonarQube server of the runner did not come up
  within 10 minutes (Elasticsearch error in its log). Not caused by the commit, which changes documentation only.
  The nightly run of the same commit passed `java` and failed in `dependency-scan` (known findings).
- Fix: the step runs with `shell: bash`, treats everything but the literal `deploy=false` as `deploy=true`, and
  `images` runs unless the output is `false`. Tried locally with the lines of the step: script missing (true),
  documentation only (false), code since the deployment (true), no deployment known (true). `actionlint` passes.
- Files: `.github/workflows/deploy.yml`, ADR 0049, `docs/cicd/README.md`, `LOG.md`.
- Next: merge by hand; the `ci` run of the merge must pass and then deploy `main`; check the card in production.
- Open questions: none.

## 2026-12-08 - coding role (full runner disk stopped SonarQube; cleaned and pruned in CI)
- Cause of the red `java` job in ci 463 and ci 466 (tests passed; the nightly ci 464 in between passed `java`): the
  SonarQube container stopped about 2 minutes after its start with `no_shard_available_action_exception` from its
  Elasticsearch and did not come up again. On the runner host `qopt-ci-1` the root disk was 94 % full (unused
  Docker images 29 GB, 87 volumes of old test databases 16.5 GB); Elasticsearch does not allocate shards above 90 %.
  `qopt-ci-2` was at 87 %. Memory was not the cause (peak 4383 MB used, 3367 MB available).
- With the owner's approval each time: a temporary firewall rule for SSH to `qopt-ci-1` and `qopt-ci-2`, read the
  disk usage, rule removed; then a second temporary rule, `docker volume prune -af` and `docker image prune -af` on
  both hosts (no container in use touched), rule removed and checked closed. Result: 94 % to 34 %, 87 % to 37 %.
- Re-run of the failed jobs of ci 466 (`620de90`): green. `deploy` run 48103186879: the job "deployment needed?"
  answered `deploy=true` and listed the changed files outside documentation; images, Coolify deployment and smoke
  check passed. Production runs `main` with pull requests 281 to 284.
- Prevention: `scripts/ci/prune-runner-docker.sh`, first step of the jobs `java` and `system`; at 70 % disk use or
  more it removes volumes not attached to a container and unused images older than 24 h. Tried in a Linux container
  with a stub `docker` (below and above the threshold).
- Not changed: a compose stack `qopt-system-3205665` from an older run was still running on `qopt-ci-2`
  (10 containers, two hours); it was left alone. No `PLAN.md` item covers the runners.
- Files: `scripts/ci/prune-runner-docker.sh`, `.github/workflows/ci.yml`, `docs/cicd/README.md`, `LOG.md`.
- Next: merge by hand (workflow change, ADR 0048); see the step in the next full run; check the card in production.
- Open questions: should the leftover compose stacks of cancelled `system` runs be removed automatically too?

## 2026-12-16 - coding role (UI polish of Problems and Verification result)
- The owner approved mockups of a lighter UI that keeps the reviewed design: less text, no repeated chips, readable
  charts on phones. Implemented in `qopt-web`:
  - SCR-05: shorter subtitle ("Spring PetClinic · last 24 hours"); the status filter is a row of segments with counts
    in the page header (Open / No longer found / All); the Status column shows only for "All"; the type chip sits
    next to the title instead of its own column. On phones the Endpoint, Type and Period selects are one row that
    scrolls sideways.
  - SCR-06: the N+1 numbers are one sentence ("14 of 21 queries in one request repeat the same statement"); the
    detection threshold is no longer shown; in the pane the AI assistant is an icon next to "Open full page";
    a suggestion with a verdict no longer also shows "Tested".
  - SCR-09: the verdict and the four numbers are one strip above the charts (two by two on phones); the decision
    panel shows only the status chip, not the verdict again; the subtitle is shorter; the certainty chart draws at
    the card's width, so its labels keep their size on phones (about 6 px before).
- Checks: unit tests 554 passed, e2e (chromium) 37 passed, e2e/adaptive layout, zoom and accessibility 168 passed;
  the 24 reference images of `visual.spec.ts` were made again in the Playwright container.
- Not done: counts in the side menu (from the mockup) would need extra requests on every page.
- Files: `qopt-web/src/...` (pages problems and verification, widgets problems-table, problem-details,
  verification-result, features filter-problems, decide-suggestion, ask-assistant, shared SegmentedControl),
  `qopt-web/e2e/pages/`, `qopt-web/e2e/__screenshots__/`, `LOG.md`.
- Next: the owner reviews the pull request; screenshots in `docs/adaptive-ui/screenshots/` still show the old look.
- Open questions: none.
## 2026-12-16 - review role (dialogs of the chat assistant captured with the real model)
- `scripts/assistant/capture-dialogs.py` has a browser mode: `--browser-script` prints the same cases as a script for
  the developer console of the signed-in SPA (session cookie and CSRF token, like the SPA's client), `--import` writes
  its output as `dialogs/raw/*.json` and `*.md`. Both modes pause 7 s before a message (limit 10 per minute). Reason:
  the `qopt-scripts` secret is only in Coolify.
- Run in production on 2026-12-16, 18:13–18:15 UTC, with the owner's signed-in session of the demonstration account:
  14 of 15 cases (project 1, problems 1 and 3, verification 2; `gemini-3.5-flash-lite`, `promptVersion`
  `35cea12c1cdf`). The output was copied out of the browser and matched by SHA-256 before import.
- Result: all five tools chosen by the model, follow-up, Russian, refusals as designed. Deviations: empty and too long
  messages answer `VALIDATION_FAILED`, not `ASSISTANT_INPUT_REFUSED`; typical-02 states a wrong count. 1 user,
  10 answers: p50 1.4 s, max 2.4 s at the client; median 2943 / 192 tokens. Review in `dialogs/review.md`.
- Files: `scripts/assistant/capture-dialogs.py`, `docs/ai-assistant/` (README, 01, 02, 05, 08, 09, dialogs/), `PLAN.md`,
  `LOG.md`.
- Next: k6 with 10 users and the forced failure (need the secret and redeployments), screenshots.
- Open questions: keep `VALIDATION_FAILED` for empty and too long messages, or change the design text?
## 2026-12-14 - coding role (dependency layer in the Java build stage, containerization review A1.2)
- Review of the Containerization criterion (commit `ef1ca17`): item A1.2 only partly met, because
  `docker/java-service.Dockerfile` copied the whole context before `./mvnw package` and had no dependency layer.
- Fix: the build stage copies `mvnw`, `.mvn/` and the POM of every reactor module, runs `dependency:go-offline`
  (reactor group excluded) and the package lifecycle on the POMs alone (go-offline misses plugin dependencies such as
  the enforcer rules), then `COPY . .` and `./mvnw -o -pl $MODULE -am package`. `ARG MODULE` moved after the
  dependency layer, so all four Java images share it. The Maven cache mount was removed: it would hide the layer's
  `/root/.m2`. The proxy CA import is a small script used by the dependency step.
- Tested locally (Colima, 4 CPUs): all four images build (`qopt-migrate` as `job`); after a one-line source change the
  dependency layer is `CACHED`, nothing is downloaded, the `qopt-api` build takes 12.4 s; image runs as uid 10001.
  Not tested: a build behind the TLS proxy, the CI runner build, a compose start with the new images.
- Files: `docker/java-service.Dockerfile`, `docs/containerization/README.md`, `images.md`, `metrics.md`,
  `docs/backend/deployment.md`, `LOG.md`.
- Next: pull request; the `system` job of CI must build and start the images; answer the reviewer.
- Open questions: none.

## 2026-12-07 - coding role (demo account and synthetic data in production)
- Recorded on 2026-12-14: the entry stayed uncommitted in a local branch; moved to a branch from `main` unchanged.
- Level: System. The owner asked for an account that experts can use on https://qopt.kulebiakin.com, with demo data.
- Account: `demo@qopt.kulebiakin.com` ("Demo Expert", account 2), roles `DEVELOPER`, `TECH_LEAD`, `DBA`, no
  `ADMINISTRATOR`. Created with `POST /api/v1/users` (201) by a token of `qopt-scripts`: `QOPT_SCRIPTS_ACCOUNT_EMAIL`
  was set to the administrator's e-mail in Coolify for the call and cleared again (ADR 0037); two deployments of the
  pinned state (`b49f7d8`, images `26f8d3b327a8`), both `finished`, about 2.5 minutes each, smoke check passed after
  each. After the second one the scripts token gets 401 again. The temporary password is in
  `private/demo-account-password.txt` (git-ignored); Keycloak asks for a new one at the first sign-in.
- Data: `docs/database/sql/20_test_data.sql` loaded with `psql` as `app_admin` in one transaction (owner's decision;
  the file and `qopt-migrate/README.md` say it is not meant for a real installation). Not through the profile `demo`:
  the compose file has no switch for it, and a repeatable migration recorded once would be missing for every later
  run of `qopt-migrate`. Before: 0 projects, 2 users, 0 problems; after: 3 projects, 8 users, 5 problems, 5
  recommendations, 5 verifications, 1406 statements. Dump taken before the load:
  `/srv/qopt/backups/qopt-before-demo-data-20261207.dump` on the VM. SSH through a temporary firewall rule for one
  address, removed again (port 22 is open only to the Coolify host).
- Checked through the public API as the administrator: three projects listed; for `petclinic-demo` endpoints (4),
  suggestions (2), verifications (2) answer 200. The problem list with the default period (24 hours) is empty: the
  detections are dated 2026-11-20 and 2026-11-21. Not checked: the list with the period of 30 days, a sign-in as the
  demo account, any page of the SPA with these data.
- Limits of this demonstration: every number is made up and must not be shown as a result; six fictional users
  (`example.org`, one with `ADMINISTRATOR`, none with a Keycloak account) are in the user list; no snapshot file
  exists on the VM, so a new verification fails; the problems leave the 30-day list after 2026-12-20; the account is
  shared, so decisions of one expert are seen by the next.
- Files: `docs/backend/deployment.md` (section 11.8), `LOG.md`.
- Next: owner signs in once as the demo account and sets its password; replace the synthetic set by an ingest from
  PetClinic with a snapshot on the VM (11.2 step 4), which gives current dates and real figures.
- Open questions: should the test data use dates relative to the load, so that a demonstration does not expire?

## 2026-12-16 - coding role (problems of the demo account in the default period)
- Level: System, for the expert review; no thesis evidence. Question: why the problem list of the demo account
  `demo@qopt.kulebiakin.com` is empty by default. Cause: not the account, its roles or a project scope (every
  signed-in role reads every project); the list filters on `problem.last_detected_at` with the default period of 24
  hours, and the synthetic set dates its detections 2026-11-20 and 2026-11-21. With 30 days they show until
  2026-12-20, then never. The sign-in itself was already done on 2026-12-07 and 2026-12-08 (entries above).
- `scripts/demo/refresh-demo-dates.sql`: moves `ingest_batch`, `statement_event`, `analysis_run` and the detection
  times of `problem` of `petclinic-demo` and `orders-service` forward by one interval (newest run one hour ago),
  never into the future, nothing else; refreshes `mv_endpoint_daily_stats`. Experts cannot create these rows, so
  no action of a person is re-dated. Checked on a local PostgreSQL 16 built by `docs/database/run_all.sh`: 4 batches,
  1406 statements, 4 runs, 5 problems moved by 25 days 06:51; both projects show 2 open problems in the last 24 hours;
  a second run moves nothing backwards. `run_all.sh` now runs it and fails unless `petclinic-demo` shows its 2 open
  problems in the last 24 hours.
- SPA: E-05 offers "Show the last 30 days" below the 30-day period (test added; 22 tests of the page pass, ESLint
  and types pass). UX specification SCR-05 states updated.
- `docs/demo-account.md`: account, roles, projects to open, limits, the refresh before a review. No password.
- Not done: the refresh in production (needs the owner's go and a shell on the VM); not checked in production.
- Files: `scripts/demo/refresh-demo-dates.sql`, `docs/database/run_all.sh`, `qopt-web/src/pages/problems/`,
  `docs/ux/ux-specification.md`, `docs/demo-account.md`, `docs/backend/deployment.md` (11.10),
  `docs/ai-assistant/README.md`, `LOG.md`.
- Next: owner runs the refresh in production before sending the account, then signs in once as the demo account.
- Open questions: run the refresh on a schedule (daily) for the review weeks, or by hand before each review?
## 2026-12-14 - coding role (container hardening, JSON access log, registry clean-up workflow)
- Optional points of the Containerization review (B3.4, B2.5, B1.3, networks), at the owner's request.
- Hardening (`docker-compose.yml`, `deploy/compose.prod.yml`, anchor `x-hardened`): `cap_drop: [ALL]`,
  `no-new-privileges`, `read_only` with a tmpfs `/tmp` for `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate`
  and `qopt-web`; Redis now runs as its user `redis` (before root, because the command starts with `sh` and the image's
  entry point did not switch users), with the same three settings; the local Traefik too.
- `qopt-web`: the CSP template is rendered to `/tmp` (`NGINX_ENVSUBST_OUTPUT_DIR`) and the nginx temporary files moved
  to `/tmp`, so the root file system can be read-only (first smoke run failed: nginx could not create
  `/var/cache/nginx/client_temp`); access log as JSON with flat ECS keys, so Alloy labels it `level=info`.
- `deploy/compose.prod.yml`: network `data` is `internal: true`. Limit: Coolify's own network still gives every
  container a route out.
- `.github/workflows/cleanup-images.yml`: weekly `scripts/docker/cleanup-ghcr.sh` with `KEEP=20`; deletes only when the
  variable `GHCR_CLEANUP_APPLY` is `true` (or the manual input `apply`), dry run otherwise. `actionlint` passes.
- Tested: `scripts/docker/stack-smoke.sh` passed (all services healthy, Keycloak, routing, ingest 202, analysis by
  `qopt-worker` after the Kafka event); `qopt-web` alone with the read-only settings served the SPA with the policy
  header and wrote JSON lines. Not tested: a replay by `qopt-worker` under `read_only` (needs a snapshot), the workflow
  in Actions (the local `gh` token has no `read:packages`), production (Coolify is pinned to the compose file of
  `b49f7d8`, so none of this is deployed).
- Files: both compose files, `qopt-web/Dockerfile`, `qopt-web/nginx.conf`, `qopt-web/nginx/csp.conf.template`,
  `.github/workflows/cleanup-images.yml`, `scripts/docker/cleanup-ghcr.sh`, `docs/containerization/README.md`,
  `containers.md`, `diagrams.md`, `docs/cicd/README.md`, `LOG.md`.
- Next: run `cleanup-images` by hand as a dry run after the merge, then set `GHCR_CLEANUP_APPLY=true`; a replay on the
  hardened worker.
- Open questions: none.

## 2026-12-16 - coding role (SpotBugs 4.10 findings in the dependency update)
- Done: the Maven group update (pull request 288) raises SpotBugs to 4.10.5, which reports five new findings; all
  fixed in code, no exclusions. `SnapshotDatabase`: host config of the container may be null, and the analysis copy is
  guarded by a private lock instead of the instance monitor. `AssistantRepository.insert`, `CurrentUserJpaTransactionManager`
  and `ProblemSecurityHandlers.write`: nullable return values checked. Fast PR build (`verify`, unit tests,
  Checkstyle, SpotBugs, JDK 25) passes locally.
- Files: the four classes above, `LOG.md`.
## 2026-12-16 - coding role (attribution check removed)
- Done: on the owner's request the rule against attribution to AI tools is dropped and its check removed. Deleted
  `.github/workflows/attribution.yml`, `scripts/ci/check_attribution.py` and its tests; ADR 0039 marked withdrawn.
  AGENTS.md no longer forbids tool names, trailers, footers or `claude/`-style branch prefixes; the university AI-use
  statement stays required. `.claude/settings.json` keeps the owner's git identity and no longer switches off
  trailers and pull request footers. References removed from `docs/cicd/README.md`, `docs/testing/README.md`,
  ADR 0048, `auto-merge.yml` and `docs/university/requirements-and-deadlines.md`.
- Files: the above, `LOG.md`.
- Next: the owner removes `attribution` from the required status checks of `main` (Settings, Branches); until then
  every pull request waits for a status nobody sets.

## 2026-12-16 - coding role (check catalog, ADR 0050, defense scenario)
- Level: Thesis and System. The owner asked for more checks than N+1 and full scan, a clear way to add them, the
  role of the assistant, and a defense case where the platform finds real defects.
- Done: `docs/checks/README.md` (18 checks: 2 existing, 7 for batch 1 from trace, plan and catalog, 6 for batch 2,
  3 that need a collector change; a card per batch-1 check; checklist for a new check; assistant role), ADR 0050
  (proposed: `RequestCheck`/`PlanCheck`/`CatalogCheck`, generic `problem_fact` evidence), `docs/checks/defense-scenario.md`
  (PetClinic owner search: chatty page, N+1, count scan of a `Page`, prefix search, duplicate indexes from
  `spring.sql.init.mode=always`; the "one query" fix expected to be rejected by the gate). Sources 22-32 added to
  `docs/literature.md`, each opened on 2026-12-16. PetClinic facts checked against the pinned commit `66747e34`
  (EAGER collections, `Page<Owner>`, page size 5, IDENTITY, unnamed indexes, `open-in-view=false`).
- Not measured: every number in the scenario is from the spike or expected; section 4 of the scenario lists the run.
- Next: implement batch 1 (ADR 0050) in a follow-up pull request; run the scenario and save the records.
- Open questions: does the owner accept ADR 0050 option B (generic facts) for new checks?

## 2026-12-16 - coding role (check catalog batch 1 implemented)
- Level: System. Batch 1 of ADR 0050 in the same pull request as the catalog.
- Done: worker package `analysis/checks` with `RequestCheck`/`PlanCheck`/`CatalogCheck`, the registry `Checks`, settings
  `qopt.analysis.checks.*` and seven checks: `REPEATED_QUERY`, `CHATTY_REQUEST`, `WRITE_ONE_BY_ONE`,
  `SEQUENCE_PER_ROW` (trace), `PAGE_COUNT_SCAN`, `UNBOUNDED_RESULT` (generic plan), `DUPLICATE_INDEX` (index catalog of
  the analysis copy). Findings are advice only: facts in the new table `problem_fact` (migration V24, grants worker
  `SELECT, INSERT`, api `SELECT`), the last two facts `advice` and `no_suggestion_reason`. The trace query reads the
  JDBC batch size. API: `ProblemDetail.facts`, `get_problem` returns them, `list_problems` lists every type, new
  prepared question `EXPLAIN_CHECK`, a "Problem types" section in the system prompt (DROP allowed for a duplicate
  index). Contract 0.10.0 (unreleased) extended. SPA: labels for the new types, the type filter lists them all, the
  facts list and the advice in the problem details, `EXPLAIN_CHECK` for the new types.
- Checked here: worker 230 unit tests, API 324, SPA 553 (typecheck, lint, format, `api:check`); Checkstyle and
  SpotBugs of commons, worker and api; `docs/database/run_all.sh --recreate` passed with the new table; data
  dictionary regenerated. Not run here (no Docker): the `*IT` tests, so the V24 migration itself, the privilege test
  and the coverage gate (63% line coverage without the ITs; the new package 98%).
- Next: CI runs the ITs; run the defense scenario (`docs/checks/defense-scenario.md` section 4) and keep its records;
  Exp.1 ground truth per check id.
- Open questions: does the owner accept ADR 0050 (status still proposed)? Should batch 2 start with C10 and C14, the
  two that matter for the defense scenario?

## 2026-12-16 - coding role (main repaired: three merges reverted)
- The `system` job has failed on `main` since #290/#291 were merged (the analysis never answers within 180 s), and
  the `java` job since #288 (Spring Boot 4.2 and springdoc 3.2.1: problem details without `instance`, swagger-core 3).
  The PR builds of all three skipped those jobs. Reverted the code of #290 (dependency layer) and #291 (container
  hardening, nginx JSON log, registry clean-up) and the version changes of #288 (its SpotBugs fixes stay). Lifting
  only `read_only` from the worker did not help (#297, first run). Their LOG entries stay as history.
- Next: bring #290 and #291 back one at a time with the label `full-ci`, and read `test-results/system-logs` of a
  failing run; the Maven update needs re-recorded API examples and a swagger-parser for Jackson 3.

## 2026-12-17 - CI role
- Done: removed the GitHub Pages deploy at the owner's request. Pages was never enabled, so its `deploy` job failed with 404 on every push to `main`. Deleted `.github/workflows/pages.yml` and the `build:pages` script; docs now name Cloudflare Pages as the only place for the static demo and the API documentation site.
- Files: `.github/workflows/pages.yml` (deleted), `qopt-web/package.json`, `qopt-web/vite.config.ts`, `README.md`, `PLAN.md`, `docs/cicd/README.md`, `docs/frontend/README.md`, `docs/api/strategy.md`, ADR 0025, `LOG.md`.
- Next: none.

## 2026-12-17 - review role (fallback model for the assistant)
- Done: added a fallback of a second vendor to the production assistant at the owner's request. Coolify variables
  `QOPT_ASSISTANT_FALLBACK_BASE_URL=https://api.openai.com/v1`, `..._MODEL=gpt-4.1-mini`, `..._INPUT_PRICE=0.40`,
  `..._OUTPUT_PRICE=1.60`; the owner created the OpenAI key and set `..._API_KEY` himself. `gpt-4.1-mini` because
  `compose.prod.yml` does not pass `..._FALLBACK_REASONING_EFFORT`, which newer OpenAI models need for tools.
- Shown: one deployment with `QOPT_ASSISTANT_BASE_URL=http://127.0.0.1:9/v1`; six cases captured through the SPA
  session with `DIALOGS_SUBDIR=fallback` (new switch of `capture-dialogs.py`), all answered by
  `gpt-4.1-mini-2025-04-14` with `fallbackUsed: true`; reviewed in `docs/ai-assistant/dialogs/fallback/README.md`.
  Then the Gemini URL was restored and redeployed.
- Files: `scripts/assistant/capture-dialogs.py`, `docs/ai-assistant/{README,deployment,05-limitations,08-benchmarks,09-evidence}.md`,
  `docs/ai-assistant/dialogs/README.md`, `docs/ai-assistant/dialogs/fallback/`, `PLAN.md`, `LOG.md`.
- Next: case 8 (both providers unreachable, 503) still not captured; k6 with 10 users; screenshots.
- Open questions: should ADR 0046 record the swapped roles (Gemini primary, OpenAI fallback)?

## 2026-12-17 - coding role (visible AI assistant)
- Done: the owner found the AI assistant invisible (grey lightbulb in the pane header, the same icon as Suggestions).
  After mockups of three variants he chose B: hint on the Problems page with "Explain the top problem", a large
  gradient button "Explain with AI assistant" with three offered questions under the problem title, and the chat in
  place of the details in the detail pane (dialog on the full page and on phones). New `sparkles` icon; the gradient
  flows three times and stops, off with Reduce Motion. ADR 0051.
- Files: `qopt-web/src/features/ask-assistant/` (AskAssistantButton, AssistantPanel inline mode, AssistantHint,
  ai.module.css, model/available.ts, messages), `qopt-web/src/pages/problems/`, `qopt-web/src/widgets/problem-details/`,
  `qopt-web/public/icons/sprite.svg`, `qopt-web/e2e/assistant.spec.ts`, `docs/decisions/0051-*.md`,
  `docs/ai-assistant/06-user-guide.md`, `LOG.md`.
- Next: renew the visual snapshots of SCR-05/SCR-06 (`npm run test:visual:update`, nightly job). Ideas after the
  review: link from the place in code to the repository, patch to copy, verification from the chat, launcher (C).

## 2026-12-17 - coding role (demo examples of the check catalog)
- Done: at the owner's request the demo data now show the checks of batch 1. New `docs/database/sql/21_test_data_checks.sql`
  adds 8 problems (C03-C09) with facts in the worker's wording to `petclinic-demo` and `orders-service`, with 522
  statements that produce them (2 new endpoints of `orders-service`). It only adds rows and dates them from the newest
  analysis run of each project, so it can be loaded into the production database that already holds the demo set and
  the experts' actions; it refuses to run twice. Flyway copy `db/testdata-checks/R__test_data_checks.sql`, added to
  the profile `demo` only; the integration tests keep loading `db/testdata` alone, so their data and the recorded API
  examples do not change. `run_all.sh` loads it and now expects 5 open problems of `petclinic-demo` after the dates
  refresh. Checked locally on PostgreSQL 16: `run_all.sh` passes; on a database refreshed first, the script then a
  second refresh leaves all 12 open problems in the last 24 hours. `TestDataScriptTest` passes.
- Files: `docs/database/sql/21_test_data_checks.sql`, `qopt-migrate/src/main/resources/db/testdata-checks/R__test_data_checks.sql`,
  `qopt-migrate/src/main/resources/qopt-migrate.yml`, `TestDataScriptTest`, `docs/database/run_all.sh`,
  `docs/database/{README,test-data}.md`, `docs/demo-account.md`, `README.md`, `LOG.md`.
- Next: the owner loads the script on the production server once (command in `docs/demo-account.md`).

## 2026-12-17 - coding role (assistant conversation history)
- Done: the owner found that reopening the AI assistant always started a new conversation. The SPA now remembers the
  conversations of a user per project in `localStorage` (ids, problem, short title, time; no answer text), continues
  the last conversation about a problem when the assistant is opened on it again (new one if the server answers 404),
  and shows a "History (N)" list in the panel to open an earlier conversation. No API change. ADR 0052.
- Files: `qopt-web/src/features/ask-assistant/` (model/history.ts, api/assistant.ts, AssistantPanel, messages),
  `docs/decisions/0052-*.md`, `LOG.md`.
- Next: a list operation in the API if history on other devices is needed; longer lifetime than 24 h is a privacy
  decision of ADR 0046.

## 2026-12-17 - review role (demonstration script of the assistant)
- Done: `docs/ai-assistant/10-demo.md`, a 12-minute script for the AI review on production with the live switch from
  Gemini to the OpenAI fallback (unreachable primary URL, redeploy) and its restore; README rows for the visible entry
  points (ADR 0051, PR 300), the conversation history (ADR 0052, PR 303) and the script; user guide and limitations
  on the history list kept per browser; `docs/frontend/README.md` no longer says the assistant is not built.
- Files: `docs/ai-assistant/{README,05-limitations,06-user-guide,10-demo}.md`, `docs/frontend/README.md`,
  `docs/ux/ux-specification.md`, `LOG.md`.
- Next: add dictation (Web Speech) to the user guide, limitations (audio goes to the browser's speech service) and the
  script once its pull request is merged.

## 2026-12-17 - review role (dictation in the assistant documents)
- Done: dictation (ADR 0053, PR 304) added to the user guide (section "Dictate a question"), the limitations (browser
  support, audio goes to the browser vendor's speech service), the README criterion table and the demonstration script
  (dictation in step 4, preparation item, troubleshooting row).
- Files: `docs/ai-assistant/{README,05-limitations,06-user-guide,10-demo}.md`, `LOG.md`.
- Next: none for the documents.

## 2026-12-17 - coding role (assistant weak points from the expert's pre-review)
- Done: an empty final answer of the primary model (no text, e.g. a tool call in the last round) now goes once to
  the fallback without tools instead of 503 at once (`ModelRouter.fallbackAfterEmptyAnswer`). Tests show that
  without Redis the assistant fails closed: 503, no model call, counted as unavailable (a store outage on send is now
  counted too). Docs: production models named in `02-architecture.md`, "14 of the 15" dialog cases, Redis as a
  single point of failure in `05-limitations.md` (sessions stay in Redis per ADR 0022).
- Files: `qopt-api/.../assistant/service/{ConversationService,llm/ModelRouter}.java`,
  `ConversationServiceTest`, `ModelRouterTest`, `docs/ai-assistant/{02-architecture,05-limitations,README,...}.md`,
  `LOG.md`.
- Next: none.

## 2026-12-17 - coding role (assistant models in the web interface)
- Done: at the owner's request an administrator chooses the assistant's models in the SPA (Administration >
  Assistant) instead of Coolify: provider (OpenAI, Gemini, Anthropic, OpenRouter, other OpenAI-compatible), model,
  key, optional address, `reasoning_effort` and prices, per slot (main and fallback), with "Test connection". Saved
  settings override the environment per slot and apply from the next message without a restart. Keys are stored
  AES-256-GCM encrypted with a key derived from `QOPT_ASSISTANT_SETTINGS_SECRET` or the existing API client secret,
  never returned (last four characters only), not readable by `app_read`. ADR 0054. Migration V25
  (`assistant_model_setting`), 4 operations (`getAssistantSettings`, `saveAssistantModel`, `removeAssistantModel`,
  `testAssistantModel`), action `CONFIGURE_ASSISTANT` (ADMINISTRATOR).
- Files: `qopt-migrate/.../V25__assistant_model_settings.sql`, `docs/database/` (schema, grants, read-role check, data
  dictionary, security), `qopt-api/.../assistant/service/settings/`, `AssistantConfiguration`, `ConversationService`,
  `AssistantSettingsController` and DTOs, `Action`, `application.yml`, `deploy/compose.prod.yml`, `docs/api/`
  (contract, examples, CHANGELOG, roles table), `qopt-web/src/features/configure-assistant/`,
  `qopt-web/src/pages/admin/AssistantSettingsPage.tsx`, mocks, `docs/ai-assistant/{deployment,04-api,06-user-guide}.md`,
  `docs/decisions/0054-*.md`.
- Next: deploy after the expert demo; the owner signs in with the ADMINISTRATOR account to use the page (the demo
  account has no such role). Then move the production keys from Coolify into the page if wanted.

## 2026-12-21 - coding role (security review)
- Done: at the owner's request a security review; fixes: CI does not run pull requests from forks on the self-hosted
  runners (`changes` skipped, `ci-ok` fails); a saved assistant key is reused only for the same provider and
  base URL; replay accepts one statement per text and runs in read-only transactions; HSTS on the SPA pages.
- Files: `.github/workflows/ci.yml`, `qopt-api/.../settings/ModelSettingsService.java`,
  `qopt-replay/.../{Workloads,workload/JdbcRunExecutor}.java`, tests, `qopt-web/nginx/security-headers.conf`,
  `docs/api/openapi.yaml`, `schema.gen.ts`, ADR 0054, `docs/backend/deployment.md`.
- Next (owner): GitHub setting "Require approval for all external contributors"; OTP for the Keycloak administrator (the admin console
  stays public: the owner signs in from changing addresses). Open: `docker.sock` in qopt-worker (root on the VM) as an accepted risk; dev npm dependencies.

## 2026-12-21 - review role (usability session kit)
- Done: after the Refined UX review (9/10, gap: no participant results in section 9.7) prepared the kit for the
  owner to run the sessions: participant profile, pre-session checklist, consent and intro script, moderator rules,
  bilingual task cards T1-T5, SUS (English original and the author's Russian translation), debrief, and a results
  workbook that computes success rates, median times, SUS scores, problem priority and the H1-H5 verdicts. No results
  entered.
- Files: `docs/ux/usability/session-kit.md`, `docs/ux/usability/usability-results.xlsx`, `docs/ux/ux-specification.md`
  (link in section 9), `LOG.md`.
- Next: owner runs 5 sessions (at least one tech lead); then fill section 9.7 from the workbook and record the design
  changes in section 10.

## 2026-12-21 - review role (repository cleanup, part 1)
- Done: at the owner's request ("less text, tables and diagrams instead") removed unused code (three Java methods,
  three SPA functions, about 150 lines of CSS no component uses) and shortened the root README, CONTEXT, PLAN and
  everything under `docs/testing/` (facts, numbers and evidence links kept; prose turned into tables and Mermaid
  diagrams; generated and validator-checked tables untouched). Added a documentation rule to `AGENTS.md`.
- Not shortened on purpose: ADRs, `LOG.md`, `docs/university/` transcriptions, recorded assistant dialogs.
- Next: the other `docs/` sections and module READMEs, one pull request per section.

## 2026-12-21 - coding role (AI assistant colours in Dark)
- Done: the assistant's gradient (banner, badge, "Explain" buttons, prompt chips) no longer turns pastel in Dark; it
  uses new fixed tokens `--color-ai-*` with white text, the same as Light. Gradient text keeps AA contrast in Dark with
  brighter shades of the same hues. ADR 0055 amends ADR 0051.
- Files: `qopt-web/src/shared/styles/tokens.css`, `qopt-web/src/features/ask-assistant/ui/ai.module.css`,
  `docs/decisions/0055-*.md`, `docs/decisions/0051-*.md`, `LOG.md`.
- Next: renew the visual snapshots of SCR-05/06 in Dark if they show the assistant.

## 2026-12-21 - review role (repository cleanup, part 2: back end)
- Done: shortened `docs/backend/` (deployment, implementation plan, criterion status, architecture, observability,
  Keycloak): prose turned into tables, an observability flow diagram, stale statements corrected; section numbers kept
  because code and workflows cite them.
- Next: `docs/ux`, `docs/database`, `docs/api`, module READMEs, the remaining sections.

## 2026-12-21 - review role (repository cleanup, part 3: UX)
- Done: `docs/ux/` specification (scope, other screens, grid, prototype rules, usability method and metrics), `figma.md`
  and the accessibility report turned from prose into tables; section numbers and IDs unchanged. The PDF export was
  not regenerated (content unchanged).
- Next: `docs/database`, `docs/api`, module READMEs, the remaining sections.

## 2026-12-21 - review role (repository cleanup, part 4: database)
- Done: `docs/database/` README, design, security and test data turned from prose into tables; stale facts fixed
  (38 tables in 9 blocks, migrations V20-V25 added to the list in design section 8, reference data counts). Section
  numbers and anchors unchanged; the generated data dictionary and the SQL scripts untouched.
- Next: `docs/api`, module READMEs, the remaining sections.

## 2026-12-21 - review role (repository cleanup, part 5: modules and other sections)
- Done: READMEs of `qopt-replay`, `qopt-api`, `qopt-verdict`, `qopt-ingest`, `qopt-worker`; `docs/checks`,
  `docs/api/strategy.md`, `docs/containerization` (metrics, containers), `docs/experiments/loop-closing`,
  `docs/realtime`, `docs/ai-assistant/05-limitations.md` turned from prose into tables and diagrams (replay pipeline,
  measurement protocol, verdict rules, ingest flow, image size chart). Stale statements fixed: `withImage` (removed
  in part 1), `noSuggestionReason` always null, "no operation changes roles", 36 → 40 operations, "back end not
  deployed", missing `assistant/` and `live/` packages. `docs/api` site build and the diagram check pass.
- Next: the remaining sections (ai-assistant, frontend, requirements, bench, run-locally, knowledge, adaptive-ui).

## 2026-12-21 - coding role (profile page)
- Done: at the owner's request a profile page (ADR 0056). `getProfile` (`GET /profile`) and `updateProfile`
  (`PATCH /profile`) for every role (action `MANAGE_OWN_PROFILE`); the new name is stored in `user_account` and then
  set on the linked Keycloak user, best effort. The SPA has "Profile" in the account menu (`/profile`): editable full
  name, read-only e-mail, roles and last sign-in; the menu shows the new initials after a change. No migration (V14
  already grants `svc_api` UPDATE on `full_name`). E-mail and password changes stay with the administrator/Keycloak.
- Files: `qopt-api/.../user/{service/OwnProfile,service/ProfileView,web/ProfileController,web/dto/Profile*}.java`,
  `UserAccountEntity`, `UserAccountRepository`, `KeycloakAdminClient`, `Action`, tests (`ProfileApiIT`,
  `OwnProfileTest`, `ApiExamplesIT`, `ActionTest`, `AccessProbeController`, `OpenApiContractIT`), `docs/api/`
  (contract, examples, CHANGELOG, roles table), `qopt-web/src/features/edit-profile/`, `qopt-web/src/pages/profile/`,
  account menu, routes, mocks, icon sprite, `docs/decisions/0056-profile-page-and-own-name.md`.
- Next: deploy with the next release.

## 2026-12-21 - coding role (less text in the web interface)
- Done: at the owner's request hints and explanations moved behind an "i" button (`InfoTip`, ADR 0058): field and
  segmented-control hints, page purpose lines, Connection and Live ingest notes, privacy note, I-08, AI assistant
  banner and panel intro, demo sign-in note. "Restart it as usual" shortened. Prompt chips of the assistant are 44 px
  high on touch screens (the adaptive layout check of SCR-06 failed on main).
- Files: `qopt-web/src/shared/ui/{InfoTip,Field,SegmentedControl,Layout}*`, pages and widgets that used the hints,
  `e2e/sc3-decision.spec.ts`, `docs/decisions/0058-*.md`, `LOG.md`.
- Next: renew the nightly visual snapshots (Docker) and the Figma frames that still show the old lines.

## 2026-12-21 - coding role (first-visit tour)
- Done: at the owner's request a tour opens on a user's first signed-in page in a browser: welcome, project switcher,
  Problems, Suggestions, Verifications, "Connect your project" (the three connection steps and a link to SCR-04),
  Administration for an administrator, account menu. Highlights the visible element on every navigation pattern;
  modal `<dialog>`, focus on each step title, Esc or "Skip tour" closes it, "Take the tour" in the account menu reopens
  it. Seen state per user in `localStorage` (`qopt.tour.seen`). ADR 0057, UX specification 5.10 and D24.
- Tests: Vitest (placement, steps, flow, skip, Esc and reopen), `e2e/product-tour.spec.ts` (flow, link to the
  connection steps, axe WCAG 2.2 AA in Light and Dark). Demo users start as having seen the tour in Vitest and
  Playwright; the system test skips it after sign-in. The adaptive layout check of SCR-06 on iphone-15 already fails
  on main (assistant prompt chips 28 px high), not changed here.
- Files: `qopt-web/src/features/product-tour/`, `qopt-web/src/widgets/app-shell/*`, `qopt-web/src/test/setup.ts`,
  `qopt-web/playwright.config.ts`, `qopt-web/e2e/product-tour.spec.ts`, `qopt-web/e2e/system/support/keycloak.ts`,
  `docs/decisions/0057-first-visit-tour.md`, `docs/ux/ux-specification.md`, `LOG.md`.
- Next: owner feedback on the step texts; deploy with the next release.

## 2026-12-21 - review role (repository cleanup, part 6)
- Done: backlog change notes (ADR 0004-0006) moved into one table; story wording unchanged. PetClinic spike report
  and its Linux reproduction rewritten as tables and two Mermaid diagrams; facts and numbers unchanged.
- Files: `docs/requirements/backlog.md`, `bench/petclinic/README.md`, `bench/petclinic/repro-2026-10-29.md`, `LOG.md`.

## 2026-12-21 - UI refresh with small charts (front-end)
- Done: approved mockups built in the SPA (ADR 0061): glow, menu counts, Problems tiles and type share bars,
  "Explain the top problem" pill (replaces the ADR 0051 banner), problem number tiles and request chart, Suggestions
  status pipeline and speedup bars, Verifications verdict counts; tablet and phone layouts compared with screenshots.
- Tests: Vitest 608 passed; Playwright chromium 47 passed; adaptive (11 devices, without visual snapshots) 168 passed
  (one zoom test flaky once, passed on rerun). Page objects follow the new UI (status pipeline, result link).
- Files: `qopt-web/src/{shared,entities,features,widgets,pages}/**`, `qopt-web/e2e/**`,
  `docs/decisions/0061-ui-refresh-with-small-charts.md`, `docs/decisions/0051-*.md`, `docs/ai-assistant/README.md`.
- Next: visual snapshots renewal (Docker); second change with hourly activity and before/after medians in the API.

## 2026-12-21 - coding role (new sign-in page)
- Done: SCR-01 rebuilt as mockup variant 3 "Big name" chosen by the owner (ADR 0059): large product name, one status
  pill (I-01 "Signed out", I-02 "Session expired", ERR-02/ERR-19 in red), one "Sign in" link, "Help" note; a light
  wanders and follows the mouse, revealing a grid and SQL. Phones use the phone mockup layout. `ProductPreview` and its
  pictures removed. Checked against the mockup by pixel diff at 1440 x 900 and 390 x 844, and on the 11 ADR 0014
  devices.
- Files: `qopt-web/src/pages/sign-in/*`, `qopt-web/src/shared/config/messages.ts`, `qopt-web/public/images/`,
  tests (`App.test.tsx`, `e2e/pages/SignInPage.ts`, `e2e/errors.spec.ts`, `e2e/system/*`), `docs/decisions/0059-*.md`,
  `docs/ux/ux-specification.md`, `docs/frontend/{README,api}.md`, `qopt-api/README.md`.
- Next: the Keycloak login page (theme `qopt`) could follow the same dark look.

## 2026-12-21 - analysis role (Experiments 1-3 on three applications)
- Done: protocol fixed before the runs; 44 defects (31 injected, 13 natural) in PetClinic, RealWorld and JHipster.
  Exp. 1: platform recall 44/44, precision 0.873, F1 0.932; B1 recall 0.614, F1 0.730. Exp. 2/3 on all 20
  suggestions: 9 accepted, median speedup 56.15x, 9/9 faster again in the independent replay, 0 harmful; without
  the gate (B2) 2/20 harmful (date-range indexes). 7 refused (masked LIMIT literal), 1 failed (`@BatchSize` on a
  `count(*)` child). T4 rerun: full scan INCONCLUSIVE twice (CV > 10%), N+1 IMPROVES (0.672).
- Files: `docs/experiments/evaluation/` (PROTOCOL, ground truth, injected code, scripts, results, figures, README),
  `docs/experiments/loop-closing/README.md`, `PLAN.md`, `LOG.md`.
- Next: usability sessions; B3 needs an LLM recommender; fix literal masking for LIMIT/FETCH and the `@BatchSize`
  advice for aggregate children.

## 2026-12-21 - coding role (mapping report and mapping checks)
- Done: ADR 0064. The starters scan the JPA/Hibernate mapping once after start and send a `MappingReport`
  (`/api/v1/ingest/mappings`, V27 `mapping_report`). The worker adds a fourth check kind, `MappingCheck`: new problem
  types `EAGER_FETCH`, `IN_MEMORY_PAGINATION`, `OPEN_SESSION_IN_VIEW`; batching settings, IDENTITY ids and unpooled
  sequences become `cause` facts on C05/C06. A finding needs trace evidence, not the mapping alone. Fix check "S"
  (restart, new report, finding gone) documented in `docs/checks/README.md` section 2a.
- Files: `qopt-protocol` (`MappingReport`, `Protocol`), `qopt-collector-core` (`MappingScanner`, `Collector`,
  `JsonWriter`, `HttpBatchTransport`), both starters (`QoptMappingReporter`, auto-configuration, property
  `qopt.mapping-report`), `qopt-migrate` V27, `qopt-ingest` (endpoint, validator, repository), `qopt-worker`
  (`checks/*Mapping*`, `EagerFetchCheck`, `InMemoryPaginationCheck`, `OpenSessionInViewCheck`, `MappingCauses`),
  reference data, API contract and examples, `qopt-web` labels, assistant prompt, `docs/database`, `docs/checks`,
  `docs/decisions/0064-*.md`.
- Next: re-trace before/after counts as a fix check ("T"); write replay in a rolled-back transaction ("W", amends
  ADR 0032).

## 2026-12-21 - coding role (connection status)
- Done: at the owner's request the platform shows whether an application is connected (ADR 0060). Collector sends an
  empty batch after 60 s without a send (`qopt.heartbeat-interval`); ingest records contact in `collector_contact`
  (V26) and counts requests with the replaced key; the API derives `LIVE`, `IDLE`, `SILENT`, `REJECTED`, `WAITING`
  (`RECEIVING` removed). Web: dot + word in the project switcher, Projects list, Problems header pill and banner,
  Connection page status block.
- Files: `qopt-collector-core`, both starters, `qopt-ingest/.../contact/`, `qopt-migrate/.../V26__collector_contact.sql`,
  `qopt-api/.../project/`, `docs/api/` (contract, examples, CHANGELOG), `docs/database/`, `qopt-web/src/entities/project/`,
  `ProjectSwitcher`, `ProjectsList`, `ProblemsPage`, `ConnectionPage`, mocks, `docs/decisions/0060-connection-status-and-heartbeat.md`.
- Next: deploy with the next release; demo applications need the new collector for `IDLE`.

## 2026-12-21 - coding role (trace before and after a fix)
- Done: ADR 0065, method T. After each analysis the worker stores `problem_trace_measure` (V29) for every problem
  whose endpoint had requests: requests, executions of the statement (a batch counts once), statements of the
  endpoint, largest batch. `ProblemDetail.trace` compares the first detection with the newest later analysis
  (FEWER/SAME/MORE, 10 % tolerance); SCR-06 shows a "Before / after" table.
- Files: V29 migration, `docs/database` (schema, grants, dictionary), worker `AnalysisRepository.measureTrace`,
  `AnalysisService`, API `ProblemSearch*`, `ProblemDetails`, `ProblemMapper`, DTOs `TraceComparison`/`TraceMeasure`,
  `openapi.yaml`, CHANGELOG, `qopt-web` `TraceCompare`, tests, `docs/checks/README.md`, ADR 0065.
- Next: method W (write replay in a rolled-back transaction, amends ADR 0032).

## 2026-12-21 - coding role (write replay, method W)
- Done: ADR 0066 (amends 0032). C05 on a single-row INSERT now stores a `BATCH_WRITE` suggestion (V30
  `batch_write_recommendation`). The worker replays the INSERT on the copy with rows copied from the table: N single
  statements vs one JDBC batch, every run rolled back. `changesData` is false for this kind, so Verify works.
- Files: `qopt-replay` (`InsertShape`, `BatchWriteChange`, `BatchWriteWorkload`, `Verifier`), V30 and `docs/database`,
  worker (`WriteOneByOneCheck`, `Recommendation`, `ReplaySpec*`, `SnapshotReplayRunner`), API
  (`BatchWriteRecommendation`, `ProblemTexts.changesData`), `openapi.yaml`, CHANGELOG, web label, ADR 0066.
- Next: UPDATE/DELETE loops and C06/C09/C18 stay on T.

## 2026-12-21 - architecture and coding role (MCP endpoint for AI agents)
- Done: owner chose "read + start verification". `POST /api/v1/mcp` (stateless Streamable HTTP, 10 tools, five
  reused from the assistant), agent keys (V31, per person and project, `READ`/`VERIFY`, 90 days, digest only), three
  profile operations (contract 45 operations, examples), profile card "AI agents" with the Claude Code command.
- Files: `qopt-migrate/.../V31__agent_keys.sql`, `qopt-api/.../agent/**`, `qopt-api/.../security/AgentKey*`,
  `SecurityConfig`, `docs/api/**`, `docs/database/**`, `docs/agents/README.md`, `docs/decisions/0063-*`,
  `docs/backend/observability.md`, `qopt-web/src/features/manage-agent-keys/**`, `LOG.md`.
- Next: deploy; try with Claude Code on the demo project; thesis section on the closed loop.

## 2026-12-21 - activity series and before/after medians (API + charts)
- Done: API fields for the mockup charts (ADR 0062): `activity` on problems (24 hourly or 7/30 daily buckets, one
  grouped query per page), `beforeMedianMs`/`afterMedianMs` on suggestions and verifications, `speedup` on
  verifications. SPA: queries area chart, Calls sparkline, before→after dumbbells, Speedup column, "Why it failed";
  short tile headings on phones as in the mockup.
- Tests: qopt-api verify with ITs green (statement budgets list 5, detail 10 with ADR 0065; examples recorded); Vitest 613 passed;
  Playwright chromium 47 passed; adaptive (11 devices, without visual snapshots) 168 passed.
- Files: `qopt-api/src/main/java/**/{problem,suggestion,verification}/**`, `docs/api/openapi.yaml`,
  `docs/api/examples/**`, `qopt-web/src/**`, `docs/decisions/0062-activity-series-and-medians-in-the-api.md`.
- Next: visual snapshots renewal (Docker).

## 2026-12-21 - devops role (prod not updated)
- Found: no deployment since 2026-12-17 16:54 UTC. Every `ci` push run on `main` since then failed (secret-scan on
  `CONTEXT.md`, starter coverage 79 %, system test reading the old Problems row), so `deploy.yml` skipped. #326 fixed
  all three (checked locally: gitleaks clean, starters 81.5 %). Its run then waited behind the nightly run, which shared
  the `ci-refs/heads/main` concurrency group (mutation is long).
- Done: nightly and manual runs get their own group (`-nightly`), so a merge and its deployment are never held back.
  `system` now waits for `java`: run of 6e11fa7 had java killed by OOM (7.7 GB of 8 GB, 37 containers) while the
  compose stack ran on the other runner of the same host.
- Files: `.github/workflows/ci.yml`, `docs/cicd/README.md`.
- Next: watch the first green push run deploy.

## 2026-12-21 - devops role (SonarQube gate loosened)
- Done: owner's decision: the gate fails only on a blocker bug or a critical/blocker vulnerability (was: any bug or
  vulnerability). Two minor findings had blocked main: java:S6218 (record with byte[]) and java:S5845 (test assertion).
- Files: `scripts/ci/sonar-gate.sh`, `docs/testing/README.md`.

## 2026-12-21 - devops role (fast gates on main)
- Done: owner's decision (target 7 min): a push to `main` runs only the fast set of the changed parts (unit tests,
  Checkstyle, SpotBugs, web lint/types/component tests, API lint) plus secret-scan, and gates the deployment. Integration tests, coverage, SonarQube,
  Playwright, system, database-scripts, observability and libraries-jdk17 move to the nightly run (and label
  `full-ci`). A nightly failure no longer stops a deployment.
- Files: `.github/workflows/ci.yml`, `.github/workflows/deploy.yml`, `docs/cicd/README.md`, `docs/testing/README.md`.

## 2026-12-21 - coding role (tour: centred welcome, continues after the connection link)
- Done: the welcome card was measured while the dialog was still closed (size 0), so it sat right of and below the
  middle; the dialog now opens in a layout effect before measuring, the card size ignores the entrance scale and a
  ResizeObserver re-measures. "Open connection steps" now opens SCR-04 and the tour goes on with the remaining steps
  instead of ending. ADR 0057 updated; e2e checks the welcome card is centred.
- Files: `qopt-web/src/features/product-tour/ui/ProductTour{.tsx,.test.tsx}`, `qopt-web/e2e/product-tour.spec.ts`,
  `docs/decisions/0057-first-visit-tour.md`, `LOG.md`.

## 2026-12-21 - coding role (self sign-up)
- Done: Keycloak registration on (e-mail as user name); first browser sign-in of a new Keycloak user creates a platform account with `QOPT_SIGN_UP_ROLE` (default DEVELOPER, empty = off); an e-mail of another account is never taken. ADR 0067.
- Files: `deploy/keycloak/realm-qopt.json`, `scripts/keycloak/check-realm.sh`, `qopt-api` (`AccountSignIn`, `PlatformOidcUserService`, `SecurityProperties`, `application.yml`, tests), `docs/api/guides/authentication.md`, `docs/backend/keycloak.md`, `docs/decisions/0067-self-sign-up.md`.
- Next: switch registration on in the prod realm (admin console; realm import is IGNORE_EXISTING).

## 2026-12-21 - devops role (fully local run, next to a project's test compose)
- Done: owner asked to run everything locally (nothing leaves the machine) and to collect the SQL of a project's own
  isolated test compose. `docker-compose.local.yml` adds `qopt-bootstrap` (project `local` with a fixed key from
  `.env`), the fixed-name network `qopt-collect` for `qopt-ingest` and `qopt-worker`, optional
  `QOPT_ANALYSIS_JDBC_URL` (plans on the test DB) and a 30 s analysis interval. `scripts/local/qopt-local.sh`
  (up, starter, key, analyse via the Kafka event, report from `v_problem_list` as `qopt_report`, selftest, down).
  Checked in the cloud container: images built, stack healthy, example test compose sent a batch over
  `qopt-collect` (202), analysis found N+1, chatty request and two full scans on the test DB; results kept after the
  test compose was removed.
- Files: `docker-compose.local.yml`, `scripts/local/`, `docs/run-locally.md` (1.6), `.env.example`,
  `scripts/docker/stack-smoke.sh` (config check of the overlay), `LOG.md`.
- Next: try it with the owner's real project compose (Spring Boot 3 or 4 app with the starter).

## 2026-12-22 - coding role (the assistant explains a suggestion)
- Done: owner asked that the AI assistant also explains suggestions. New prepared question `EXPLAIN_SUGGESTION` with
  `suggestionId`; `get_suggestion` is now a tool of the chat too (one implementation for chat and agents). **Explain**
  on the suggestion card, in the Suggestions list and on Verify suggestion. ADR 0068.
- Files: `qopt-api/src/main/{java/**/assistant,java/**/agent/service,resources/assistant}`, `docs/api/openapi.yaml`,
  `docs/ai-assistant/`, `qopt-web/src/{features/ask-assistant,pages/suggestions,pages/verify,widgets/problem-details}`.
- Next: check an answer of the real model in production; renew the visual snapshots of SCR-06, SCR-07 and SCR-10 (Docker).

## 2026-12-22 - coding role (verification result: answer first)
- Done: UX review of SCR-09 and three mockups; owner chose B. One column: fix with Copy, large answer with the 95% range
  and run bars, decision line, evidence tabs (sections on a phone, `?show=` in the URL). Recharts removed. ADR 0069, D25.
- Files: `qopt-web/src/{widgets/verification-result,features/decide-suggestion,pages/verification,shared/ui/CodeLine*}`,
  `qopt-web/e2e/`, `docs/ux/`, `docs/frontend/`, `docs/testing/qa/03-test-cases/`.
- Next: renew the visual snapshots `scr-09*` (Docker) and the Figma frames of SCR-09.

## 2026-12-22 - coding role (visual snapshots renewed)
- Done: all 42 reference images (SCR-04, 05, 06, 07, 09, 09 Reject dialog, 16) made again in the Playwright container.
  Old and new images compared: the differences come from ADR 0051, 0058, 0060, 0061, 0068 and 0069. A second run
  passed 42 of 42 in UTC and in another time zone.
- Files: `qopt-web/e2e/__screenshots__/`.
- Next: Figma frames of SCR-09.

## 2026-12-22 - design role (Figma frames of SCR-09)
- Done: SCR-09 redrawn in Figma to match the build (ADR 0069): page 05 (17 light frames, 3 of them new: Plans,
  Conditions, History; 2 dark), page 06 (9 prototype frames, links kept), page 07 (accessibility board), page 08
  (10 adaptive frames). File version "SCR-09: the answer first (ADR 0069)"; the old look is in the version before it.
  17 PNG exports and pages 4-5 of `adaptive-layouts.pdf` replaced.
- Files: `docs/ux/figma.md`, `docs/ux/ux-specification.md`, `docs/ux/accessibility-report.md`, `docs/ux/figma/`,
  `docs/ux/adaptive/`.
- Next: none.

## 2026-12-22 - coding and analysis role (repeatable verdicts, second run of Experiments 1-3)
- Done: a clear effect is decided on a noisy baseline (ADR 0070); the replay measures `LIMIT` queries, the right parent
  key and `count(*)` children (ADR 0071); `BrowserSignInIT` signs in with the user name Keycloak has after an e-mail
  change. Experiments 2 and 3 repeated for all 21 suggestions: 20 measured (was 12 of 20), 15 accepted, 0 harmful,
  median speedup 12.56x (was 56.15x), same verdict in 19 of 20 repeats (13 of 20 with the old rule). Precision with the
  mapping checks of ADR 0064: 0.825 (was 0.873).
- Files: `qopt-{verdict,replay,worker,collector-core,service-commons,web,api}/`, `docs/experiments/evaluation/`,
  `docs/decisions/{0070,0071}*`.
- Next: put the new numbers into the thesis (3.11, abstract, conclusion); replay repeated child ids of a projection
  query; new primary keys for a replayed batch write.

## 2026-12-22 - coding role (Spring Boot 4.2.1)
- Done: dependency update of PR 332 with the fixes it needs: the API sets `instance` in problem responses itself,
  springdoc stays on 3.2.0 (Jackson 2), one Swagger UI version. The nightly scan needs the new Tomcat.
- Files: `pom.xml`, `qopt-*/pom.xml`, `qopt-api/src/main/java/.../error/ProblemInstanceConfig.java`, `.github/dependabot.yml`.
- Next: check the next nightly run.

## 2026-12-24 - coding role (simpler password policy)
- Done: passwords need 7 characters, a Latin letter and a symbol instead of 12 characters (ADR 0072, owner's decision);
  own texts for the password errors of the sign-up form. `check-realm.sh` had failed since ADR 0067 (the e-mail
  became the user name); fixed, 86/86 passed.
- Files: `deploy/keycloak/`, `scripts/`, `qopt-api` (`AddUserRequest`), `qopt-web` (add user), `docs/`.
- Production: the realm policy was changed in the admin console. The new texts are not shown there: the Coolify
  resource is still pinned to `b49f7d8` (entry of 2026-12-07), so no later change in `deploy/` reaches the server. The
  label `qopt.theme-version` of pull request 356 rested on a wrong guess (an old container) and has no effect.
- Open question: set the resource back to `HEAD`? The owner decides.

## 2026-12-24 - coding role (project members)
- Done: a project is visible only to its owner, members and administrators, in the list, every API path, agent keys and
  the assistant (ADR 0073). Every role registers projects; the owner manages members and the key. The demo account stays
  a member of the demo projects.
- Files: `V33__project_members.sql`, `qopt-api/.../project/`, `qopt-web/src/pages/settings/MembersPage.tsx`,
  `docs/api/`, `docs/database/`, `docs/ux/ux-specification.md`.
- Next: after the deployment add members to projects of other accounts; decide on e-mail verification at sign-up.

## 2026-12-23 - coding role (nightly scans)
- Done: the nightly run after the Spring Boot update passes except two scans. Licence names of allowed licences and the
  module `qopt-scenario` added. Accepted until 2027-02-28, no free fix exists: 3 CVEs in the HTTP client inside
  docker-java 3.7.1 (local socket only) and 12 in Spring 6.2.19 (compile only, Boot 3 starter).
- Files: `.trivyignore.yaml`, `config/`, `pom.xml`.
- Next: look for a docker-java release after 3.7.1 before 2027-02-28.

## 2026-12-24 - coding role (PetClinic demo for the usability test)
- Done: public fork `petclinic-qopt-demo`: PetClinic with 12 problem types, generated data (40,000 owners) and Query
  Optimizer in one Docker Compose. In the cloud: all 12 types found, sign-in works, the `Pet.visits` fix gets Improves
  (4x, 20 runs). On an Apple Silicon Mac: images pulled and built, not started.
- Files: `docs/ux/usability/petclinic-demo-answers.md`, `docs/ux/README.md`.
- Next: start the demo on a Mac; tester instruction.
- Open questions: none.

## 2026-12-24 - review role (usability test on the PetClinic demo)
- Done: at the owner's request the usability test runs on the real platform with petclinic-qopt-demo instead of
  the Figma prototype. Short Russian guide for the participant with a picture (start, sign-in, rules), expected
  answers per task added to the answers page, kit points to the demo. Participant report is a Google Doc (six tasks).
- Files: `docs/ux/usability/{tester-guide.md,img/first-sign-in.png,petclinic-demo-answers.md,session-kit.md}`, `LOG.md`.
- Next: owner runs the sessions; then section 9.7.

## 2026-12-24 — Trial run of the usability test (Claude, not a participant)

- Done: participant report moved to a Google Form (PR 362). Claude ran the whole test once on a fresh
  petclinic-qopt-demo: start to `Ready` 2 min 46 s (images already built), sign-up of a new account works,
  tasks 1–6 completed. Answer for task 2 now names the frame the UI shows. Trial answer is in the form's sheet,
  marked as not a participant; it is not used in section 9.7.
- Found: sign-up password needs 12 characters with no hint before typing; share of time is 100 % on 9 rows;
  "0.8× faster" for a slower, rejected fix in Verified fixes; Inconclusive when the whole range is below 1x.
- Files: `docs/ux/usability/{petclinic-demo-answers.md,session-kit.md}`, `LOG.md`.
- Next: owner runs the 5 sessions; then section 9.7.

## 2026-12-25 - coding role (MCP report for the work account)
- Done: MCP tool `get_report` (statistics and every open problem with place in code and fix, in one call) and
  `scripts/local/qopt-local.sh mcp` (local agent key + `claude mcp add` command). ADR 0080. Fixes #388.
- Files: `qopt-api/.../agent/service/{AgentConfiguration,McpServer,tool/GetReportTool}.java`, `AgentMcpIT`,
  `scripts/local/qopt-local.sh`, `docs/agents/README.md`, `docs/run-locally.md`, `docs/decisions/0080-*.md`.
- Next: owner tries it; report fixes of #366-#387 flow into the tool.

## 2026-12-25 - coding role (findings of the system test)
- Done: 22 defects of the owner's system test recorded (#366-#387, DEF-27 to DEF-48) and fixed (#390). ADR 0074: verdict from
  the interval against the neutral zone, unknown share, evidence of mapping checks, replay on the version of the copy,
  time of one request, first administrator with all roles. Migration V32.
- Evaluation: the new rule on the saved runs keeps accepted suggestions, median speedup and harmful share; same verdict
  on repeat 20/20 (19/20 before).
- Known: cause of one failed first sign-in not found; lazy loads outside a transaction not listed.
- Files: `qopt-{worker,verdict,replay,api,migrate,web}`, `docs/decisions/0074-*.md`, `docs/testing/qa/06-defect-log.md`.
- Next: repeat the system test; rerun Experiment 1.

## 2026-12-25 - analysis role (third run of Experiment 1)
- Done: Experiment 1 repeated on commit `0bf2607` after ADR 0074; protocol committed before the run. Precision 0.833
  (65/78), recall 44/44, F1 0.909; B1 unchanged (F1 0.730). Two false positives gone, the same 21 suggestions.
- Correction: RealWorld `Comment.author` is a false positive; the second run had counted it as true (0.813 instead of
  0.825 with the right label).
- Files: `docs/experiments/evaluation/` (protocol, report, results, `analyse.py`), `PLAN.md`, ADR 0074.
- Next: Experiments 2 and 3 stay those of the second run.

## 2026-12-25 - front-end role ("Ask AI" and the assistant beside a page)
- Done: shared parts for the problem types and problem details pages: `AskAiButton` and `AssistantPanel layout="side"`, also as a sheet on phones (ADR 0083). No page uses them yet; existing entry points did not change.
- Files: `qopt-web/src/features/ask-assistant/`, `qopt-web/src/shared/ui/Dialog.*`, `docs/decisions/0083-ask-ai-beside-a-description.md`.
- Next: the problem types page and the problem details panel use them.
- Open questions: none.

## 2026-12-25 - implementation role (upload of database copies)
- Done: SCR-12 rebuilt from the approved mockup: upload in 8 MB parts up to 2 GB, continues after a break, server folder
  with its real path, delete; administrators may add a copy too. ADR 0078, migration V37, volume `snapshot-uploads`,
  five new API operations, mockup and comparison in `docs/ux/mockups/database-copies/`.
- Decided: a deleted copy keeps its row, so results stay; a file of the server folder is never erased by the platform.
- Known: uploads need the new compose file in production, not only new images; until then the page says "Upload is not
  available on this server yet." (I-20).
- Next: common release with the other four works of 2026-12-25; check on the site.

## 2026-12-25 - coding role (catalogue of problem types)
- Done: page "Problem types" (SCR-18, ADR 0084) with everything the platform can find, open to guests; `GET /problem-types`
  from one file next to the checks, so a check without its card does not build; "New" mark, counts of the project, link to its
  problems. The assistant explains a type (3 templates, conversation about a `problemType`).
- Files: `qopt-service-commons/.../problem-types.json`, `qopt-api/.../problemtype/`, `qopt-web/src/pages/problem-types/`,
  `docs/ux/mockups/problem-types/`, `docs/decisions/0084-problem-types-catalogue.md`.
- Next: common release with the other pages of this day.
- Open questions: none.

## 2026-12-25 - front-end and API role (readable problem details)
- Done: a problem opens as a wide panel beside a short list, with a headline in words, one picture of how bad it is, the
  fixes beside their queries and "Ask AI" (ADR 0081). API: `topQueries`, `measure`, plainer titles; no migration. The
  old "Explain with AI assistant" button and the inline chat are removed. Approved mockups are in the repository.
- Files: `qopt-web/src/{pages/problems,widgets/problem-details,widgets/problems-table}`, `qopt-api/.../problem/`,
  `docs/api/`, `docs/ux/mockups/problem-card/`, `docs/decisions/0081-*.md`.
- Next: Figma frames of SCR-05 and SCR-06, PDF of the specification.
- Open questions: none.

## 2026-12-25 - coding role (Live page: response times per endpoint)
- Done: page Live (SCR-15) as in the approved mockup: average response and its database share, slowest and fastest
  endpoint, all endpoints for 5 minutes to all time, application or tests, links to problems and suggestions. The
  collector measures each request; hourly totals keep "all time" fast. ADR 0076, migration V34, `getEndpointAnalytics`.
- Files: `qopt-{protocol,collector-core,ingest,migrate,api,web}`, both starters, `docs/ux/mockups/live-page/`.
- Next: deploy the platform first, then the applications with the new collector.

## 2026-12-26 - coding role (background work)
- Done: scheduled jobs, message listeners, async methods and Temporal activities are collected as runs with an id and a
  name, analysed like requests and verifiable (ADR 0086, DEF-49). Result rows are counted. Live page: filter by kind of
  work, total database time, marks "New" and "longer". Migration V38, new module `qopt-temporal`.
- Files: `qopt-{collector-core,temporal,protocol,ingest,migrate,api,worker,web}`, both starters, `docs/`.
- Next: deploy the platform first, then the applications. Two checks: a connection held during a remote call, a job
  that reads the same rows again.
- Open questions: none.

## 2026-12-25 - coding role (join indexes, one cause, stricter evidence)
- Done: DEF-50 to DEF-54 of the system test (#399-#403) fixed (#405), ADR 0085. Index from join conditions and correlated subqueries;
  findings of one missing index have one lead (V39); an index on the wrong table shares the suggestion of the missing one;
  eager associations only with extra queries; no unbounded result for a constant condition.
- Files: `qopt-worker/.../analysis/`, `qopt-migrate/.../V39__one_missing_index_one_cause.sql`, `qopt-api`, `qopt-web`,
  `docs/checks/README.md`, `docs/decisions/0085-*.md`, `docs/testing/qa/`.
- Next: rerun Experiment 1.
- Open questions: none.

## 2026-12-26 - release role (release 0.10.0)
- Done: release notes with the upgrade order, screenshots of the changed pages. Before the deployment: the integration
  tests of the previous version pass on the schema with V34-V39, and the migrations leave the existing demo data
  unchanged. No database dump was taken on the server.
- Files: `docs/releases/0.10.0.md`, `docs/api/CHANGELOG.md`, `qopt-web/e2e/`.
- Deployed: `2d52e57`; Coolify now takes `deploy/` from this commit (`docs/backend/deployment.md` 11.8).
- Next: try an upload on the site; a regular automatic dump of the production database; full measurement of the collector's overhead.

## 2026-12-26 - analysis role (fourth run of Experiment 1)
- Done: Experiment 1 repeated on commit `71a3067` after ADR 0085; protocol committed before the run. Precision 0.867
  (65/75), recall 44/44, F1 0.929; B1 unchanged. Three false positives gone: two eager joins (ADR 0085), one unbounded
  result (counted rows, ADR 0086). The same 21 suggestions, so Experiments 2 and 3 stay those of the second run.
- Files: `docs/experiments/evaluation/` (protocol, report, results), `PLAN.md`, ADR 0085.

## 2026-12-26 - coding role (held connections, rows read again)
- Done: two checks. C19 finds requests and runs that keep a database connection without SQL, C20 finds jobs that read the
  rows of their previous run again and write nothing. The collector measures both; no value or hash leaves the
  application. ADR 0087, migration V40.
- Files: `qopt-{protocol,collector-core,ingest,migrate,worker,api,web}`, `docs/`.
- Next: deploy the platform first, then the applications.
- Open questions: none.

## 2026-12-26 - coding role (fix plan)
- Done: page Fix plan (SCR-19): chosen fixes go through test, decision, change of the code and a check on new requests;
  MCP tools `get_fix_plan` and `mark_code_changed` (ADR 0091, migration V41). "Create pull request" through Claude Code
  in GitHub Actions and Project settings > GitHub (SCR-20, ADR 0092, V42), marked beta. US5.5 changed by the owner.
- Fixed on the way: test of a batch write with ids from a sequence.
- Checked: full run by hand on a test application (`docs/testing/fix-plan-2026-12-26.md`). The workflow in GitHub
  Actions has not run yet.
- Files: `qopt-api/.../fixplan/`, `qopt-replay`, `qopt-web/src/pages/{fix-plan,settings}`, `docs/ux/mockups/fix-plan/`.
- Next: first real run of `qopt-fix.yml` with a token and a Claude key.
- Open questions: none.

## 2026-12-26 - coding role (compare two versions of the application, step 1)
- Done: the collector sends the version of the application, each run keeps it, and the API compares two versions per
  endpoint, job, activity and listener: statements, database time, whole time, verdict. ADR 0090, migration V43,
  `listVersions`, `compareVersions`. Marked as measured, not as proven.
- Files: `qopt-{protocol,collector-core,ingest,migrate,verdict,api,web}`, both starters, `docs/api/`.
- Next: a screen; then both versions started under equal conditions.

## 2026-12-26 - coding role (Versions page, SCR-21)
- Done: the page "Versions" shows what became slower or faster between two versions, for test runs and for normal use,
  on desktop and phone, as in the approved mockup.
- Files: `qopt-web/src/pages/versions`, navigation, `docs/ux/mockups/versions/`, `docs/ux/ux-specification.md`.
- Next: both versions started under equal conditions; the second view of the page.

## 2026-12-26 - coding role (both versions under equal conditions, steps 2 and 3)
- Done: module `qopt-compare` runs the images of two versions on copies of one database, in rounds of random order,
  without a way to real systems, and compares time, queries and result. HTTP request, scheduled job, Kafka listener and
  Temporal activity covered by `ComparisonIT`. ADR 0093.
- Measured: one version compared with itself gives "No difference" 10 of 10 times (goal 9).
- Files: `qopt-compare/`, `docs/comparisons/`, `docs/decisions/0093-*.md`.

## 2026-12-26 - coding role (page Versions: verified in a test, not tested; steps 4 and 5)
- Done: `--upload` sends a result to the platform (`POST /api/v1/ingest/version-tests`, table `version_test`, V43); the
  page Versions shows it as "Verified in a test" with the changed queries, and lists recorded work that sends a changed
  query but was not tested. Several scenarios in one call, images from the command line, examples for GitHub Actions
  and GitLab CI.
- Files: `qopt-{protocol,migrate,ingest,api,compare,web}`, `docs/{api,comparisons,database,ux}`.
- Next: deploy the platform before the new command line is used with `--upload`; try it on a real application.
- Open questions: whether the platform itself may ever start comparisons (today it cannot).

## 2026-12-26 - coding role (effect of the collector on the application, NFR1)
- Done: measured PetClinic and background work with and without the collector, before and after the speed-up of PR 407,
  and with a failing platform.
- Result: p95 +15% (limit 5%), CPU +18% (limit 3%): **NFR1 not met**; before the speed-up +35% and +31%. No request
  failed; with a working platform no event was lost.
- Files: `docs/experiments/collector-overhead/`, NFR1 rows in `docs/testing/`, `PLAN.md`.
- Next: sampling of HTTP requests as a property (US1.3), then measure again.

## 2026-12-26 - coding role (cheaper collection, sampling of HTTP requests)
- Done: ADR 0094: the place in the code is remembered, lighter JDBC proxies, `qopt.sample-rate`; NFR1 measured again.
- Result: all requests collected: p95 +5.6% (was +15%), CPU +4.7% (was +18%); the intervals contain the limits, so NFR1
  is undecided. Sampling showed no gain on ordinary pages: part of the cost comes from four more libraries in the jar.
- Files: `qopt-collector-core`, both starters, `docs/experiments/collector-overhead/`.
- Next: one library instead of four; measure sampling again.

## 2026-12-27 - coding role (one library per starter)
- Done: ADR 0095: the starters contain core, protocol and datasource-proxy; cheaper key and connection check in the core.
- Result: a lookup of a missing file costs PetClinic +0.3% instead of +5.0%; statements and places unchanged.
- Files: `pom.xml`, both starters, `qopt-temporal`, `qopt-collector-core`, `docs/experiments/collector-overhead/PROTOCOL.md`.
- Next: fourth series of the overhead measurement, 30 blocks.

## 2026-12-27 - coding role (walk through the sections of releases 0.10.0 and 0.11.0)
- Done: every new section used by hand on the full local stack, desktop and phone: catalogue, problem card, Live, upload
  of a database copy (wrong file, lost connection, resume), Fix plan up to "Works live", Versions. All work.
- Fixed: a new user's project list marked every menu section as open; on phones long problem titles were cut without a
  sign and the "i" hung below the page title; Versions showed "1.1×" beside a range of 1.11 to 1.18.
- Files: `qopt-web/src/{widgets,shared/ui,pages/versions}`, reference images.

## 2026-12-27 - coding role (review of the criterion Real-time analytics)
- Done: p95 per step in the chart of the Live page (API 0.12.0); two replicas of `qopt-api` measured under load and with a
  restart of one, ADR 0047 accepted; PetClinic with the collector prepared for the public platform (`deploy/live-demo/`).
- Result: 350 statements per second, 1,000,000 stored: median 306 ms before, 39 ms after the fix of the totals; no event
  lost. A stopping replica held its streams silent for 30 s: fixed in `LiveStreams` and in the page.
- Files: `qopt-api/.../live`, `qopt-web/src/{pages/live,entities/project}`, `scripts/testing/realtime/`,
  `docs/{realtime,api,decisions,ux,backend}`.
- Next: start PetClinic on the server, stop the random generator, measure the delay to the browser in production.

## 2026-12-27 - coding role (nightly run after the version comparison)
- Done: a comparison of a scheduled job no longer answers "Different result" because of ids: the sequences of the three
  database copies get the same position before the first run. Test: the new sample version writes a report at its start.
- CI: the dependency scan builds without the container tests; the web job and the JDK 17 job get 45 minutes.
- Files: `qopt-compare`, `.github/workflows/ci.yml`, ADR 0093.
- Next: check the next nightly run.

## 2026-12-27 - coding role (collector overhead, fourth series)
- Result, 30 blocks: p95 +2.7% [1.2; 4.2], requirement 15% and goal 5% met; CPU +4.5% [3.5; 5.6], goal 3% not met.
- Files: `docs/experiments/collector-overhead/`, NFR1 rows in `docs/testing/`, `PLAN.md`.
- Next: own wrapper for connections, cheaper sending, fewer stack walks; then measure again.

## 2026-12-27 - coding role (own wrapper for connections)
- Done: `CollectedConnection` instead of the reflection proxy of datasource-proxy; the call stack of a settled statement
  is walked at most every 10 seconds. Profile of one pair of JVMs: the collector's code takes 1.0% of the CPU, before 2.1%.
- Checked: same statements and places on PetClinic as before (55,880, N+1 found).
- Files: `qopt-collector-core`, ADR 0094, protocol of the fifth series.
- Next: fifth series, 30 blocks.

## 2026-12-27 - coding role (collector overhead, fifth series)
- Result, 30 blocks: p95 +3.5% [2.3; 4.6], requirement 15% and goal 5% met; CPU +4.2% [3.4; 5.0], goal 3% not met. The
  own wrapper for connections halved the collector's code in the profile, the measured CPU hardly changed.
- Files: `docs/experiments/collector-overhead/`, NFR1 rows in `docs/testing/`, `PLAN.md`.
- Next: steps series, which part of the starter causes the rest.

## 2026-12-27 - coding role (nightly run, second part)
- Done: the output of a trigger command is read directly instead of through a file in the shared temporary directory;
  `qopt-compare` added to the own modules of the licence check, two more spellings of MIT; two false Sonar findings about
  unclosed containers accepted with their reason.
- Checked: Sonar gate and licence report run locally, both pass. In the nightly run of 27 December the JDK 17 job took
  24 minutes and the web job 21.
- Files: `qopt-compare`, `pom.xml`, `config/license/own-modules.properties`.

## 2026-12-27 - coding role (nightly run, third part)
- Cause of the last red job: the test of a scheduled job ran it every 1.5 s, while replacing the database, connecting and
  waiting can take longer on the CI runner; then every attempt meets another run. Reproduced with a slower reset.
- Done: the test uses 4 s; the instruction asks for 4 s or more instead of 2.
- Files: `qopt-compare` (test), `docs/comparisons/README.md`.

## 2026-12-27 - coding role (real-time, a real application on the public platform)
- Done: PetClinic with the collector runs as the Coolify application `qopt-live-demo` and feeds the project
  `petclinic-live`; the demo account is a member. The generator of random batches is stopped and its folder removed from the server.
- Result, stored batch to browser in production: n = 150, median 135 ms, p95 1.2 s, max 2.2 s, clock error up to 50 ms.
- Found: the owner list of PetClinic without a search renders 20,002 page links, p95 about 12 s, 2% of it in the database.
- Files: `docs/realtime/`, `docs/backend/deployment.md` 11.9, `docs/demo-account.md`, `PLAN.md`.
- Open: the cause of the 9 delays above 1 s; a screenshot of the public page on a real phone.

## 2026-12-27 - coding role (collector overhead, steps series)
- Result, 10 blocks: collecting costs about 1.7% of the CPU [0.0; 3.5]; the library, filter and interceptor no more than
  starting the same application twice, which itself differed by 1.5% [0.2; 2.8]. The CPU goal of 3% stays "not met".
- Files: `docs/experiments/collector-overhead/`.
- Next: nothing planned; less CPU would mean collecting less.

## 2026-12-27 - coding role (new sections on the live site)
- Fixed: a problem that belongs to no endpoint (eager association, duplicate index, Open Session in View) had an empty
  activity series, so "Problem queries" showed 0 beside 63 calls. Its query is now counted at every endpoint.
- Files: `qopt-api/.../problem/persistence/ProblemSearchImpl.java`, `ProblemsApiIT`, ADR 0062.

## 2026-12-27 - coding role (own runner for Create pull request)
- Done: Project settings > GitHub writes the labels of an own runner into `qopt-fix.yml` (SCR-20, V-22, ADR 0092).
- Files: `qopt-web/src/pages/settings/RepositoryPage.tsx`, `docs/`.
- Next: first real run on the Hetzner runner in the test repository.
- Open questions: none.

## 2026-12-27 - coding role (Claude for the assistant)
- Done: Claude is asked through Anthropic's Messages API with tools, effort and its thinking returned; choosing Anthropic
  in Administration > Assistant fills in the model, the effort and the prices.
- Checked: unit tests against a local server; no request with a real key yet.
- Files: `AnthropicClient`, `ProviderHttp`, `ModelSlotCard.tsx`, ADR 0096, `docs/ai-assistant/`.
- Next: the owner enters a key; then the Russian N+1 explanation and a verification result are asked in production.

## 2026-12-27 - coding role (Claude corrects and reviews pull requests)
- Done: `fix-pr.yml` corrects a pull request whose `ci` failed, `review-pr.yml` reviews those of other developers (ADR 0097).
- Files: `.github/workflows/`, `scripts/ci/pr-fix.sh`, `docs/cicd/README.md`.
- Next: the owner adds the secret `CLAUDE_CODE_OAUTH_TOKEN`; then a first real run on a pull request that fails.

## 2026-12-27 - release role (first real run of Create pull request)
- Done: second runner on `qopt-ci-2` for `qopt-fix-plan-demo` (owner's approval). "Create pull request" ran for real:
  Claude Code changed the code on that runner, qopt opened the pull request, its tests pass.
- Files: `docs/testing/fix-plan-2026-12-26.md`, `docs/cicd/README.md`, ADR 0092.
- Next: a run with a fine-grained token on the public site, with merge and live check.
- Open questions: none.

## 2026-12-27 - coding role (first real run of fix-pr)
- Done: `fix-pr` corrected a bug made on purpose (PR 437, closed). Fixed on the way: download of the logs, sandbox for the commands.
- Files: `.github/workflows/fix-pr.yml`, `scripts/ci/pr-fix.sh`, ADR 0097.
- Next: first run of `review-pr` on a pull request of another developer.
- Open questions: none.

## 2026-12-28 - coding role (second system test by the owner)
- Done: DEF-55 to DEF-64 and the check `FK_WITHOUT_INDEX` (C21), ADR 0098, V44 to V46, API 0.13.0.
- Files: `qopt-worker` (checks), `qopt-replay`, `qopt-api` (fix plan, versions, MCP), `qopt-collector-core`, starters,
  `qopt-temporal`, `docs/checks/README.md`, `docs/testing/qa/06-defect-log.md`.
- Next: Experiment 1 again: the new check adds findings in RealWorld (`comments.article_id`, `articles_tags.tag_id`,
  `article_favorites.user_id`, perhaps `articles.author_id`). Deploy the platform before the new starters.
- Open questions: none.

## 2026-12-28 - coding role (two defects found by repeating Experiment 1)
- Done: DEF-65 (catalog of a restored copy read completely) and DEF-66 (mapping report of an application without a name).
- Files: `RestoredAnalysisDatabase`, `AnalysisDatabase`, `AnalysisRepository`, `CollectorConfig`, `MappingScanner`.
- Next: Experiment 1 on the fixed version.
- Open questions: none.

## 2026-12-28 - coding role ("Won't fix" mark of a problem)
- Done: a tech lead marks a problem as "Won't fix" with a reason and takes it back; grey in the list, not counted as
  open, kept by later analyses. ADR 0099, V47, API 0.14.0.
- Files: `qopt-migrate`, `qopt-api` (problem), `qopt-web` (`features/wont-fix`, list, details), `docs/api`,
  `docs/database`, `docs/ux/ux-specification.md`.
- Next: none.
- Open questions: none.

## 2026-12-28 - research role (Experiment 1, fifth and sixth run)
- Done: Experiment 1 on `5342b79` (found DEF-65 and DEF-66) and on `b0150f6`: precision 0.872 (68/78), recall 44/44, F1 0.932.
- Files: `docs/experiments/evaluation/` (protocol, README, results), ADR 0098, `PLAN.md`.
- Next: 4 new `BATCH_WRITE` suggestions have no measurement in Experiments 2 and 3.
- Open questions: none.

## 2026-12-28 - coding role (one row above the problems)
- Done: title, status, search and "Filters" of the Problems page in one row; the queries chart shows its values and
  opens Live. ADR 0100.
- Files: `qopt-web` (`features/filter-problems`, `pages/problems`, `widgets/problems-overview`, `shared/ui/charts`),
  `docs/ux/ux-specification.md`.
- Next: none.
- Open questions: none.

## 2026-12-28 - coding role (queries inside a run on the Live page)
- Done: block "Queries" in the details of an endpoint, listener, job or activity: typical run, slowest run, average.
  Nothing new is collected. ADR 0101, API 0.15.0, no migration.
- Files: `qopt-api` (live), `qopt-web` (`pages/live/RunQueries`), `docs/api`, `docs/ux/mockups/run-queries`.
- Next: none.
- Open questions: none.

## 2026-12-28 - UX research role (tester guide with screenshots)
- Done: tester guide rewritten step by step with four annotated screenshots of the current UI (no task answers):
  access to the private repositories, start, sign-in, where things are, verification flow, repeat run (`P1-повтор`).
  Expected answers updated for demo `273d24f` (28 problems, all 15 types).
- Files: `docs/ux/usability/tester-guide.md`, `docs/ux/usability/img/guide-*.png`,
  `docs/ux/usability/petclinic-demo-answers.md`.
- Next: participants 2-5 and P1's repeat on the updated demo; then section 9.7.
- Open questions: none.

## 2026-12-28 - DevOps role (PetClinic with every problem type on the server)
- Done: `petclinic-qopt-demo` moved to platform `9905a50` with examples of all 15 problem types (its PR 1, `273d24f`);
  the same code runs on the server at https://petclinic.kulebiakin.com behind a password and feeds `petclinic-live`.
- Files: `deploy/live-demo/` removed, `docs/backend/deployment.md` 11.9, `docs/realtime/README.md` section 7.
- Next: database copy for `petclinic-live`, then check all 15 types in production; access of Coolify to the
  repository before it becomes private.
## 2026-12-28 - UX research role (current screenshots in the docs)
- Done: screenshots of the adaptive layout (SCR-05, SCR-06 on 8 devices) and of the verification result in the
  frontend README retaken from the current demo build (one-row Problems header, wide problem panel). Pictures that
  record a past result (test reports, experiments, CI runs, realtime checks, mockups, Figma frames) stay as they are.
- Files: `docs/adaptive-ui/screenshots/`, `docs/frontend/demo-verification-result.png`.
- Next: none.
- Open questions: none.

## 2026-12-28 - coding role (repositories through a GitHub App)
- Done: "Connect GitHub" creates the GitHub App of the platform, a repository is chosen in a list, the workflow arrives
  as a pull request for GitHub's or an own runner. ADR 0102, V48, API 0.16.0.
- Files: `qopt-migrate`, `qopt-api` (fixplan), `qopt-web` (`pages/settings/RepositoryPage`, CSP), `docs/api`,
  `docs/database`, `docs/ux/ux-specification.md`, `docs/agents/README.md`.
- Next: create the App in production and run "Create pull request" for a demo repository.
- Open questions: none.

## 2026-12-28 - coding role (progress of a running verification)
- Done: the progress page shows the step and the run (it stayed on "Step 0 of 4"); a verification whose worker stopped
  ends as failed instead of running for ever. Steps 2 and 3 renamed after what the replay does. ADR 0103, V49,
  API 0.17.0.
- Files: `qopt-replay`, `qopt-worker` (verification), `qopt-api` (verification), `qopt-web`, `qopt-migrate`, `docs`.
- Next: move `petclinic-qopt-demo` to this version.
- Open questions: none.

## 2026-12-28 - UX research role (tester guide: port taken)
- Done: the guide says how to move each port of the demo through `.env` (a tester's port 8080 was taken by another
  container).
- Files: `docs/ux/usability/tester-guide.md`.
- Next: task 7 (pull request from qopt) once it works with `petclinic-qopt-demo`.
- Open questions: none.

## 2026-12-28 - UX research role (tester guide: tasks in the guide, task 7)
- Done: the six tasks written into the guide, the form link at the top, task 7 (apply the accepted fix through the
  Fix plan and check it live) with its steps; the same task added to the Google Form.
- Files: `docs/ux/usability/tester-guide.md`, `docs/ux/usability/img/guide-5-change-code.png`.
- Next: score today's session after Andrei describes its course.
- Open questions: none.

## 2026-12-28 - coding role (assistant refused "How do I fix it?")
- Done: the three offered questions about a problem are prompt templates, and the scope of the system prompt includes
  changes in application code. ADR 0104, API 0.18.0. Not tried with a real model yet.
- Files: `qopt-api` (assistant prompts), `qopt-web/src/features/ask-assistant`, `docs/ai-assistant`, `docs/api`.
- Next: ask the three questions for each problem type in production after the deployment.

## 2026-12-28 - UX research role (tester guide: pull request from the site)
- Done: optional task 8 in the tester guide: a pull request from the Fix plan on the site (project `petclinic-live`).
- Files: `docs/ux/usability/tester-guide.md`, `docs/ux/usability/img/guide-6-pull-request.png`.
- Next: redo the Fix plan screenshots after its redesign.
- Open questions: none.

## 2026-12-28 - coding role (code in code blocks)
- Done: SQL, plans and fixes that stood as plain monospace text are in a block with "Copy": problem card, Plans tab,
  Live, Versions, Problem types, Fix plan (principle 4 of the UX specification). Endpoints, file names and places in
  code inside a line stay as text.
- Files: `qopt-web` (`shared/ui/CodeLine` and the pages above).
- Next: lighter problem page, mockup first.
- Open questions: none.

## 2026-12-28 - review role (issues on GitHub)
- Done: 13 outdated issues closed (#4, #5, #7, #10-#12, #14, #17, #18, #24, #25, #27, #199), #64 and #214 brought up to
  date, issues for DEF-24 (#478) and DEF-25 (#479); DEF-21 and DEF-22 closed in the defect log, US6.1 marked as built.
- Files: `docs/testing/qa`, `docs/testing/report/technical-report.md`, `docs/ux/ux-specification.md`.
- Next: fix DEF-24 in the UX specification.
- Open questions: #1, #2 and #26 (done or dropped?).

## 2026-12-28 - operations role (PetClinic deploys itself)
- Done: a merge into `main` of `petclinic-qopt-demo` deploys PetClinic on the server (1 min 27 s, measured); only the
  owner may merge there; testers have their own branch `usability-test`.
- Files: `docs/backend/deployment.md` 11.9.
- Next: a key for the service and the build before that repository becomes private.
- Open questions: none.

## 2026-12-28 - testing and backend role (system test: advice that did not work)
- Done: 16 defects of a manual system test (DEF-67 to DEF-82, #482-#496, #498) fixed, ADR 0105: transactions of a
  request are collected (V50), plans for PostgreSQL 12 to 15, advice for one-to-one, implicit casts, rare values, locks
  and separate transactions, one held connection problem per endpoint, errors of Temporal activities unchanged. API 0.19.0.
- Files: `qopt-collector-core`, `qopt-temporal`, `qopt-worker`, `qopt-api`, `docs/checks`, `docs/testing/qa`.
- Next: repeat Experiment 1, since checks and advice changed; #497 (fast calls inside a transaction).
- Open questions: none.

## 2026-12-28 - review role (e-mail addresses removed)
- Done: the experts' addresses removed from two transcriptions and one PDF (added on 2026-10-29 by an agent in PR #23) and
  from issue #24; all files, PDFs, pictures, issues and pull requests searched for others; the rule in `AGENTS.md` is explicit.
- Files: `docs/university`, `AGENTS.md`.
- Open questions: none.

## 2026-12-28 - usability agent
- Done: tester guide task 7 after the second session: Accept does not add to the plan; press "Code is changed" only after the change is applied; restart PetClinic; where to find the page to open (endpoint in the problem title).
- Files: docs/ux/usability/tester-guide.md.
- Next: next participant session on usability-test with platform eab7077.

## 2026-12-28 - coding role (link to the code in GitHub)
- Done: "Open in GitHub" beside the place in the code of a problem and under the assistant's answer to "Where is it in
  the code?", when the project has a connected repository. ADR 0106, API 0.20.0.
- Files: `qopt-api` (`fixplan`), `qopt-web` (`entities/problem`, `widgets/problem-details`, `features/ask-assistant`),
  `docs/api`.
- Next: check the links in production on `petclinic-live`.
- Open questions: none.

## 2026-12-28 - testing role (two nightly tests that failed)
- Done: `ProjectAccessIT` knows the operations only for an owner or an administrator and the required parameter of
  `/live/queries` (the access rules were right); `ApiExamplesIT` no longer depends on the random name, port and field
  order of the GitHub App manifest.
- Files: `ProjectAccessIT`, `ExampleFiles`, `GitHubApp` (sorted manifest), three examples in `docs/api/examples`.
- Next: none.
- Open questions: none.

## 2026-12-28 - backend role (transactions that prove nothing)
- Done: two regressions of ADR 0105 (DEF-83, DEF-84, #505, #506): statements with auto-commit get no transaction number, Open
  Session in View counts as one session, and the `GROUP BY` fix keeps its parent statement for the replay. V51 (comment).
- Files: `HeldConnections`, `NPlusOneDetector`, `AnalysisService`.
- Next: the full check of the PetClinic demo with the new library.
- Open questions: none.

## 2026-12-28 - backend and frontend role (test result: the whole request)
- Done: a verification measures the time of each query in its runs; the result page compares one request before and
  after, query by query with a total, plans closed below (ADR 0108, API 0.22.0). Queries per request of a batch write fixed.
- Files: `qopt-replay`, `qopt-worker`, `qopt-api`, `qopt-web`, `docs/api`, `docs/ux`, `docs/database/design.md`.
- Next: none.
- Open questions: none.

## 2026-12-28 - UX and coding role (one path from a problem to its fix)
- Done: a problem has fixes, a fix has tests, the plan holds the chosen fixes; one pair "Add to plan" (green) and "Reject"
  (red) under the fix; tabs To do, In plan, Fixed, Rejected; "Check live" asks first and can be taken back; the address
  of the application makes the link to open; Suggestions and Verifications left the menu. ADR 0107, migration V52.
- Files: `qopt-api` (`fixplan`, `problem`), `qopt-web`, `docs/api`, `docs/database`, `docs/ux/ux-specification.md` (D28).
- Next: settings on one page, the remaining pages of the new design, new Figma frames and SC3 diagram.
- Open questions: none.

## 2026-12-28 - UX and coding role (settings and account on one page)
- Done: project settings are one page with four rows that show their state; GitHub has a path of three steps; profile and
  display settings are one Account page; Projects, Live and Versions show what to do next; texts behind "i". ADR 0109.
- Files: `qopt-web` (`pages/settings`, `live`, `versions`, `problem-types`, `profile`, `projects-list`), `docs/ux` (D29).
- Next: new Figma frames, SC3 diagram, visual snapshots.
- Open questions: none.

## 2026-12-28 - UX and coding role (owner's feedback on the live site)
- Done: "Too many queries per request" is a group; a colour per family of types; one list in the Fix plan, a test is
  advised and an untested fix is marked in the pull request; page Fixed; banner while the site is updated. The list of
  problems asks for every status (rejected and fixed ones were missing on the server). ADR 0110.
- Files: `qopt-web`, `qopt-api` (`fixplan`), `docs/api`, `docs/ux/ux-specification.md` (D30, SCR-22).
- Next: new Figma frames, SC3 diagram, visual snapshots.
- Open questions: none.

## 2026-12-28 - UX research role (tester guide for the one-path design)
- Done: tester guide, answers and seven annotated screenshots match the one-path design (demo `usability-test` at
  `ae21adc`, platform `c8af90a7d221`); task 7 steps: tick the fix, By hand or Claude Code, Check live, Open page.
- Files: `docs/ux/usability/tester-guide.md`, `petclinic-demo-answers.md`, `img/guide-*.png`.
- Next: participant P3 on this version; results only from the form.
- Open questions: none.

## 2026-12-29 - UX and coding role (usability sessions P3 and P4)
- Done: reviewed the two sessions on the new design and changed the site (ADR 0111): problems under their endpoint, two buttons to change the code, "Check again" and "Test again", explained states and percentages, fix names that say what to do, times of requests on Live, search and filter by several endpoints, tour with the AI agent step. The live check accepts a faster query for slow-query fixes made by hand. API 0.24.0. Transcripts, names and session reviews stay outside the repository.
- Files: `docs/decisions/0111-endpoint-groups-and-clear-next-steps.md`, `docs/api/`, `docs/ux/ux-specification.md`, `PLAN.md`, `qopt-api/.../fixplan`, `problem`, `live`, `agent`, `qopt-web/src`, `qopt-web/e2e`.
- Next: take the new version into the PetClinic demo and retake the screenshots of the tester guide; fill UX specification 9.7 when all sessions are done.
- Open questions: none.

## 2026-12-29 - UX research role (demo and tester guide for the new version)
- Done: the demo takes platform `ab78a90bf8d8` and starts without "pull access denied"; the whole path was run on a GitHub runner, fresh and as an update; tester guide, answers and seven screenshots match the new buttons and groups.
- Files: `docs/ux/usability/tester-guide.md`, `petclinic-demo-answers.md`, `img/guide-*.png`; demo branch `usability-test` at `b4e8af8`.
- Next: participant P5 on this version. Open from P3 and P4: one fix for several problems shown once, tests that start by themselves, a button instead of opening pages by hand, a search in the demo that is really slow.
- Open questions: none.

## 2026-12-29 - coding role (figures per query)
- Done: hourly totals per query (V53) written by qopt-ingest, `getQueryStatistics` with origins (HTTP, Kafka, Temporal, jobs and others), queries by time, mean or number, and their open problems (ADR 0112). No change of the collector. API 0.25.0.
- Files: `docs/decisions/0112-figures-per-query-on-the-live-page.md`, `V53__query_hourly.sql`, `docs/database/`, `docs/api/`, `qopt-ingest/.../IngestRepository.java`, `qopt-api/.../live`.
- Next: the Live page in the look the owner chooses; then the cheap new signals of the collector with an overhead measurement.
- Open questions: the look of the page (three mockups).

## 2026-12-29 - coding role (outcomes of requests and runs)
- Done: `qopt.run-outcomes`, off by default: failed requests, messages, jobs and activities, wait and attempt of Temporal activities, unread messages of Kafka topics (ADR 0113). The rule for the measurement is fixed before its runs.
- Files: `docs/decisions/0113-outcomes-of-requests-and-runs.md`, `qopt-protocol`, `qopt-collector-core`, both starters, `qopt-temporal`, `docs/experiments/collector-overhead/PROTOCOL.md` and `scripts/`.
- Next: outcomes series; if it passes, store and show the values.
- Open questions: none.

## 2026-12-29 - coding role (Live page with moving dots)
- Done: the Live page in the look the owner chose (ADR 0112): queries of the last minute as moving dots, one filter by type (HTTP, Kafka, Temporal, jobs, async), list of queries that opens to SQL, code and problems; endpoints stay as a second list. `getQueryStatistics` also answers with single executions (`latest`). Layout, zoom and accessibility checks pass on all devices.
- Files: `qopt-web/src/pages/live`, `qopt-api/.../live`, `docs/api/`, `docs/ux/ux-specification.md`, `docs/ux/mockups/live-monitoring/`, `docs/decisions/0112-figures-per-query-on-the-live-page.md`.
- Next: finish the overhead series of `qopt.run-outcomes` (4 of 10 HTTP blocks done) and the background series with a control, then keep only what fits the rule.
- Open questions: none.

## 2026-12-30 - coding role (outcomes on Live, measured)
- Done: the outcomes series is evaluated by its rule: HTTP, jobs, `@Async` and Temporal fit and are on by default; Kafka does not (+6.4% CPU per message, limit 5%) and stays off behind `qopt.listener-outcomes`, with RabbitMQ and JMS, which were not measured. The platform stores the values (V54) and Live shows failed requests and runs, retries, waiting and unread Kafka messages. API 0.26.0.
- Files: `docs/decisions/0113-outcomes-of-requests-and-runs.md`, `docs/experiments/collector-overhead/`, `V54__run_outcomes.sql`, `docs/database/`, `docs/api/`, `qopt-collector-core`, both starters, `qopt-ingest`, `qopt-api/.../live`, `qopt-web/src/pages/live`.
- Next: update the platform first, then the applications with the new starter.
- Open questions: none.

## 2026-12-30 - coding role (simpler windows, a fix that is back)
- Done: simpler endpoint and query details on Live, fixed problem and project settings, as in the mockup the owner approved. The live check counts only requests after the latest start; a fix that a later version takes out shows "The problem is back" (ADR 0114, V55, API 0.27.0).
- Files: `docs/decisions/0114-a-fix-counts-only-in-the-running-version.md`, `V55__fixed_numbers_of_one_version.sql`, `docs/api/`, `qopt-api/.../fixplan`, `qopt-web/src/pages/live`, `pages/settings`, `widgets/problem-details`, `entities/fix-plan`.
- Next: none.
- Open questions: none.
