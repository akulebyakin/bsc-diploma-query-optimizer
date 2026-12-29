# Database design

Design decisions of the platform database. Tables and columns: `data-dictionary.md`; roles, passwords and masking:
`security.md`; test data: `test-data.md`.

## 1. Purpose and choice of database

**What it stores:** the system of record (ADR 0002, 0007): users and roles, projects, snapshots, collected SQL,
analysis runs, problems, recommendations, verifications with raw measurements and verdicts, audit trail, assistant
settings. Not a log or settings dump (rubric note 1): every story of epics E1-E5 and E7 reads or writes these tables.

| Choice | Reason |
|---|---|
| Relational OLTP | strongly related data (verdict → verification → recommendation → problem → project) that must never break: foreign keys and constraints (section 3); many short transactions that succeed or fail together (section 4); access by "rows of one project", served by B-trees |
| PostgreSQL | permissive licence (ADR 0007); already needed for snapshots and replay (ADR 0005); partial and expression indexes, `CHECK`, triggers, procedures, column privileges, materialized views, `jsonb`, BRIN. Pinned `postgres:18.0`; scripts need 15+ |
| No OLAP store | reports are small per-project aggregations: views and one materialized view (section 6); a warehouse adds a second store and a load process no story needs |
| No NoSQL | fixed structure; a document store loses the integrity the verification gate depends on |
| No data layers | `ingest_batch` + `statement_event` keep what the collector sent. At scale, `statement_event` is the table to partition by time; its BRIN index on `started_at` already supports time-range retention |

## 2. Structure and normalization (third normal form)

53 tables in 9 blocks (`schema/blocks-overview.png`, `schema/logical-schema.png`; list in `data-dictionary.md`):

| Block | Tables | Purpose |
|---|---|---|
| 1 Reference | 8 | Fixed code lists (roles, types, statuses, verdicts) and allowed status transitions |
| 2 Users | 2 | Users and their roles |
| 3 Projects | 2 | Connected applications, registered snapshots |
| 4 Workload | 6 | Collected statements and the values they share (SQL text, fingerprint, endpoint, code location) |
| 5 Analysis | 6 | Runs, problems, detections per run, type-specific evidence and named facts (ADR 0050) |
| 6 Recommendations | 9 | Proposals, type-specific details, problems they address (ADR 0034), status history, the fix plan (ADR 0091), assistant answers (ADR 0027) |
| 7 Verification | 4 | Scenario versions (ADR 0026), replay jobs, raw run times, verdicts |
| 8 Audit | 1 | Change log |
| 9 Settings | 1 | Assistant model settings, key encrypted (ADR 0054) |

**Relationship types**

| Type | Examples |
|---|---|
| One-to-many | project → batches, statements, problems; recommendation → verifications; verification → measurements |
| Many-to-many (link table) | users ↔ roles (`user_role`); users ↔ projects (`project_member`); problems ↔ analysis runs (`problem_detection`, with the load of that run); recommendation ↔ further problems (`recommendation_problem`) |
| One-to-one | `verification_run` → `verification_verdict`; `problem_detection` → `n_plus_one_evidence` / `full_scan_evidence`; `recommendation` → one subtype table (PK is also FK) |
| Optional (nullable FK) | statement → endpoint, code location; problem → endpoint; actions → user (`ON DELETE SET NULL`) |
| Self-describing | `recommendation_status_transition` relates `recommendation_status` to itself |

**Normal forms**

| Form | How it is met |
|---|---|
| 1NF | one value per column, no repeating groups: roles, detections, runs are separate tables. `jsonb` columns: section 3.4; `audit_log.changed_columns` is only displayed |
| 2NF | composite keys (`user_role`, `problem_detection`, evidence tables, transitions) have no partial dependency: call count depends on problem AND run (`problem_detection`); problem type on the problem only (`problem`) |
| 3NF | SQL text stored once (`statement_text`), fingerprint once (`query_fingerprint`); endpoints and code locations are own tables; type-specific details in subtype tables, not nullable columns; every code references a reference table; derived values (median, p95, speedup, latest problem metrics) computed by views |

**Deliberate redundancy.** `endpoint_hourly` holds sums of `request_event`, written in the same transaction, so that
"all time" reads a few rows per hour (ADR 0076); `query_hourly` does the same for `statement_event` (ADR 0112). Child tables repeat `project_id` (e.g. `statement_event`): every query filters by project,
and composite foreign keys use it so all referenced rows belong to the SAME project. Being part of the foreign keys,
it cannot disagree with the parent. `problem_key` and `recommendation_key` are hashes written once: the stable identity
to find the same problem again in the next run (US2.1, US2.2).

