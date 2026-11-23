# Database design

Design decisions of the platform database: type of database, normalization, integrity, transactions, indexes,
database-side logic, views and versioning. Tables and columns are listed in `data-dictionary.md`; roles,
passwords and masking are in `security.md`; test data in `test-data.md`.

## 1. Purpose and choice of database

**What the database stores.** The platform (ADR 0002, ADR 0007) is a web application. Its database is the system
of record for everything the platform does: users and roles, connected projects, registered database snapshots,
collected SQL statements, analysis runs, detected problems, recommendations, verification jobs with their raw
measurements and verdicts, and the audit trail. It is not a log or settings store (rubric note 1): every user
story of epics E1-E5 and E7 (`docs/requirements/backlog.md`) reads or writes these tables.

**Why a relational transactional database (OLTP).**
- The data are strongly related: a verdict belongs to a verification, which belongs to a recommendation, which belongs
  to a problem, which belongs to a project. These relations must never break, so foreign keys and constraints are
  needed (section 3).
- Changes are many short transactions: one collector batch, one analysis run, one status change, one verification
  step. Several of them must succeed or fail together (section 4).
- The access pattern is "rows of one project, endpoint or recommendation", served by B-tree indexes.

**Why PostgreSQL.** Open source with a permissive license (ADR 0007 requires permissive licenses); the platform
analyzes PostgreSQL applications, so the same server type is already needed for snapshots and replay (ADR 0005);
it supports everything used here: composite and partial unique indexes, `CHECK` constraints, triggers, procedures,
column-level privileges, default privileges, materialized views, `jsonb` and BRIN indexes. Version: the project
pins `postgres:18.0` (`docker-compose.yml`); the scripts need PostgreSQL 15 or later (ownership of the `public`
schema). They were validated on PostgreSQL 17.12 and on the pinned 18.0 (see `README.md`, "Validation").

**Why no analytical (OLAP) or non-relational (NoSQL) database.** The rubric asks for another database type only
when the topic justifies it.
- The reports of the platform are small aggregations over one project (problem list, before/after comparison,
  daily load per endpoint). Views and one materialized view cover them (section 6). There is no history-wide
  analytics across many projects, so a separate warehouse such as ClickHouse would add a second store, a load
  process and a consistency problem without a user story that needs it.
- The data have a fixed structure known in advance; a document store would lose the integrity guarantees of
  section 3 that the verification gate depends on.
- Therefore there are no data layers (raw, staging, data mart). The closest thing to a raw layer is
  `ingest_batch` plus `statement_event`, which keep what the collector sent. Future work: if one installation
  collects statements of many applications over months, `statement_event` is the table to partition by time or
  to move to a column store; the BRIN index on `started_at` already prepares retention by time ranges.

## 2. Structure and normalization (third normal form)

32 tables in 8 blocks (`schema/blocks-overview.png`, `schema/logical-schema.png`):

| Block | Tables | Purpose |
|---|---|---|
| 1 Reference | 8 | Fixed code lists (roles, types, statuses, verdicts) and allowed status transitions |
| 2 Users | 2 | Users and their roles |
| 3 Projects | 2 | Connected applications, registered snapshots |
| 4 Workload | 6 | Collected statements and the values they share (SQL text, fingerprint, endpoint, code location) |
| 5 Analysis | 5 | Runs, problems, detections per run and their type-specific details |
| 6 Recommendations | 5 | Proposals, their type-specific details and status history |
| 7 Verification | 3 | Replay jobs, raw run times, verdicts |
| 8 Audit | 1 | Change log |

**Relationship types used.**
- One-to-many: project to batches, statements, problems and the other project-owned rows; recommendation to
  verifications; verification to measurements.
- Many-to-many through a link table: users and roles (`user_role`); problems and analysis runs
  (`problem_detection`, which also carries the load measured in that run).
- One-to-one: `verification_run` to `verification_verdict`; `problem_detection` to `n_plus_one_evidence` or
  `full_scan_evidence`; `recommendation` to one of `index_recommendation`, `orm_fix_recommendation`,
  `rewrite_recommendation` (subtype tables, the primary key is also the foreign key).
- Optional (nullable foreign key): statement to endpoint and code location; problem to endpoint; actions to the
  user who made them (`ON DELETE SET NULL`).
- Self-describing rules: `recommendation_status_transition` relates `recommendation_status` to itself.

**How each normal form is met.**
- **First normal form.** Every column holds one value; there are no repeating groups. Lists that would repeat
  (roles of a user, detections of a problem, runs of a verification) are separate tables. The three `jsonb`
  columns are discussed in section 3.4; `audit_log.changed_columns` is a list of names that is only displayed,
  never searched or joined.
