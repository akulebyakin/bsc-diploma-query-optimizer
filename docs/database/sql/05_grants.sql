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
-- refreshing the materialized view is done by its owner, through refresh_endpoint_daily_stats() (V15)

-- ---------------------------------------------------------------- functions
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA public FROM PUBLIC;
REVOKE EXECUTE ON ALL PROCEDURES IN SCHEMA public FROM PUBLIC;
GRANT EXECUTE ON FUNCTION mask_email(text), mask_full_name(text), current_platform_user_id() TO app_read;
GRANT EXECUTE ON PROCEDURE complete_analysis_run(bigint) TO app_write;
-- trigger functions are called by the triggers, which needs no EXECUTE grant for the caller

-- ================================================================ the three services (V14 to V16, ADR 0017)
-- Group roles svc_api, svc_ingest, svc_worker; no default privileges: every new table is granted explicitly.
-- ---------------------------------------------------------------- every service
GRANT USAGE ON SCHEMA public TO svc_api, svc_ingest, svc_worker;
GRANT SELECT ON role, problem_type, problem_status, recommendation_kind, recommendation_status,
    recommendation_status_transition, verification_status, verdict TO svc_api, svc_ingest, svc_worker;

-- ---------------------------------------------------------------- svc_ingest: collector batches
-- the key check reads the token digest only
GRANT SELECT (id, token_sha256) ON project TO svc_ingest;
-- workload rows are inserted (ON CONFLICT DO NOTHING) and read back for their keys; never changed or deleted
GRANT SELECT, INSERT ON ingest_batch, endpoint, code_location, query_fingerprint, statement_text, statement_event
    TO svc_ingest;

-- ---------------------------------------------------------------- svc_worker: analysis and verification
-- projects without the key columns, as for app_read
GRANT SELECT (id, name, created_by_user_id, created_at, updated_at) ON project TO svc_worker;
GRANT SELECT ON database_snapshot TO svc_worker;
GRANT SELECT ON ingest_batch, endpoint, code_location, query_fingerprint, statement_text, statement_event
    TO svc_worker;
-- analysis results: a run is created and completed, problems and recommendations are upserted across runs
GRANT SELECT, INSERT, UPDATE ON analysis_run, problem, recommendation, index_recommendation,
    orm_fix_recommendation, rewrite_recommendation TO svc_worker;
GRANT SELECT, INSERT ON problem_detection, n_plus_one_evidence, full_scan_evidence TO svc_worker;
-- verification jobs: the worker claims and finishes a job; it cannot move it to another recommendation, snapshot
-- or requester
GRANT SELECT ON verification_run TO svc_worker;
GRANT UPDATE (status, started_at, finished_at, failure_reason, repetitions, warmup_runs, order_seed, synthesis_seed,
    latency_ms, cpu_limit, memory_limit_mb, image_digest, batch_form, evidence) ON verification_run TO svc_worker;
-- evidence is inserted once and never changed
GRANT SELECT, INSERT ON verification_measurement, verification_verdict TO svc_worker;
GRANT EXECUTE ON PROCEDURE complete_analysis_run(bigint) TO svc_worker;

-- ---------------------------------------------------------------- svc_api: JSON API of the SPA and of scripts
-- users: every column except the password hash, which the API neither reads nor writes (ADR 0019)
GRANT SELECT (id, email, full_name, is_active, created_at, updated_at, last_login_at) ON user_account TO svc_api;
GRANT INSERT (email, full_name, is_active) ON user_account TO svc_api;
GRANT UPDATE (email, full_name, is_active, updated_at, last_login_at) ON user_account TO svc_api;
GRANT SELECT, INSERT, DELETE ON user_role TO svc_api;
-- projects and their access keys, database copies registered by a DBA
GRANT SELECT, INSERT, UPDATE ON project TO svc_api;
GRANT SELECT, INSERT ON database_snapshot TO svc_api;
-- read models of the screens
GRANT SELECT ON ingest_batch, endpoint, code_location, query_fingerprint, statement_text, statement_event,
    analysis_run, problem, problem_detection, n_plus_one_evidence, full_scan_evidence, recommendation,
    index_recommendation, orm_fix_recommendation, rewrite_recommendation, recommendation_status_history,
    verification_run, verification_measurement, verification_verdict TO svc_api;
GRANT SELECT ON v_user_account_masked, v_problem_list, v_verification_summary, v_recommendation_overview,
    mv_endpoint_daily_stats TO svc_api;
-- functions called inside the views run with the rights of the caller
GRANT EXECUTE ON FUNCTION mask_email(text), mask_full_name(text), current_platform_user_id() TO svc_api;
-- decisions change only the status of a recommendation (the database checks the transition and writes the history)
GRANT UPDATE (status) ON recommendation TO svc_api;
-- verification requests: queued by the API, afterwards only cancelled (status) by it
GRANT INSERT ON verification_run TO svc_api;
GRANT UPDATE (status) ON verification_run TO svc_api;
-- refresh of the materialized view through the SECURITY DEFINER function (V15)
GRANT EXECUTE ON FUNCTION refresh_endpoint_daily_stats() TO svc_worker;
-- link to the Keycloak user (V16)
GRANT SELECT (idp_subject), INSERT (idp_subject), UPDATE (idp_subject) ON user_account TO svc_api;
