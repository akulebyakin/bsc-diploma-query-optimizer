# Security: roles, access rights, passwords, personal data

## 1. Roles

Scripts: `sql/01_roles.sql` (created once by the PostgreSQL superuser) and `sql/05_grants.sql` (rights; the rights of
the services come from migration V14 and are copied there).

| Role | Can log in | Member of | Used by | Rights |
|---|---|---|---|---|
| `app_admin` | yes | - | Flyway migrations, database administrator | Owns the database, the schema and every object; creates and changes structure. NOT a superuser, cannot create roles or databases. |
| `app_write` | no (group) | `app_read` | - | No rights and no members since V18 (step B11). It was the group of the removed `qopt-platform`; it is still created because the applied migrations V4_1 to V12 grant to it. |
| `app_read` | no (group) | - | - | Read all tables and views, except: users only through the masked view (`v_user_account_masked`) and the non-personal columns of `user_account`; projects without the token digest; assistant model settings without the encrypted key (V25); agent keys without the key digest (V31). |
| `qopt_report` | yes | `app_read` | Support, reports, read-only tools | Rights of `app_read` only |
| `svc_api` | no (group) | - | - | Rights of the API service (table below) |
| `svc_ingest` | no (group) | - | - | Rights of the ingest service (table below) |
| `svc_worker` | no (group) | - | - | Rights of the worker service (table below) |
| `qopt_api` | yes | `svc_api` | `qopt-api` at run time (ADR 0017) | Rights of `svc_api` only |
| `qopt_ingest` | yes | `svc_ingest` | `qopt-ingest` at run time | Rights of `svc_ingest` only |
| `qopt_worker` | yes | `svc_worker` | `qopt-worker` at run time | Rights of `svc_worker` only |
| `keycloak` | yes | - | Keycloak server (ADR 0019) | Owns the separate database `keycloak`; no `CONNECT` on `qopt` |
| `qopt_monitor` | yes | `pg_monitor` (built-in) | postgres_exporter (ADR 0023, step B14) | `CONNECT` on `qopt` and the statistics views of `pg_monitor`; no usage of schema `public`, so no platform table, view or function. Created only when `monitor_password` is passed to `01_roles.sql` |

Privileges go only to the group roles; login roles receive membership, so a new service instance or analyst needs
one `GRANT svc_... TO ...` or `GRANT app_read TO ...`. `EXECUTE` is revoked from `PUBLIC` on every function;
`app_read` may call the masking functions, the services the functions listed below.

**Removed platform role (V18, step B11).** `qopt_app` (retired `qopt-platform`, sole login of `app_write`) lost every
right: tables, views, sequences, routines, default privileges, `TEMPORARY`. A migration cannot drop a role, so on a
server set up before B11 the superuser runs `DROP ROLE qopt_app` once (V18 warns while it exists). History, audit,
reference data and evidence are write-protected for every service (`DatabasePrivilegesIT`).

**Rights of the services (V14+, ADR 0017).** Only what each service reads and writes; no default privileges, so every
new table is granted explicitly, and `DatabasePrivilegesIT.SERVICE_DECISIONS` fails on a missing or extra right. No
service has `TRUNCATE`, `TEMPORARY`, or rights on `audit_log` and `flyway_schema_history`.

