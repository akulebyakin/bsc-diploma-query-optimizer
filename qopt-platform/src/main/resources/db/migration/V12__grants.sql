-- Access rights of app_read and app_write as designed (docs/database/security.md, GitHub issue #49).
-- Step 1 removes the interim rights of V4_1 to V11 (DML for app_write on every table through its default
-- privileges, direct SELECT for app_write); step 2 is docs/database/sql/05_grants.sql without its psql commands
-- (LogicScriptsTest keeps the two in step); step 3 covers Flyway's own history table, which the reference scripts
-- do not have. Every later migration that adds an object follows the checklist in security.md section 3 and
-- extends DatabasePrivilegesIT.

-- ------------------------------------------------------------------ 1. start from no rights
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM app_read, app_write;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM app_read, app_write;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM app_read, app_write;
REVOKE ALL ON ALL PROCEDURES IN SCHEMA public FROM app_read, app_write;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public REVOKE ALL ON TABLES FROM app_read, app_write;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public REVOKE ALL ON SEQUENCES FROM app_read, app_write;

-- ------------------------------------------------------------------ 2. 05_grants.sql
-- ---------------------------------------------------------------- default privileges for future objects
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public GRANT SELECT ON TABLES TO app_read;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public GRANT INSERT, UPDATE, DELETE ON TABLES TO app_write;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO app_write;
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;

-- ---------------------------------------------------------------- app_read: read everything ...
GRANT USAGE ON SCHEMA public TO app_read;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO app_read;          -- includes views and the materialized view
-- ... except personal data and secrets: users only through the masked view, project token digests hidden
REVOKE SELECT ON user_account FROM app_read;
GRANT SELECT (id, is_active, created_at, updated_at, last_login_at) ON user_account TO app_read;
REVOKE SELECT ON project FROM app_read;
GRANT SELECT (id, name, created_by_user_id, created_at, updated_at) ON project TO app_read;
-- v_recommendation_overview and v_user_account_masked run with the rights of their owner and return masked values

-- ---------------------------------------------------------------- app_write: the application
GRANT SELECT ON user_account, project TO app_write;               -- login check and token lookup need full rows
GRANT INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO app_write;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO app_write;
-- reference data is changed only by migrations
REVOKE INSERT, UPDATE, DELETE ON role, problem_type, problem_status, recommendation_kind, recommendation_status,
    recommendation_status_transition, verification_status, verdict FROM app_write;
-- append-only tables are written only by SECURITY DEFINER triggers
REVOKE INSERT, UPDATE, DELETE ON audit_log, recommendation_status_history FROM app_write;
-- raw evidence of a verification is never edited
REVOKE UPDATE ON verification_measurement, verification_verdict FROM app_write;
-- views are read-only for everybody
REVOKE INSERT, UPDATE, DELETE ON v_user_account_masked, v_problem_list, v_verification_summary,
    v_recommendation_overview FROM app_write;
-- refreshing the materialized view is done by its owner (scheduled job connected as app_admin)

-- ---------------------------------------------------------------- functions
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA public FROM PUBLIC;
REVOKE EXECUTE ON ALL PROCEDURES IN SCHEMA public FROM PUBLIC;
GRANT EXECUTE ON FUNCTION mask_email(text), mask_full_name(text), current_platform_user_id() TO app_read;
GRANT EXECUTE ON PROCEDURE complete_analysis_run(bigint) TO app_write;
-- trigger functions are called by the triggers, which needs no EXECUTE grant for the caller

-- ------------------------------------------------------------------ 3. Flyway's history table
-- Created by Flyway as app_admin; the grants ON ALL TABLES above reached it. Only migrations (app_admin) use it.
REVOKE ALL ON flyway_schema_history FROM app_read, app_write;
