# Platform database (Stage 3: database design, OLTP)

Database of the platform "Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient
Database Queries in Java Applications". Type: relational, transactional (OLTP), PostgreSQL. 32 tables in 8 blocks:
reference data, users and roles, projects and snapshots, collected workload, analysis and problems,
recommendations, verification by replay, audit.

![Main blocks](schema/blocks-overview.png)

## Where to find each requirement

| Requirement (OLTP rubric and expert e-mail) | Where |
|---|---|
| Data dictionary: tables, columns, types, keys, data quality | [`data-dictionary.md`](data-dictionary.md) |
| Logical schema, main blocks, relationships, colour coding | [`schema/logical-schema.png`](schema/logical-schema.png) ([SVG](schema/logical-schema.svg), Mermaid source [`logical-schema.mmd`](schema/logical-schema.mmd)); blocks: [`schema/blocks-overview.png`](schema/blocks-overview.png) |
| DDL script | [`sql/02_schema.sql`](sql/02_schema.sql) (tables, keys, constraints, indexes), [`sql/03_functions_triggers.sql`](sql/03_functions_triggers.sql), [`sql/04_views.sql`](sql/04_views.sql), [`sql/05_grants.sql`](sql/05_grants.sql) |
| Migrations in Git, versioning of the structure | [`design.md` section 8](design.md#8-versioning-of-the-structure); migrations in [`qopt-platform/src/main/resources/db/migration/`](../../qopt-platform/src/main/resources/db/migration/) |
| Choice of DBMS, why OLTP and no OLAP or NoSQL part | [`design.md` section 1](design.md#1-purpose-and-choice-of-database) |
| Normalization to third normal form, relationship types | [`design.md` section 2](design.md#2-structure-and-normalization-third-normal-form) |
| Keys, constraints, data integrity | [`design.md` section 3](design.md#3-data-integrity), constraints listed per table in the data dictionary |
| Transactions | [`design.md` section 4](design.md#4-transactions) |
| Roles `app_read`, `app_write`, admin; application not a superuser; rights for new objects | [`security.md` sections 1-3](security.md#1-roles), [`sql/01_roles.sql`](sql/01_roles.sql), [`sql/05_grants.sql`](sql/05_grants.sql) |
| Passwords only as modern hashes (bcrypt or Argon2id), no secrets in the repository | [`security.md` section 4](security.md#4-passwords-and-secrets) |
| Test data and edge cases | [`test-data.md`](test-data.md), [`sql/20_test_data.sql`](sql/20_test_data.sql) |
| Reference table scripts | [`sql/10_reference_data.sql`](sql/10_reference_data.sql) |
| Indexes with reasons | [`design.md` section 7](design.md#7-indexes) |
| Triggers, stored procedure, functions | [`design.md` section 5](design.md#5-logic-in-the-database-functions-procedures-triggers), [`sql/03_functions_triggers.sql`](sql/03_functions_triggers.sql) |
| Views and a materialized view | [`design.md` section 6](design.md#6-views), [`sql/04_views.sql`](sql/04_views.sql) |
| Masking of personal data | [`security.md` section 5](security.md#5-personal-data-masking) |

## Files

```
docs/database/
  README.md               this page
  data-dictionary.md      all tables and columns (generated from the database catalog)
  design.md               DBMS choice, 3NF, integrity, transactions, triggers, views, indexes, versioning
  security.md             roles, rights, superuser rule, passwords, secrets, masking
  test-data.md            reference data, test data, edge cases, negative tests
  schema/                 logical schema and block overview (Mermaid source, PNG, SVG)
  sql/
    01_roles.sql          roles and database; run once by the superuser, passwords from environment variables
    02_schema.sql         tables, keys, constraints, indexes
    03_functions_triggers.sql
    04_views.sql
    05_grants.sql         rights and default privileges
    10_reference_data.sql fixed values (idempotent)
    20_test_data.sql      synthetic test data (run as the application role)
    90_check_constraints.sql      28 negative tests (must be rejected)
    91_check_read_role.sql        read-only role: masking and denied writes
    92_check_admin_and_superuser.sql  no superuser, default privileges for new tables
  run_all.sh              builds everything on a fresh server and runs all checks
  tools/gen_data_dictionary.py
```

## How to run

On any fresh PostgreSQL 15 or later (the project pins 18.0). No password is stored in the repository; choose local
values:

```bash
docker run --rm -d --name qopt-db-check -p 127.0.0.1:55499:5432 -e POSTGRES_PASSWORD="$(openssl rand -hex 16)" postgres:18.0
export PGHOST=127.0.0.1 PGPORT=55499 PGUSER=postgres PGPASSWORD=<the superuser password chosen above>
export QOPT_DB_ADMIN_PASSWORD=$(openssl rand -hex 16) QOPT_DB_APP_PASSWORD=$(openssl rand -hex 16) QOPT_DB_REPORT_PASSWORD=$(openssl rand -hex 16)
docs/database/run_all.sh            # prints one "ok" line per check and "ALL CHECKS PASSED"
```

## Validation

On 2026-11-23 `run_all.sh` was run on PostgreSQL 17.12 (fresh cluster): all scripts applied without errors,
the test data loaded as the application role, 28 of 28 constraint cases and 9 of 9 read-only role cases were
rejected as expected, no platform role is a superuser, and a newly created table received the default rights.
The same run passed on PostgreSQL 18.0.

On 2026-11-23 the application was also started with the profile `demo` against an empty `postgres:18.0` container
whose roles were created by `docker/db-init/01_roles.sh`: Flyway applied all 17 migrations as `app_admin`, the
application connected as `qopt_app` (not a superuser), the reference and demo data loaded, and `sql/90`
(as `qopt_app`), `sql/91` (as `qopt_report`) and `sql/92` (as `app_admin`) passed on the migrated database.

The scripts and the application are checked against each other by integration tests of `qopt-platform`
(`./mvnw verify`, Testcontainers, `postgres:18.0`; GitHub issue #51):
- `SchemaMatchesDocumentationIT`: a container built like `run_all.sh` and a database migrated by Flyway give the
  same normalized `pg_dump --schema-only` (column order inside a table aside) and the same table, column, default
  and routine privileges; a difference fails with a diff that names the statement and the line.
- `ConstraintsIT`: the 28 cases of `sql/90_check_constraints.sql`, read from that file, as `qopt_app` on a migrated
  database with the test data, each with the expected SQLSTATE.
- `DatabasePrivilegesIT` (cases of `sql/91` and `sql/92`, an access decision for every table), `DatabaseLogicIT`
  (triggers, procedure, views, masking), `TransactionsIT` (a failed ingest batch or analysis run stores nothing).
- CI job `database-scripts` (`.github/workflows/ci.yml`) runs `run_all.sh` on a throwaway `postgres:18.0` with
  generated passwords.

## Status of the implementation

Implemented. Flyway migrations `V1`-`V12` in `qopt-platform/src/main/resources/db/migration` produce exactly the
structure of the scripts above (checked by `SchemaMatchesDocumentationIT`): `V1`-`V4`
(an earlier form of 6 tables, PLAN.md Phase 2a), `V4_1` (interim grants for the application account), `V5` (the
8 reference tables, which replace the `CHECK` lists of V4 by foreign keys) and the repeatable `R__reference_data.sql`
(a copy of `sql/10_reference_data.sql` without psql commands, kept in step by a unit test), `V6` (users, roles,
`project.created_by_user_id` and `updated_at`), `V7`/`V7_1`/`V7_2` (normalized workload: expand in SQL, data move in Java,
contract in SQL), `V8` (detections per run, evidence and recommendation detail tables), `V9` (snapshots, verification jobs with raw run
times and verdicts, status history, audit log), `V10` and `V11` (functions, triggers, procedure, views, masking;
copies of `sql/03` and `sql/04` plus the grants the application needs before `V12`, kept in step by a unit test),
`V12` (the rights of `sql/05_grants.sql`, replacing the interim grants); the test data are
`db/testdata/R__test_data.sql`, loaded only with the Spring profile `demo`. Done:
no default passwords and a secret scan in CI (#41); two database accounts, so Flyway migrates as `app_admin` and the
application connects as `qopt_app`, created by `01_roles.sql` in the database container and in the integration
tests (#42); reference tables and data (#43); users and roles with bcrypt hashes (`V6`, #44); normalized workload tables (#45); normalized analysis results
(#46); snapshot and verification storage (#47); database logic, views and masking (#48); grants and
privilege tests (#49); demo test data (#50); tests that compare migrations and reference scripts and check constraints and
transactions (#51). All issues #41-#51 are done with the label `database` (migration list in
[`design.md` section 8](design.md#8-versioning-of-the-structure)).
