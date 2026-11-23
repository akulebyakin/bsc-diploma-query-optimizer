-- 01_roles.sql - one-time bootstrap of roles and the database. Run ONCE by the PostgreSQL superuser (for example
-- by the init script of the database container). The application never uses this script or the superuser.
--
-- Passwords are NOT stored in this file. They are passed as psql variables from environment variables:
--   psql -v admin_password="$QOPT_DB_ADMIN_PASSWORD" -v app_password="$QOPT_DB_APP_PASSWORD" \
--        -v report_password="$QOPT_DB_REPORT_PASSWORD" -f 01_roles.sql
-- PostgreSQL stores role passwords as SCRAM-SHA-256 verifiers (password_encryption = scram-sha-256, the default).
\set ON_ERROR_STOP on
SET password_encryption = 'scram-sha-256';

-- Group roles (cannot log in). Privileges are granted to these groups, never to login users directly.
CREATE ROLE app_read  NOLOGIN;                 -- read-only access, personal data only through masked views
CREATE ROLE app_write NOLOGIN IN ROLE app_read; -- read + insert/update/delete of operational data, no DDL

-- Login roles. None of them is a superuser, none can create databases or roles.
CREATE ROLE app_admin LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION PASSWORD :'admin_password';
COMMENT ON ROLE app_admin IS 'Owner of all schema objects; used only by Flyway migrations and by the database administrator';
CREATE ROLE qopt_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE app_write PASSWORD :'app_password';
COMMENT ON ROLE qopt_app IS 'Runtime account of the platform application (member of app_write)';
CREATE ROLE qopt_report LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION IN ROLE app_read PASSWORD :'report_password';
COMMENT ON ROLE qopt_report IS 'Read-only account for support and reports (member of app_read)';

-- The database belongs to app_admin; since PostgreSQL 15 the public schema belongs to the database owner.
CREATE DATABASE qopt OWNER app_admin ENCODING 'UTF8' TEMPLATE template0;
REVOKE ALL ON DATABASE qopt FROM PUBLIC;
GRANT CONNECT ON DATABASE qopt TO app_read;   -- app_write and both login users inherit it
GRANT TEMPORARY ON DATABASE qopt TO app_write; -- temporary tables for batch loads and the test data script

\connect qopt
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO app_read;
-- Functions are executable by PUBLIC by default; new functions of app_admin are not.
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
