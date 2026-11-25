-- Interim access rights for the application account (GitHub issue #42). Migrations run as app_admin, the owner of
-- every object; the platform connects as qopt_app, a member of app_write without DDL rights
-- (docs/database/security.md). The roles are created once by docs/database/sql/01_roles.sql.
--
-- Version 4.1 sits between the applied V4 and the planned V5..V12 of the design (docs/database/design.md section 8).
-- V12__grants.sql replaces these grants with the full set of docs/database/sql/05_grants.sql.

-- Tables of V2-V4: the application reads and writes them. No TRUNCATE, no structure changes.
GRANT SELECT, INSERT, UPDATE, DELETE
    ON project, ingest_batch, statement_event, analysis_run, problem, recommendation TO app_write;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO app_write;

-- Tables created by later migrations (as app_admin) get the same rights automatically, so the application keeps
-- working between V5 and V12. Exceptions (reference data, append-only tables, personal data) are revoked in the
-- migration that creates the table (checklist in docs/database/security.md section 3).
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app_write;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO app_write;