- **Second normal form.** Tables with a composite primary key (`user_role`, `problem_detection`, the evidence
  tables, `recommendation_status_transition`) have no column that depends on only part of the key. Example: the
  number of calls depends on the problem AND the run, so it is in `problem_detection`; the problem type depends on
  the problem only, so it is in `problem`.
- **Third normal form.** No non-key column depends on another non-key column. The decisions that achieve it:
  - SQL text is stored once in `statement_text` (not in every statement) and the fingerprint once in
    `query_fingerprint`, because the fingerprint is determined by the text.
  - Endpoint names and code locations are separate tables, because class, method and line describe a location,
    not an execution.
  - Type-specific details (N+1 repeat counts, scanned table, index DDL, ORM changes) are in subtype tables
    instead of nullable columns in one wide table.
  - Every code (type, status, kind, verdict, role) references a reference table, so names and descriptions are
    stored once.
  - Derived values are not stored: median and p95 of a verification and the speedup (1 / ratio) are computed by
    `v_verification_summary`; the latest metrics of a problem are computed by `v_problem_list`.

**Deliberate redundancy and how it is controlled.** Child tables of a project repeat `project_id` (for example
`statement_event.project_id`, although the batch already identifies the project). This is kept on purpose: every
query of the platform filters by project, and the composite foreign keys use it to guarantee that all referenced
rows belong to the SAME project (a statement cannot point to the SQL text of another project). Because the value is
part of the foreign keys, it cannot disagree with the parent, so the redundancy cannot cause update anomalies.
`problem_key` and `recommendation_key` are hashes of other columns; they are the stable business identity
used to find the same problem again in the next run (US2.1, US2.2) and are written once.

## 3. Data integrity

### 3.1 Keys
- Surrogate primary keys `bigint GENERATED ALWAYS AS IDENTITY` for entity tables (the database assigns them; the
  application cannot insert its own).
- Natural primary keys for reference tables (`code`) and composite primary keys for link and detail tables.
- Business identities as unique constraints: project name, token digest, e-mail (case-insensitive unique index on
  `lower(email)`), `(project_id, problem_key)`, `(project_id, recommendation_key)`, `(project_id, sql_sha256)`,
  snapshot file per project.

### 3.2 Foreign keys and delete rules
- Every reference is a foreign key: 49 foreign keys, 27 unique constraints and 91 `CHECK` constraints in total (counted in the PostgreSQL catalog after `run_all.sh`).
- Composite foreign keys `(id, project_id)` keep all rows of one chain in one project (statement, text, endpoint,
  code location, batch; problem and run; recommendation and snapshot of a verification).
- `ON DELETE CASCADE` only where the child has no meaning without the parent: data of a deleted project, detail
  and subtype rows, measurements and verdict of a verification, roles of a deleted user.
- `ON DELETE SET NULL` for "who did it" references (creator, requester, actor), so that deleting a user does
  not delete history. In normal operation users are deactivated (`is_active = false`), not deleted.
- Default (`NO ACTION`) everywhere else, e.g. an SQL text that is still used by statements cannot be deleted.

### 3.3 Constraints
- `NOT NULL` on every column that must have a value; nullable columns have a documented meaning of NULL in the
  data dictionary (for example "NULL = not inside an HTTP request").
- `CHECK` constraints for ranges and formats: non-negative durations and counts, share of time between 0 and 1, at
  least 10 measured repetitions (US4.2), SHA-256 digests as 64 lower-case hex characters, token digest of exactly
  32 bytes, e-mail form, password hash format (bcrypt or Argon2id only), `CREATE INDEX` form of proposed DDL, time
  order (`finished_at >= started_at`), conditional rules (a FAILED job has a reason; a SKIPPED full-scan step has no
  explained plans; the ratio lies inside its confidence interval).
- Partial unique index `verification_run_one_active_uq`: at most one waiting or running verification per
  recommendation.
- Triggers for rules that a declarative constraint cannot express (section 5): detail row matches the parent
  type, allowed status transitions, VERIFIED only with a verdict, evidence only while a job runs.

### 3.4 Use of JSON (`jsonb`)
The rubric forbids unstructured JSON without a designed model unless it is described and justified. Three columns
use `jsonb`, each with a fixed, documented structure and a `CHECK` on the top-level type:

| Column | Structure | Why not separate tables |
|---|---|---|
| `statement_event.params` | Array of parameter shapes defined by the collector contract (`qopt-protocol`, `ParamShape`): type, length bucket, prefix flag. Never values (US1.4). | Read only as a whole by parameter synthesis (ADR 0005); one row per parameter would multiply the largest table by the parameter count with no query that filters by a single parameter. |
| `orm_fix_recommendation.orm_changes` | Array of objects `{type, target, snippet}`, e.g. `{"type":"BATCH_SIZE","target":"Pet.visits","snippet":"@BatchSize(size = 20)"}`. | Displayed as a list; never filtered or joined. |
| `verification_run.evidence` | Object written by `VerificationRepository` from `qopt-replay`'s `Evidence` and `VerificationResult`, with the keys `kind`, `change`, `serverSettings`, `snapshot` (image, container limits applied, dump origin, server version, driver and JVM versions, notes), `measurement` (`minRunNanos`, `maxRepetitions`, `latencyPerStatementNanos`), `synthesis` (`parameterSets`, `likePrefixLength`), `repetitionsPerRun`, `calibrationNanos`, `order`, `beforeDatabase`, `afterDatabase`, `statements` (sql, parameterSets, bindings, notes, valuesDigest), `beforeWorkload` / `afterWorkload` (statements, childStatements, rows, keysDigest), `beforePlans` / `afterPlans`, `notes`, `startedAt`, `finishedAt`, `verdictConfig`, `bootstrap`. | Archived evidence of a finished job (ADR 0005 "stored evidence"), shown as a whole. Every value that is queried (seeds, latency, limits, image digest, raw times, verdict) has its own column or table. |

## 4. Transactions

The application uses Spring transactions (`@Transactional`) with the PostgreSQL default isolation level READ
COMMITTED. Rules:

| Operation | Transaction boundary | Why |
|---|---|---|
| Ingest of one collector batch (US1.1) | `ingest_batch`, new SQL texts, fingerprints, endpoints, code locations and all its `statement_event` rows in ONE transaction | A batch is stored completely or not at all; on error the collector gets an error response and nothing is stored (US7.1 acceptance: invalid data are not stored). Shared rows are created with `INSERT ... ON CONFLICT DO NOTHING` on their unique keys, so two parallel batches cannot create duplicates. |
| Analysis run (US2.1, US2.2) | Run row, problem upserts, `problem_detection` and evidence rows, then `CALL complete_analysis_run(run_id)` in ONE transaction | Problem statuses (OPEN / NOT_DETECTED) always match a complete run; a failed run leaves no partial results. Execution plans on the snapshot copy are obtained BEFORE this transaction, so it stays short. |
| Start of a verification (US4.1) | Insert `verification_run` with status QUEUED | The partial unique index rejects a second active job for the same recommendation even if two users click at the same time. |
| Running a verification | Short transactions: QUEUED → RUNNING; measurements in batches; verdict insert | The container work takes minutes and is NOT inside a database transaction. Storing the verdict, finishing the job and setting the recommendation to VERIFIED happen in one transaction (trigger, section 5). On error the job is set to FAILED with a reason. |
| Decision of a tech lead (US5.2) | `UPDATE recommendation SET status = ...` | The trigger checks the transition and writes the history row in the same transaction. |

Every transaction made for a signed-in user starts with `SET LOCAL qopt.current_user_id = '<id>'` (and optionally
`qopt.status_reason`). `SET LOCAL` lasts only until the end of the transaction, so a pooled connection never keeps
the user of a previous request. Triggers read the value for `audit_log` and `recommendation_status_history`.

Measured replay runs execute inside `BEGIN ... ROLLBACK` on the isolated snapshot copy (ADR 0005), never in this
database.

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
| `complete_analysis_run(run_id)` | stored procedure | Problems found by the run become OPEN, problems not found become NOT_DETECTED | One set-based statement instead of row-by-row updates from Java |
| `trg_audit_row` | trigger, `SECURITY DEFINER` | Change log for users, roles, projects, snapshots, recommendations, verifications | Complete even for changes made outside the application |
| `mask_email`, `mask_full_name` | functions | Masking of personal data | Used by the masked views (`security.md`) |
| `current_platform_user_id` | function | Reads the session setting | Shared by the triggers |

`SECURITY DEFINER` functions run with the rights of the owner `app_admin` and have a fixed `search_path`, so they
cannot be redirected to other objects.

## 6. Views

All are in `sql/04_views.sql`.

| View | Used by | What it simplifies |
|---|---|---|
| `v_problem_list` | Problem list (US5.1), ranking (US2.4) | Latest metrics of each problem, endpoint, SQL, code location and the rank inside the endpoint (window function `rank()`) |
| `v_verification_summary` | Comparison view (US5.2) | Median and p95 before and after (from raw runs, warm-ups excluded), speedup and its interval, verdict |
| `v_recommendation_overview` | Recommendation list | Each recommendation with its latest verification and verdict (`LATERAL` join); requester shown masked |
| `v_user_account_masked` | Read-only role, support | Users with masked e-mail and name (`security.md`) |
| `mv_endpoint_daily_stats` (materialized) | Trend per endpoint and day | Aggregation over the largest table, refreshed by a scheduled job with `REFRESH MATERIALIZED VIEW CONCURRENTLY` (readers are not blocked; needs the unique index on it) |