## 3. Data integrity

### 3.1 Keys
| Kind | Where |
|---|---|
| Surrogate `bigint GENERATED ALWAYS AS IDENTITY` | entity tables (the application cannot insert its own) |
| Natural / composite | reference tables (`code`); link and detail tables |
| Business identity (unique) | project name, token digest, `lower(email)`, `(project_id, problem_key)`, `(project_id, recommendation_key)`, `(project_id, sql_sha256)`, snapshot file per project |

### 3.2 Foreign keys and delete rules
Counts after `run_all.sh` (PostgreSQL catalog): 49 foreign keys, 27 unique constraints, 91 `CHECK` constraints.

| Rule | Where |
|---|---|
| Composite FK `(id, project_id)` | keeps a whole chain in one project (statement, text, endpoint, code location, batch; problem and run; recommendation and snapshot of a verification) |
| `ON DELETE CASCADE` | child meaningless without parent: project data, detail and subtype rows, measurements and verdict, roles of a deleted user |
| `ON DELETE SET NULL` | "who did it" (creator, requester, actor): history survives; users are normally deactivated, not deleted |
| `NO ACTION` (default) | everything else, e.g. an SQL text still used by statements |

### 3.3 Constraints
| Kind | Examples |
|---|---|
| `NOT NULL` | every required column; each nullable column documents its NULL meaning in the data dictionary |
| `CHECK` | non-negative durations and counts; share 0-1; ≥ 10 measured runs (US4.2); SHA-256 as 64 lower-case hex; token digest 32 bytes; e-mail form; password hash bcrypt or Argon2id only; `CREATE INDEX` form of DDL; `finished_at >= started_at`; FAILED has a reason; SKIPPED full-scan step has no plans; ratio inside its interval |
| Partial unique index | `verification_run_one_active_uq`: one waiting or running verification per recommendation |
| Triggers (section 5) | detail row matches parent type; allowed status transitions; VERIFIED only with a verdict; evidence only while a job runs |

### 3.4 Use of JSON (`jsonb`)
The rubric forbids unstructured JSON without a designed model unless it is described and justified. Five columns
use `jsonb`, each with a fixed, documented structure and a `CHECK` on the top-level type:

| Column | Structure | Why not separate tables |
|---|---|---|
| `statement_event.params` | Array of parameter shapes defined by the collector contract (`qopt-protocol`, `ParamShape`): type, length bucket, prefix flag. Never values (US1.4). | Read only as a whole by parameter synthesis (ADR 0005); one row per parameter would multiply the largest table by the parameter count with no query that filters by a single parameter. |
| `orm_fix_recommendation.orm_changes` | Array of objects `{type, target, snippet}`, e.g. `{"type":"BATCH_SIZE","target":"pets -> visits.pet_id","snippet":"@BatchSize(size = 32)"}`; types `BATCH_SIZE`, `DEFAULT_BATCH_FETCH_SIZE`, `JOIN_FETCH`, `GROUP_BY_QUERY` (ADR 0071), `FIND_ALL_BY_ID` (ADR 0098), `ENTITY_GRAPH` (ADR 0105); `snippet` is code only. Written by `qopt-worker` and read by `qopt-api` through the shared record `OrmChange` in `qopt-service-commons` (ADR 0033). | Displayed as a list; never filtered or joined. |
| `verification_run.evidence` | Object built by `VerificationRepository` from the `Evidence` and `VerificationResult` of `qopt-replay`: the change, server settings, snapshot and container details, measurement and synthesis settings, the statements and workload of both variants, execution plans, `beforeQueries` and `afterQueries` (`label`, `sql`, `statements`, `nanos` of each query in one execution of the workload, ADR 0108) and timestamps; for an N+1 fix also `nPlusOne` (batch form and size, latency per statement, statements per replayed request, ADR 0035); and `scenario`, the replay as a scenario document of `qopt-scenario` (ADR 0026), to rerun it headless. | Archived evidence of a finished job (ADR 0005), shown as a whole. Every queried value (seeds, latency, limits, image digest, raw times, verdict) has its own column or table. |
| `assistant_answer.answer` | The raw answer of the assistant's provider as JSON (candidates with SQL, placeholders and an explanation; ADR 0027), kept to judge and repeat the answer. | Evidence shown as a whole; what is queried (outcome, provider, model, tokens, prompt hash) has its own columns, and every candidate used is a recommendation. |
| `scenario_version.document` | A scenario document of schema version 1 (`qopt-scenario/src/main/resources/scenario.schema.json`, ADR 0026, ADR 0042): the change, parameter shapes and fixed values, measurement, synthesis, container and verdict settings. Validated by the API before it is stored. | Its structure is owned by the JSON Schema, which also serves the headless runner; the database stores and returns it as a whole, and the values a verification used are copied into the columns of `verification_run`. |