| Data | `svc_api` | `svc_ingest` | `svc_worker` |
|---|---|---|---|
| Reference tables | read | read | read |
| `user_account` | read and write every column except `password_hash` (no delete) | - | - |
| `user_role` | read, insert, delete | - | - |
| `project` | read, insert, update | `id`, `token_sha256` only | read without the key columns |
| `database_snapshot` | read, insert | - | read |
| Workload (`ingest_batch`, `endpoint`, `code_location`, `query_fingerprint`, `statement_text`, `statement_event`) | read | read, insert | read |
| `analysis_run`, `problem`, `recommendation` and its kind tables | read | - | read, insert, update |
| `problem_detection`, evidence tables | read | - | read, insert |
| `recommendation.status` | update (decisions) | - | (whole row, see above) |
| `problem.status` and its `wont_fix_*` columns (V47, ADR 0099) | update | - | (whole row, see above) |
| `recommendation_status_history` | read | - | - |
| `verification_run` | read, insert, update of `status` (cancel) | - | read, update of the job columns (not `project_id`, `recommendation_id`, `snapshot_id`, `requested_by_user_id`, `requested_at`) |
| `verification_measurement`, `verification_verdict` | read | - | read, insert |
| `assistant_answer`, `assistant_recommendation` (V22) | read | - | read, insert |
| `scenario_version` (V23) | read, insert | - | read |
| `assistant_model_setting` (V25, ADR 0054) | read, insert, update, delete | - | - |
| `collector_contact` (V26, ADR 0060) | read, insert, update of the replaced key and rejection columns | read, insert, update of the contact and rejection columns | - |
| `agent_key` (V31, ADR 0063) | read, insert, update `revoked_at`, `last_used_at` | - | - |
| `project_member` (V33, ADR 0073) | read, insert, delete | - | - |
| `request_event` (V34, ADR 0076; V38, ADR 0086; V40, ADR 0087; V43, ADR 0090; V46, ADR 0098; V54, ADR 0113) | read | read, insert, update `database_ns`, `statement_count` | read |
| `endpoint_hourly` (V34, ADR 0076; V54, ADR 0113) | read | read, insert, update of the totals | - |
| `query_hourly` (V53, ADR 0112) | read | read, insert, update of the totals | - |
| `kafka_lag` (V54, ADR 0113) | read | read, insert, update `messages`, `reported_at` | - |
| `fix_plan_item` (V41, ADR 0091; V45, ADR 0098; V52, ADR 0107) | read, insert, delete, update `code_changed_at`, `code_changed_by_user_id`, `fixed_at` and the `after_` columns | - | - |
| `repository_connection` (V42, ADR 0092) | read, insert, update, delete | - | - |
| `github_app` (V48, ADR 0102) | read, insert, update | - | - |
| `fix_pull_request`, `fix_pull_request_item` (V42, ADR 0092) | read, insert; update the state of `fix_pull_request` | - | - |
| `mapping_report` (V27, ADR 0064; V41) | `project_id`, `received_at` only | read, insert | read |
| `version_test` (V43, ADR 0093) | read | read, insert | - |
| Views, `mv_endpoint_daily_stats` | read | - | - |
| Functions | `mask_email`, `mask_full_name`, `current_platform_user_id` (called inside the views), `duration_bucket` | `duration_bucket` | `complete_analysis_run`, `refresh_endpoint_daily_stats` |

| Consequence for code | |
|---|---|
| No `SELECT ... FOR UPDATE` on `project` by the worker | serialize analysis runs another way, e.g. `pg_advisory_xact_lock(project_id)` |
| Column-level `UPDATE` | `qopt-api` entities of `recommendation`, `verification_run` write only the status (`updatable = false` or `@DynamicUpdate`); `password_hash` not mapped |
| Caller-rights triggers | need only the rights above; tested by a whole verification as `qopt_worker` |
| `mv_endpoint_daily_stats` refresh | only the owner may refresh: `SECURITY DEFINER refresh_endpoint_daily_stats()` (V15, fixed `search_path`), `EXECUTE` for `svc_worker` only |

## 2. The application never runs as a superuser

| Rule | How |
|---|---|
| Login roles are powerless | `qopt_report`, `qopt_api`, `qopt_ingest`, `qopt_worker`: `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION`, own no objects |
| Superuser used once | to run `01_roles.sql` (`deploy/db-init/initdb/01_roles.sh`; the ITs do the same) |
| Connections | Flyway (`qopt-migrate`) as `app_admin`, each service as its own role; passwords from env, no defaults; `01_roles.sql` stops if one is missing |
| Checked by | `sql/92`, `sql/93`, `DatabasePrivilegesIT`; `EntityMappingIT`, `IngestIT`, `EndpointStatsRefreshIT` assert `current_user` (first two also: no superuser-like attribute, cannot create tables) |

## 3. New objects: how rights stay correct

Default privileges for `app_admin` (`05_grants.sql`) give every new table `SELECT` to `app_read` and make new
functions not executable by `PUBLIC` (checked by `sql/92_check_admin_and_superuser.sql`). Nobody else gets anything
by default: the service groups have no default privileges, and `app_write` lost its own in V18.

