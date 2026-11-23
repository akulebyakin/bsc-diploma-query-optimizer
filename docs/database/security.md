# Security: roles, access rights, passwords, personal data

## 1. Roles

Scripts: `sql/01_roles.sql` (created once by the PostgreSQL superuser) and `sql/05_grants.sql` (rights).

| Role | Can log in | Member of | Used by | Rights |
|---|---|---|---|---|
| `app_admin` | yes | - | Flyway migrations, database administrator | Owns the database, the schema and every object; creates and changes structure. NOT a superuser, cannot create roles or databases. |
| `app_write` | no (group) | `app_read` | - | Read everything (including clear-text user data needed for sign-in) plus insert, update and delete of operational data. No structure changes, no `TRUNCATE`. |
| `app_read` | no (group) | - | - | Read all tables and views, except: users only through the masked view (`v_user_account_masked`) and the non-personal columns of `user_account`; projects without the token digest. |
| `qopt_app` | yes | `app_write` | The platform application at run time | Rights of `app_write` only |
| `qopt_report` | yes | `app_read` | Support, reports, read-only tools | Rights of `app_read` only |

Privileges go only to the group roles; login roles receive membership, so a new application instance or analyst
needs one `GRANT app_write TO ...` or `GRANT app_read TO ...`.

**Exceptions inside `app_write`** (least privilege):
- Reference tables (block 1): read only. They change only through migrations.
- `audit_log` and `recommendation_status_history`: read only. Rows are written by `SECURITY DEFINER` triggers, so
  the application cannot hide or rewrite history.
- `verification_measurement`, `verification_verdict`: insert and delete (with the whole job), but no update. Evidence
  is never edited.
- Views: read only.
- Functions: `EXECUTE` is revoked from `PUBLIC`; `app_write` may call the procedure `complete_analysis_run`;
  `app_read` may call the masking functions.
- `TEMPORARY` on the database for `app_write` (temporary tables in batch loads); `app_read` has none.

**Refresh of `mv_endpoint_daily_stats`.** Only the owner may refresh a materialized view. `EndpointStatsRefresher`
connects briefly as `app_admin` with the Flyway credentials every 15 minutes (`QOPT_ENDPOINT_STATS_REFRESH_INTERVAL`,
off with `QOPT_ENDPOINT_STATS_REFRESH_ENABLED=false`), so `qopt_app` needs no refresh right and no extra
`SECURITY DEFINER` function.

## 2. The application never runs as a superuser

- `qopt_app` is created with `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION` and owns no objects, so it cannot
  change structure or rights.
- The superuser is used once, to run `01_roles.sql` at database creation (`docker/db-init/01_roles.sh` in the
  database container; the integration tests do the same), never by the application.
- Flyway connects as `app_admin`, the data source as `qopt_app`; passwords come from environment variables, with no
  defaults.
- Checked by `sql/92_check_admin_and_superuser.sql` and by `DatabaseAccountIT` (`current_user = 'qopt_app'`,
  `rolsuper = false`).

## 3. New objects: how rights stay correct

Default privileges for `app_admin` (`05_grants.sql`) give every new table `SELECT` to `app_read` and `INSERT`,
`UPDATE`, `DELETE` to `app_write`, sequences to `app_write`, and make new functions not executable by `PUBLIC`
(checked by `sql/92_check_admin_and_superuser.sql`).

Checklist for every migration that adds an object:
1. Is it reference data, append-only or evidence? Then revoke the write rights of `app_write` in the same migration.
2. Does it contain personal data or secrets? Then revoke `SELECT` from `app_read` and grant only safe columns or a
   masked view.
3. Is it a function? Grant `EXECUTE` explicitly to the role that needs it.
4. Add the table to `DatabasePrivilegesIT.DECISIONS`; the test fails for a table without a decision.

The checklist is repeated in `AGENTS.md`. `V12__grants.sql` revokes all rights of `app_read` and `app_write` on
`flyway_schema_history`.

## 4. Passwords and secrets

| Secret | How it is stored | Where it comes from |
|---|---|---|
| Platform user passwords (`user_account.password_hash`) | bcrypt (cost 10 or more; Spring Security `DelegatingPasswordEncoder` default) or Argon2id, with salt. A `CHECK` constraint accepts only these two formats, so plain text, MD5, SHA-1 or unsalted SHA-256 values are rejected by the database itself (`sql/90_check_constraints.sql`). | Hashed in the application before insert; the plain password never reaches the database. |
| Project ingest tokens (`project.token_sha256`) | SHA-256 digest of a random 32-byte token (ADR 0007). The token is shown once at registration. | A random 256-bit token cannot be guessed, so a fast digest is sufficient and allows lookup by digest; slow password hashing is needed only for human-chosen passwords. |
| Database role passwords | PostgreSQL SCRAM-SHA-256 verifiers (`password_encryption = scram-sha-256`), not MD5 | Environment variables `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_APP_PASSWORD`, `QOPT_DB_REPORT_PASSWORD`, passed to `01_roles.sql` as psql variables |
| Platform administrator, analysis database, LLM key | Not stored in the database | Environment variables (`.env.example`); `.env` is git-ignored |

**No secrets in the repository.** `.env.example` leaves every password empty; `application.yml` and `docker-compose.yml` have
no default passwords, and the platform and the database container refuse to start without them. The test data hold
bcrypt hashes of discarded random values. The CI job `secret-scan` runs gitleaks 8.30.1 over the full Git history on
every pull request and push to `main`; no leaks were found on 2026-11-23.

## 5. Personal data: masking

Personal data in this database: `user_account.email` and `user_account.full_name`. Collected SQL never contains
bind values: the collector replaces them before data leave the application (US1.4, ADR 0004), and
`statement_event.params` holds only parameter shapes. `audit_log` stores column names, never values.

| Mechanism | Effect |
|---|---|
| `mask_email(text)` | `anna.petrova@example.org` → `a***@example.org` |
| `mask_full_name(text)` | `Anna Petrova` → `A. P.` |
| `v_user_account_masked` (security barrier view) | Users with masked e-mail and name and their roles; the only user view granted to `app_read` |
| Column privileges | `app_read` can read only `id`, `is_active`, `created_at`, `updated_at`, `last_login_at` of `user_account`; reading `email`, `full_name` or `password_hash` fails with "permission denied" (`sql/91_check_read_role.sql`) |
| Views for the user interface | `v_recommendation_overview` shows the requester masked |

The application itself (role `qopt_app`) reads clear-text e-mail for sign-in and for showing a user their own
profile; every other screen and every report uses the masked values.