## 4. Transactions

Spring `@Transactional`, isolation READ COMMITTED (PostgreSQL default).

| Operation | Transaction boundary | Why |
|---|---|---|
| Ingest of one collector batch (US1.1) | `ingest_batch`, new SQL texts, fingerprints, endpoints, code locations and all its `statement_event` rows in ONE transaction | A batch is stored completely or not at all; on error the collector gets an error response and nothing is stored (US7.1 acceptance: invalid data are not stored). Shared rows are created with `INSERT ... ON CONFLICT DO NOTHING` on their unique keys, so two parallel batches cannot create duplicates. |
| Analysis run (US2.1, US2.2) | Run row, problem upserts, `problem_detection` and evidence rows, then `CALL complete_analysis_run(run_id)` in ONE transaction | Problem statuses (OPEN / NOT_DETECTED; WONT_FIX stays) always match a complete run; a failed run leaves no partial results. Execution plans on the snapshot copy are obtained BEFORE this transaction, so it stays short. |
| Start of a verification (US4.1) | Insert `verification_run` with status QUEUED | The partial unique index rejects a second active job for the same recommendation even if two users click at the same time. |
| Running a verification | Short transactions: QUEUED → RUNNING; measurements in batches; verdict insert | The container work takes minutes and is NOT inside a database transaction. Storing the verdict, finishing the job and setting the recommendation to VERIFIED happen in one transaction (trigger, section 5). On error the job is set to FAILED with a reason. |
| Decision of a tech lead (US5.2) | `UPDATE recommendation SET status = ...` | The trigger checks the transition and writes the history row in the same transaction. |

Every transaction for a signed-in user starts with `SET LOCAL qopt.current_user_id = '<id>'` (optionally
`qopt.status_reason`), read by the triggers of `audit_log` and `recommendation_status_history`. `SET LOCAL` ends with
the transaction, so a pooled connection never keeps the previous user. Measured replay runs execute on the isolated
snapshot copy inside `BEGIN ... ROLLBACK` (ADR 0005), never in this database.

## 5. Logic in the database: functions, procedures, triggers

All are in `sql/03_functions_triggers.sql`.

| Object | Kind | Business rule | Why in the database |
|---|---|---|---|
| `trg_set_updated_at` | trigger on 4 tables | `updated_at` is always the time of the last change | Cannot be forgotten by any code path |
| `trg_check_detail_type` | trigger on 5 detail tables | N+1 details only for N+1 problems, index DDL only for index recommendations, and so on | Cross-table rule that a foreign key cannot express |
| `trg_forbid_type_change` | trigger | Type of a problem and kind of a recommendation never change | Protects the subtype rule above |
| `trg_recommendation_status_check` | trigger | Only transitions listed in `recommendation_status_transition`; VERIFIED needs a finished verification with a verdict | Core rule of the thesis: a recommendation is "verified" only with evidence (ADR 0001) |
| `trg_recommendation_status_history` | trigger, `SECURITY DEFINER` | Every status change is recorded with user and reason | Complete history although the application has no write access to the history table |
| `trg_verdict_completes_verification` | trigger | Storing a verdict finishes the job (DONE) and sets an unverified recommendation to VERIFIED, in the same transaction | The three changes cannot get out of step |
| `trg_measurement_requires_running` | trigger | Raw times can be added only while the job runs | Evidence cannot be added after the verdict |
| `complete_analysis_run(run_id)` | stored procedure | Problems found by the run become OPEN, problems not found become NOT_DETECTED, WONT_FIX stays (ADR 0099) | One set-based statement instead of row-by-row updates from Java |
| `trg_audit_row` | trigger, `SECURITY DEFINER` | Change log for users, roles, projects, snapshots, recommendations, verifications, and the mark "Won't fix" of a problem | Complete even for changes made outside the application |
| `mask_email`, `mask_full_name` | functions | Masking of personal data | Used by the masked views (`security.md`) |
| `current_platform_user_id` | function | Reads the session setting | Shared by the triggers |
| `refresh_endpoint_daily_stats()` | function, `SECURITY DEFINER` | Refreshes `mv_endpoint_daily_stats` (plain the first time, then `CONCURRENTLY`) | Only the owner may refresh a materialized view; the worker calls the function instead of holding the owner's password (V15, ADR 0017) |

