# Security: roles, access rights, passwords, personal data

## 1. Roles

Scripts: `sql/01_roles.sql` (created once by the PostgreSQL superuser) and `sql/05_grants.sql` (rights; the rights of
the services come from migration V14 and are copied there).

| Role | Can log in | Member of | Used by | Rights |
|---|---|---|---|---|
| `app_admin` | yes | - | Flyway migrations, database administrator | Owns the database, the schema and every object; creates and changes structure. NOT a superuser, cannot create roles or databases. |
| `app_write` | no (group) | `app_read` | - | No rights and no members since V18 (step B11). It was the group of the removed `qopt-platform`; it is still created because the applied migrations V4_1 to V12 grant to it. |
| `app_read` | no (group) | - | - | Read all tables and views, except: users only through the masked view (`v_user_account_masked`) and the non-personal columns of `user_account`; projects without the token digest; assistant model settings without the encrypted key (V25). |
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

**Removed platform role (step B11, migration V18).** The retired `qopt-platform` connected as `qopt_app`, the only
login member of `app_write`, with read and write rights on all operational data. V18 takes every right of
`app_write` back (tables, views, sequences, routines, the default privileges for new tables and sequences, and
`TEMPORARY` on the database); `01_roles.sql` no longer creates `qopt_app` or grants `TEMPORARY`. A migration cannot
drop a role (`app_admin` has no `CREATEROLE`), so on a server set up before B11 the database administrator runs
`DROP ROLE qopt_app` once as the superuser; V18 prints a warning while the role exists, and until it is dropped it has
only the read rights of `app_read`. The rules that `app_write` had as exceptions (reference data, history, audit and
evidence are never changed by the application) now hold for every service: no service group has a write right on
them (`DatabasePrivilegesIT`).

**Rights of the services (V14 to V16, ADR 0017).** One group role per service, with only what that service reads
and writes. The services get no default privileges: a migration that adds a table grants each service explicitly,
and `DatabasePrivilegesIT.SERVICE_DECISIONS` holds the exact rights of each group on every table and view (the test
fails for a missing or extra right). None of them has `TRUNCATE`, `TEMPORARY` on the database, or rights on
`audit_log` and `flyway_schema_history`. Identity columns need no sequence rights.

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
| `recommendation_status_history` | read | - | - |
| `verification_run` | read, insert, update of `status` (cancel) | - | read, update of the job columns (not `project_id`, `recommendation_id`, `snapshot_id`, `requested_by_user_id`, `requested_at`) |
| `verification_measurement`, `verification_verdict` | read | - | read, insert |
| `assistant_answer`, `assistant_recommendation` (V22) | read | - | read, insert |
| `scenario_version` (V23) | read, insert | - | read |
| `assistant_model_setting` (V25, ADR 0054) | read, insert, update, delete | - | - |
| `collector_contact` (V26, ADR 0060) | read, insert, update of the replaced key and rejection columns | read, insert, update of the contact and rejection columns | - |
| Views, `mv_endpoint_daily_stats` | read | - | - |
| Functions | `mask_email`, `mask_full_name`, `current_platform_user_id` (called inside the views) | - | `complete_analysis_run`, `refresh_endpoint_daily_stats` |

Consequences for the service code:
- `SELECT ... FOR UPDATE` needs `UPDATE` on at least one column, so the worker cannot lock a `project` row as the
  removed `qopt-platform` did (`AnalysisRepository.saveRun`); `qopt-worker` has to serialize the analysis runs of a project
  another way, for example with `pg_advisory_xact_lock(project_id)`.
- Column-level `UPDATE` means a JPA entity of `recommendation` or `verification_run` in `qopt-api` writes only the
  status: other columns are mapped `updatable = false` (or the entity uses `@DynamicUpdate`). `password_hash` is not
  mapped by `qopt-api` at all.
- The triggers that run with the caller's rights (status checks, verdict completes the job) need only the rights in
  the table above; this is tested by running a whole verification as `qopt_worker`.

**Refresh of `mv_endpoint_daily_stats`.** Only the owner may refresh a materialized view. The `SECURITY DEFINER`
function `refresh_endpoint_daily_stats()` (V15, owner `app_admin`, fixed `search_path`) does it; `EXECUTE` is granted
to `svc_worker` only, so no running service holds the `app_admin` password.

## 2. The application never runs as a superuser

- `qopt_report`, `qopt_api`, `qopt_ingest` and `qopt_worker` are created with
  `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION` and own no objects, so they cannot change structure or rights.
- The superuser is used once, to run `01_roles.sql` at database creation (`deploy/db-init/initdb/01_roles.sh` in the
  database container; the integration tests do the same), never by the application.
- Flyway (the `qopt-migrate` job) connects as `app_admin`, each service as its own login role; passwords come from
  environment variables, with no defaults. `01_roles.sql` stops before creating anything if one password variable is
  missing.
- Checked by `sql/92_check_admin_and_superuser.sql`, `sql/93_check_service_roles.sql`, `DatabasePrivilegesIT` (all
  platform roles, none a superuser) and in each service: `EntityMappingIT` (`qopt-api`), `IngestIT` (`qopt-ingest`)
  and `EndpointStatsRefreshIT` (`qopt-worker`) check that the running service connects as its own role
  (`current_user`); the first two also check that the role has no superuser-like attribute and cannot create tables.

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
