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
| Migrations in Git, versioning of the structure | [`design.md` section 8](design.md#8-versioning-of-the-structure); migrations in [`qopt-migrate/src/main/resources/db/migration/`](../../qopt-migrate/src/main/resources/db/migration/) |
| Choice of DBMS, why OLTP and no OLAP or NoSQL part | [`design.md` section 1](design.md#1-purpose-and-choice-of-database) |
| Normalization to third normal form, relationship types | [`design.md` section 2](design.md#2-structure-and-normalization-third-normal-form) |
| Keys, constraints, data integrity | [`design.md` section 3](design.md#3-data-integrity), constraints listed per table in the data dictionary |
| Transactions | [`design.md` section 4](design.md#4-transactions) |
| Roles `app_read` (with the empty former platform group `app_write`, V18), admin, one role per service (`svc_api`, `svc_ingest`, `svc_worker`); monitoring login `qopt_monitor` (member of `pg_monitor`, no platform data); no superuser at run time; rights for new objects | [`security.md` sections 1-3](security.md#1-roles), [`sql/01_roles.sql`](sql/01_roles.sql), [`sql/05_grants.sql`](sql/05_grants.sql) |
| Passwords only as modern hashes (bcrypt or Argon2id), no secrets in the repository | [`security.md` section 4](security.md#4-passwords-and-secrets) |
| Test data and edge cases | [`test-data.md`](test-data.md), [`sql/20_test_data.sql`](sql/20_test_data.sql), [`sql/21_test_data_checks.sql`](sql/21_test_data_checks.sql) |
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
    01_roles.sql          roles and the databases qopt and keycloak; run once by the superuser, passwords from
                          environment variables
    02_schema.sql         tables, keys, constraints, indexes
    03_functions_triggers.sql
    04_views.sql
    05_grants.sql         rights and default privileges
    10_reference_data.sql fixed values (idempotent)
    20_test_data.sql      synthetic test data (run as the application role)
    21_test_data_checks.sql  examples of the checks C03-C09 for the demo projects (after 20)
    90_check_constraints.sql      24 negative tests (must be rejected)
    91_check_read_role.sql        read-only role: masking and denied writes
    92_check_admin_and_superuser.sql  no superuser, default privileges for new tables
    93_check_service_roles.sql    run as each service role: allowed work and denied operations
  run_all.sh              builds everything on a fresh server and runs all checks
  tools/gen_data_dictionary.py
```

## How to run

On any fresh PostgreSQL 15 or later (the project pins 18.0). No password is stored in the repository; choose local
values:

```bash
docker run --rm -d --name qopt-db-check -p 127.0.0.1:55499:5432 -e POSTGRES_PASSWORD="$(openssl rand -hex 16)" postgres:18.0
export PGHOST=127.0.0.1 PGPORT=55499 PGUSER=postgres PGPASSWORD=<the superuser password chosen above>
for v in ADMIN APP REPORT API INGEST WORKER KEYCLOAK; do export QOPT_DB_${v}_PASSWORD=$(openssl rand -hex 16); done
docs/database/run_all.sh            # prints one "ok" line per check and "ALL CHECKS PASSED"
```

## Validation

- `run_all.sh` passes on fresh PostgreSQL 17.12 and 18.0 clusters (2026-11-23): 28 of 28 constraint cases and 9 of 9
  read-only role cases are rejected, no platform role is a superuser, a new table gets the default rights.
- With the service roles (V14-V17, step B3) `run_all.sh` passes on a fresh `postgres:18.0` (2026-11-25, also with
  `--recreate`): additionally 9, 7 and 7 denied cases for `qopt_api`, `qopt_ingest` and `qopt_worker`, and the worker
  refreshes `mv_endpoint_daily_stats` through `refresh_endpoint_daily_stats()`.
- Integration tests (`./mvnw verify`, Testcontainers, `postgres:18.0`); the migration-only tests are in `qopt-migrate`
  (`SchemaMatchesDocumentationIT`, `ConstraintsIT`, `DatabasePrivilegesIT`, `DatabaseRulesIT`, `ReferenceDataIT`,
  `WorkloadDataMigrationIT`), the others in the services:
  - `SchemaMatchesDocumentationIT`: the Flyway migrations and the scripts in `sql/` give the same schema and the same
    privileges; any difference fails with a diff.
  - `ConstraintsIT`: the 24 cases of `sql/90_check_constraints.sql`, read from that file, as the owner `app_admin`.
  - `DatabasePrivilegesIT` (`sql/91`, `sql/92`, `sql/93`, an access decision for every table, exact rights of each
    service role on every table and view, behaviour of the three service roles, no right left for `app_write`),
    `DatabaseRulesIT` (triggers, procedure, views, masking); `IngestTransactionsIT` (`qopt-ingest`: a refused batch
    stores nothing, parallel batches create no duplicate shared rows); `PetClinicAnalysisIT`, `AnalysisMigrationIT`,
    `WorkloadMigrationIT` and `VerificationIT` (`qopt-worker`: a failed run stores nothing, migrated data give the
    same analysis, a verdict verifies the recommendation with its history row in one transaction).
- CI job `database-scripts` runs `run_all.sh` on a throwaway `postgres:18.0`.

## Status

Implemented in GitHub issues #41-#51 (label `database`) and step B3 of `docs/backend/implementation-plan.md`
(service roles). Flyway migrations `V1`-`V19` in
`qopt-migrate/src/main/resources/db/migration/` produce exactly the structure of `sql/`; the list is in
[`design.md` section 8](design.md#8-versioning-of-the-structure).