`SECURITY DEFINER` functions run with the rights of the owner `app_admin` and have a fixed `search_path`, so they
cannot be redirected to other objects.

## 6. Views

All are in `sql/04_views.sql`.

| View | Used by | What it simplifies |
|---|---|---|
| `v_problem_list` | Problem list (US5.1), ranking (US2.4) | Latest metrics of each problem, endpoint, SQL, code location and the rank inside the endpoint (window function `rank()`); the lead finding of the same query and the finding's subject |
| `v_verification_summary` | Comparison view (US5.2) | Median and p95 of one request before and after (from raw runs, warm-ups excluded, divided by the requests of a run), speedup and its interval, verdict |
| `v_recommendation_overview` | Recommendation list | Each recommendation with its latest verification and verdict (`LATERAL` join); requester shown masked |
| `v_user_account_masked` | Read-only role, support | Users with masked e-mail and name (`security.md`) |
| `mv_endpoint_daily_stats` (materialized) | Trend per endpoint and day | Aggregation over the largest table, refreshed by a scheduled job through `refresh_endpoint_daily_stats()` with `REFRESH MATERIALIZED VIEW CONCURRENTLY` (readers are not blocked; needs the unique index on it) |

## 7. Indexes

Rules: PostgreSQL creates indexes for primary keys and unique constraints automatically, but NOT for foreign keys;
every foreign key column that is used for joins or for deletes of the parent has an index. Additional indexes
follow the queries of the user stories.

| Index | Type | Query it serves |
|---|---|---|
| `user_account_email_lower_uq` | unique, on expression `lower(email)` | Sign-in by e-mail regardless of letter case; prevents two accounts that differ only in case |
| `statement_event_project_request_idx` | B-tree, partial (`request_id IS NOT NULL`) | N+1 detection groups statements by request (US2.1); statements outside requests are never needed there |
| `statement_event_endpoint_started_idx` | B-tree with `INCLUDE (duration_ns)` | Load per endpoint and time window (problem list, live metrics); the included column allows index-only scans |
| `request_event_project_started_idx` | B-tree | Requests of a project in a time window (Live page, ADR 0076); longer periods read `endpoint_hourly` |
| `query_hourly_uq` | unique, `NULLS NOT DISTINCT`, starts with `(project_id, hour)` | Totals per query of a day or longer (Live page, ADR 0112); finds the row a batch adds to |
| `request_event_version_idx` | B-tree, `(project_id, app_version, endpoint_id)`, partial: version known | Runs of one version of the application, for the comparison of two (ADR 0090) |
| `version_test_versions_idx` | B-tree, `(project_id, before_version, after_version, tested_at)` | Newest tests of two versions (page Versions, ADR 0093) |
| `request_event_endpoint_started_idx` | B-tree, `(endpoint_id, started_at DESC)` | Last runs of rare background work for the analysis (ADR 0086) |
| `statement_event_started_brin` | BRIN | Time-range scans and retention on an append-only table whose rows arrive in time order; a few pages instead of a large B-tree |
| `problem_open_endpoint_idx` | B-tree, partial (`status = 'OPEN'`) | Default filter of the problem list (US5.1) |
| `verification_run_one_active_uq` | unique, partial | Business rule: one active job per recommendation |
| `verification_run_queue_idx` | B-tree, partial (`status = 'QUEUED'`) | The worker picks the oldest waiting job |
| `verification_run_project_requested_idx` | B-tree, `(project_id, requested_at DESC)` | Verification list of a project, newest first (`GET /projects/{projectId}/verifications`, V17) |
| `user_account_idp_subject_uq` | unique constraint | Sign-in through Keycloak finds the account by its subject (V16, ADR 0019) |
| `verification_measurement_variant_idx` | B-tree, partial (`NOT is_warmup`) | Median and p95 per variant in `v_verification_summary` |
| `analysis_run_project_started_idx` | B-tree, descending | Latest runs of a project |
| `audit_log_occurred_brin` | BRIN | Audit by time range |
| Foreign key indexes (`*_idx` on `*_id` columns) | B-tree | Joins and parent deletes |

