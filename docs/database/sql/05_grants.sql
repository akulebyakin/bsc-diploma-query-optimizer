-- 05_grants.sql - access rights of app_read and app_write. Run as app_admin (owner of all objects) after the
-- objects exist. Rule for every new object: default privileges below give the standard rights automatically;
-- tables that are append-only, reference data or hold personal data get their exceptions here (see security.md).
\set ON_ERROR_STOP on
SET search_path = public;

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
