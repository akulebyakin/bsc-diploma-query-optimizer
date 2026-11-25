-- Rights of the three services (ADR 0017, docs/database/security.md section 1). Each service connects with its own
-- login role (qopt_api, qopt_ingest, qopt_worker), member of one group role (svc_api, svc_ingest, svc_worker),
-- created by docs/database/sql/01_roles.sql. Privileges go to the group roles only.
-- Rules:
-- - No default privileges for the service groups: a later migration that adds a table grants each service what it
--   needs explicitly (checklist of security.md section 3), and DatabasePrivilegesIT.SERVICE_DECISIONS fails until
--   the per-service decision is written down.
-- - Identity columns need no sequence privileges; RETURNING needs SELECT on the returned columns.
-- - Nobody but the owner gets TRUNCATE, REFERENCES or TRIGGER; no service gets DELETE except svc_api on user_role.
-- - Reference tables are readable by every service and written only by migrations.
-- - Append-only tables (audit_log, recommendation_status_history) are written by SECURITY DEFINER triggers.
-- app_read, app_write, qopt_app and qopt_report keep their rights of V12 until the platform is removed (B11).
-- The statements are copied to docs/database/sql/05_grants.sql (LogicScriptsTest keeps the two in step).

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
