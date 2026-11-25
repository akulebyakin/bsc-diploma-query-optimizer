-- Retire the role of the removed qopt-platform (step B11 of docs/backend/implementation-plan.md, ADR 0017).
-- The platform connected as qopt_app, the only login member of app_write. Every service now connects with its own
-- role (qopt_api, qopt_ingest, qopt_worker; rights of V14 to V16), so app_write loses every right it was given by
-- V4_1 to V12, including the default privileges for future tables and sequences and TEMPORARY on the database.
-- app_write stays as an empty NOLOGIN group: the applied migrations V4_1 to V12 grant to it, and applied migrations
-- are never edited. app_read (qopt_report) is unchanged.
--
-- The login role qopt_app itself cannot be dropped here: app_admin has no CREATEROLE right. New servers no longer
-- create it (docs/database/sql/01_roles.sql); on an existing server the database administrator drops it once as the
-- superuser (docs/database/security.md section 2). Until then it has only the read rights of app_read.

REVOKE ALL ON ALL TABLES IN SCHEMA public FROM app_write;      -- tables, views and the materialized view
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM app_write;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM app_write;
REVOKE ALL ON ALL PROCEDURES IN SCHEMA public FROM app_write;   -- complete_analysis_run(bigint)
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public REVOKE ALL ON TABLES FROM app_write;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public REVOKE ALL ON SEQUENCES FROM app_write;

DO $$
BEGIN
    -- app_admin owns the database, so it may take back TEMPORARY (01_roles.sql granted it to app_write)
    EXECUTE format('REVOKE TEMPORARY ON DATABASE %I FROM app_write', current_database());
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'qopt_app') THEN
        RAISE WARNING 'role qopt_app of the removed qopt-platform still exists; drop it as the superuser: DROP ROLE qopt_app';
    END IF;
END $$;