## 7. Indexes

Rules: PostgreSQL creates indexes for primary keys and unique constraints automatically, but NOT for foreign keys;
every foreign key column that is used for joins or for deletes of the parent has an index. Additional indexes
follow the queries of the user stories.

| Index | Type | Query it serves |
|---|---|---|
| `user_account_email_lower_uq` | unique, on expression `lower(email)` | Sign-in by e-mail regardless of letter case; prevents two accounts that differ only in case |
| `statement_event_project_request_idx` | B-tree, partial (`request_id IS NOT NULL`) | N+1 detection groups statements by request (US2.1); statements outside requests are never needed there |
| `statement_event_endpoint_started_idx` | B-tree with `INCLUDE (duration_ns)` | Load per endpoint and time window (problem list, live metrics); the included column allows index-only scans |
| `statement_event_started_brin` | BRIN | Time-range scans and retention on an append-only table whose rows arrive in time order; a few pages instead of a large B-tree |
| `problem_open_endpoint_idx` | B-tree, partial (`status = 'OPEN'`) | Default filter of the problem list (US5.1) |
| `verification_run_one_active_uq` | unique, partial | Business rule: one active job per recommendation |
| `verification_run_queue_idx` | B-tree, partial (`status = 'QUEUED'`) | The worker picks the oldest waiting job |
| `verification_measurement_variant_idx` | B-tree, partial (`NOT is_warmup`) | Median and p95 per variant in `v_verification_summary` |
| `analysis_run_project_started_idx` | B-tree, descending | Latest runs of a project |
| `audit_log_occurred_brin` | BRIN | Audit by time range |
| Foreign key indexes (`*_idx` on `*_id` columns) | B-tree | Joins and parent deletes |

The full list with definitions is in `data-dictionary.md` under each table. The project itself is about missing
indexes; its own schema is checked with the same rule of thumb it recommends: an index must serve a known query.

## 8. Versioning of the structure

- The structure is created only by scripts, never by hand. In the application the scripts are Flyway migrations in
  `qopt-platform/src/main/resources/db/migration/`, applied automatically at start-up; Flyway records every
  applied version with a checksum in its history table `flyway_schema_history`, and refuses to start if an applied
  migration was changed.
- All scripts are in Git; every change goes through a pull request, so the history of the schema is the Git
  history of the migration folder.
- Naming: `V<n>__<description>.sql` for versioned changes (applied once, never edited after merge);
  `R__reference_data.sql` for reference data (repeatable, applied again whenever its content changes; written
  idempotently with `ON CONFLICT DO UPDATE`).
- Test data are a separate Flyway location (`db/testdata`) that only the demo and test configurations enable, so
  production never receives them.
- Migrations run as `app_admin` (owner of the objects); the application runs as `qopt_app`
  (`security.md`). Every migration that adds an object follows the checklist in `security.md`, section 3.
- The scripts in `docs/database/sql/` are the reference DDL of the structure. An integration test compares
  the structure produced by the migrations with the structure produced by these scripts (GitHub issue #51).

**Migrations.** `V1`-`V4` (project, ingest, analysis; PLAN.md Phase 2a) created an earlier form of 6 of the 32
tables. Applied migrations are never edited, so the structure above was reached by later migrations that also
move existing rows (`V4_1` holds interim grants for the application account until `V12`):

| Migration | Content |
|---|---|
| `V5__reference_tables.sql` + `R__reference_data.sql` | Block 1; existing `CHECK (... IN (...))` lists replaced by foreign keys |
| `V6__users_and_roles.sql` | Block 2, `project.created_by_user_id`, `updated_at` |
| `V7__normalize_workload.sql`, `V7_1__normalize_workload_data.java`, `V7_2__normalize_workload_contract.sql` | `endpoint`, `code_location`, `query_fingerprint`, `statement_text`; `statement_event` rewritten to reference them; data moved in Java, old columns dropped in `V7_2` |
| `V8__normalize_analysis.sql` | `problem_detection`, evidence tables, recommendation subtypes; data moved from the wide `problem` and `recommendation` tables |
| `V9__snapshots_and_verification.sql` | `database_snapshot`, Block 7, `recommendation_status_history`, `audit_log` |
| `V10__functions_and_triggers.sql` | Section 5 |
| `V11__views_and_masking.sql` | Section 6 |
| `V12__grants.sql` | `sql/05_grants.sql` |

The work was done in GitHub issues #41-#51 (label `database`, all closed): #43 V5, #44 V6, #45 V7, #46 V8, #47 V9, #48 V10-V11, #49 V12; #41 secrets, #42 database accounts, #50 test data, #51 schema and constraint tests.