Checklist for every migration that adds an object:
1. Is it reference data, append-only or evidence? Then grant the services no `UPDATE` or `DELETE` on it (only the
   triggers, which run as the owner, write history and audit).
2. Does it contain personal data or secrets? Then revoke `SELECT` from `app_read` and grant only safe columns or a
   masked view.
3. Is it a function? Grant `EXECUTE` explicitly to the role that needs it.
4. Which service reads or writes it? Grant `svc_api`, `svc_ingest`, `svc_worker` exactly that, in the same migration
   (no default privileges for them).
5. Add the table to `DatabasePrivilegesIT.DECISIONS` and `SERVICE_DECISIONS` (a view to `SERVICE_DECISIONS` only);
   the test fails for a table without a decision.

The checklist is repeated in `AGENTS.md`. `V12__grants.sql` revokes all rights of `app_read` and `app_write` on
`flyway_schema_history`.

## 4. Passwords and secrets

| Secret | How it is stored | Where it comes from |
|---|---|---|
| Platform user passwords (`user_account.password_hash`, nullable since V16; accounts that sign in through Keycloak have none, ADR 0019) | bcrypt (cost 10 or more; Spring Security `DelegatingPasswordEncoder` default) or Argon2id, with salt. A `CHECK` constraint accepts only these two formats, so plain text, MD5, SHA-1 or unsalted SHA-256 values are rejected by the database itself (`sql/90_check_constraints.sql`). | Hashed in the application before insert; the plain password never reaches the database. |
| Project ingest tokens (`project.token_sha256`) | SHA-256 digest of a random 32-byte token (ADR 0007). The token is shown once at registration. | A random 256-bit token cannot be guessed, so a fast digest is sufficient and allows lookup by digest; slow password hashing is needed only for human-chosen passwords. |
| Database role passwords | PostgreSQL SCRAM-SHA-256 verifiers (`password_encryption = scram-sha-256`), not MD5 | Environment variables `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_REPORT_PASSWORD`, `QOPT_DB_API_PASSWORD`, `QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`, `QOPT_DB_KEYCLOAK_PASSWORD` and (optional, monitoring role) `POSTGRES_EXPORTER_PASSWORD`, passed to `01_roles.sql` as psql variables |
| Platform administrator, analysis database, LLM key | Not stored in the database | Environment variables (`.env.example`); `.env` is git-ignored |

**No secrets in the repository.** `.env.example` leaves every password empty; `application.yml` and `docker-compose.yml` have
no default passwords, and the services and the database container refuse to start without them. The test data hold
bcrypt hashes of discarded random values. The CI job `secret-scan` runs gitleaks 8.30.1 over the full Git history on
every pull request and push to `main`; no leaks were found on 2026-11-23.

## 5. Personal data: masking

Personal data in this database: `user_account.email`, `user_account.full_name` and `user_account.idp_subject`
(identifies the person at the identity provider; not readable by `app_read`). Collected SQL never contains
bind values: the collector replaces them before data leave the application (US1.4, ADR 0004), and
`statement_event.params` holds only parameter shapes. `audit_log` stores column names, never values.

| Mechanism | Effect |
|---|---|
| `mask_email(text)` | `anna.petrova@example.org` → `a***@example.org` |
| `mask_full_name(text)` | `Anna Petrova` → `A. P.` |
| `v_user_account_masked` (security barrier view) | Users with masked e-mail and name and their roles; the only user view granted to `app_read` |
| Column privileges | `app_read` can read only `id`, `is_active`, `created_at`, `updated_at`, `last_login_at` of `user_account`; reading `email`, `full_name` or `password_hash` fails with "permission denied" (`sql/91_check_read_role.sql`) |
| Views for the user interface | `v_recommendation_overview` shows the requester masked |

The API service (role `qopt_api`) reads clear-text e-mail for linking the
Keycloak account and for showing a user their own profile; every other screen and every report uses the masked
values. `qopt_ingest` and `qopt_worker` cannot read `user_account` at all, and no service can read `password_hash`.