The full list with definitions is in `data-dictionary.md` under each table. The project itself is about missing
indexes; its own schema is checked with the same rule of thumb it recommends: an index must serve a known query.

## 8. Versioning of the structure

| Rule | |
|---|---|
| Only Flyway changes the structure | migrations in `qopt-migrate/src/main/resources/db/migration/`, applied as `app_admin` by the job `qopt-migrate` (ADR 0017); checksums in `flyway_schema_history`; the schema history is the Git history of that folder |
| `V<n>__*` | applied once, never edited; `R__reference_data.sql` is repeatable and idempotent (`ON CONFLICT DO UPDATE`) |
| Test data | separate location `db/testdata`, `demo` profile only |
| New objects | checklist in `security.md` section 3 (each migration header repeats it) |
| Reference DDL | `docs/database/sql/`; `SchemaMatchesDocumentationIT` checks migrations give the same structure and rights |

| Migration | Content |
|---|---|
| `V1`-`V4` | Earlier form of 6 tables (PLAN.md Phase 2a) |
| `V4_1__app_grants.sql` | Interim grants for `qopt_app` (role of the removed `qopt-platform`), replaced by `V12` |
| `V5__reference_tables.sql` + `R__reference_data.sql` | Block 1; `CHECK (... IN (...))` lists replaced by foreign keys |
| `V6__users_and_roles.sql` | Block 2, `project.created_by_user_id`, `updated_at` |
| `V7`, `V7_1` (Java), `V7_2` | Block 4 normalized: new shared tables, rows moved in Java, old columns dropped |
| `V8__normalize_analysis.sql` | `problem_detection`, evidence and recommendation subtype tables; rows moved from the wide tables |
| `V9__snapshots_and_verification.sql` | `database_snapshot`, Block 7, `recommendation_status_history`, `audit_log` |
| `V10__functions_and_triggers.sql` | Section 5 |
| `V11__views_and_masking.sql` | Section 6 |
| `V12__grants.sql` | `sql/05_grants.sql` |
| `V13__project_key_hint_and_name_case.sql` | Project names unique without regard to letter case; `project.token_hint`, `token_created_at` (issue #62) |
| `V14__service_grants.sql` | Rights of the service roles `svc_api`, `svc_ingest`, `svc_worker` (ADR 0017); copied to `sql/05_grants.sql` |
| `V15__refresh_function.sql` | `refresh_endpoint_daily_stats()`, executable by `svc_worker` only |
| `V16__identity_provider_subject.sql` | `user_account.idp_subject` (unique), `password_hash` nullable (ADR 0019) |
| `V17__verification_cancel.sql` | Index `verification_run (project_id, requested_at DESC)`; status `CANCELLED` comes through `R__reference_data.sql` |
| `V18__retire_platform_role.sql` | Every right of `app_write`, the group of the removed `qopt-platform` role `qopt_app`, revoked, including its default privileges and `TEMPORARY` (step B11); copied to `sql/01_roles.sql` and `sql/05_grants.sql` |
| `V19__orm_changes_documented_format.sql` | Data only: elements `{kind, text}` of `orm_fix_recommendation.orm_changes`, written by `qopt-worker` before the fix of defect E2E-1, rewritten to `{type, target, snippet}` from the row's columns (ADR 0033); no object, right or structure changes, so `sql/` is unchanged |
| `V20__one_index_recommendation_per_ddl.sql` | One `CREATE_INDEX` recommendation per project and DDL; table `recommendation_problem`; copies merged with `merged_into_id` (defect E2E-6, ADR 0034) |
| `V21__full_scan_no_suggestion_reason.sql` | Reason why a full scan has no index suggestion, stored with its evidence |
| `V22__assistant_answers.sql` | `assistant_answer`, `assistant_recommendation` (ADR 0027) |
| `V23__scenario_versions.sql` | `scenario_version`; the version a verification ran (ADR 0026, 0042) |
| `V24__problem_facts.sql` | `problem_fact`: named evidence of the check catalogue (ADR 0050) |
| `V25__assistant_model_settings.sql` | `assistant_model_setting`, key stored encrypted; `app_read` without the key column (ADR 0054) |
