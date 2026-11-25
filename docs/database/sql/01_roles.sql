-- 01_roles.sql - one-time bootstrap of roles and databases. Run ONCE by the PostgreSQL superuser (for example
-- by the init script of the database container). The services never use this script or the superuser.
--
-- Passwords are NOT stored in this file. They are passed as psql variables from environment variables:
--   psql -v admin_password="$QOPT_DB_ADMIN_PASSWORD" -v app_password="$QOPT_DB_APP_PASSWORD" \
--        -v report_password="$QOPT_DB_REPORT_PASSWORD" -v api_password="$QOPT_DB_API_PASSWORD" \
--        -v ingest_password="$QOPT_DB_INGEST_PASSWORD" -v worker_password="$QOPT_DB_WORKER_PASSWORD" \
--        -v keycloak_password="$QOPT_DB_KEYCLOAK_PASSWORD" [-v monitor_password="$POSTGRES_EXPORTER_PASSWORD"] \
--        -f 01_roles.sql
-- monitor_password is optional: without it the monitoring role qopt_monitor (postgres_exporter, ADR 0023) is not
-- created, and the exporter's login fails (alert QoptDatabaseDown) until the role is added.
-- PostgreSQL stores role passwords as SCRAM-SHA-256 verifiers (password_encryption = scram-sha-256, the default).
\set ON_ERROR_STOP on
SET password_encryption = 'scram-sha-256';

-- Every password variable is required; a missing one stops the script before anything is created.
\set missing ''
\if :{?admin_password} \else \set missing :missing ' admin_password' \endif
\if :{?app_password} \else \set missing :missing ' app_password' \endif
\if :{?report_password} \else \set missing :missing ' report_password' \endif
\if :{?api_password} \else \set missing :missing ' api_password' \endif
\if :{?ingest_password} \else \set missing :missing ' ingest_password' \endif
\if :{?worker_password} \else \set missing :missing ' worker_password' \endif
\if :{?keycloak_password} \else \set missing :missing ' keycloak_password' \endif
SELECT :'missing' <> '' AS some_password_missing \gset
\if :some_password_missing
\warn 'missing psql variables:' :missing
DO $$ BEGIN RAISE EXCEPTION 'every password variable is required, see the header of 01_roles.sql'; END $$;
\endif

-- Group roles (cannot log in). Privileges are granted to these groups, never to login users directly.
CREATE ROLE app_read  NOLOGIN;                 -- read-only access, personal data only through masked views
CREATE ROLE app_write NOLOGIN IN ROLE app_read; -- read + insert/update/delete of operational data, no DDL
-- One group per service (ADR 0017); their rights are granted by migration V14.
CREATE ROLE svc_api    NOLOGIN;
CREATE ROLE svc_ingest NOLOGIN;
CREATE ROLE svc_worker NOLOGIN;

-- Login roles. None of them is a superuser, none can create databases or roles.
CREATE ROLE app_admin LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION PASSWORD :'admin_password';
COMMENT ON ROLE app_admin IS 'Owner of all schema objects; used only by Flyway migrations and by the database administrator';
CREATE ROLE qopt_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE app_write PASSWORD :'app_password';
COMMENT ON ROLE qopt_app IS 'Runtime account of the retired platform application (member of app_write); removed with qopt-platform';
CREATE ROLE qopt_report LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE app_read PASSWORD :'report_password';
COMMENT ON ROLE qopt_report IS 'Read-only account for support and reports (member of app_read)';
CREATE ROLE qopt_api LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE svc_api PASSWORD :'api_password';
COMMENT ON ROLE qopt_api IS 'Runtime account of the qopt-api service (member of svc_api)';
CREATE ROLE qopt_ingest LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE svc_ingest PASSWORD :'ingest_password';
COMMENT ON ROLE qopt_ingest IS 'Runtime account of the qopt-ingest service (member of svc_ingest)';
CREATE ROLE qopt_worker LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE svc_worker PASSWORD :'worker_password';
COMMENT ON ROLE qopt_worker IS 'Runtime account of the qopt-worker service (member of svc_worker)';
-- Keycloak (ADR 0019) keeps its own tables in its own database; it has no rights in qopt.
CREATE ROLE keycloak LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION PASSWORD :'keycloak_password';
COMMENT ON ROLE keycloak IS 'Owner of the database keycloak; used only by the Keycloak server';
-- Monitoring (ADR 0023, step B14): postgres_exporter reads server statistics through the built-in role pg_monitor.
-- It gets CONNECT on qopt and nothing else: no schema usage, so no platform table or view is readable.
\if :{?monitor_password}
CREATE ROLE qopt_monitor LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE pg_monitor PASSWORD :'monitor_password';
COMMENT ON ROLE qopt_monitor IS 'Login of postgres_exporter (member of pg_monitor); no rights on platform objects';
\endif

-- The database belongs to app_admin; since PostgreSQL 15 the public schema belongs to the database owner.
CREATE DATABASE qopt OWNER app_admin ENCODING 'UTF8' TEMPLATE template0;
REVOKE ALL ON DATABASE qopt FROM PUBLIC;
GRANT CONNECT ON DATABASE qopt TO app_read;   -- app_write and both login users inherit it
GRANT TEMPORARY ON DATABASE qopt TO app_write; -- temporary tables for batch loads and the test data script
GRANT CONNECT ON DATABASE qopt TO svc_api, svc_ingest, svc_worker; -- no TEMPORARY: the services need none
\if :{?monitor_password}
GRANT CONNECT ON DATABASE qopt TO qopt_monitor; -- statistics views only, through pg_monitor
\endif

-- Keycloak creates and migrates its own schema in the public schema of its database, which it owns.
CREATE DATABASE keycloak OWNER keycloak ENCODING 'UTF8' TEMPLATE template0;
REVOKE ALL ON DATABASE keycloak FROM PUBLIC;

\connect qopt
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO app_read;
-- Functions are executable by PUBLIC by default; new functions of app_admin are not.
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
