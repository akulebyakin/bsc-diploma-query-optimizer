-- 05_grants.sql - access rights of the read role app_read and of the three services. Run as app_admin (owner of all
-- objects) after the objects exist. Rule for every new object: the default privileges below give app_read SELECT
-- automatically (personal data and secrets are excepted here); the services get nothing by default, each right is
-- granted below (see security.md section 3). app_write, the group of the removed qopt-platform, has no rights (V18).
\set ON_ERROR_STOP on
SET search_path = public;

-- ---------------------------------------------------------------- default privileges for future objects
ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public GRANT SELECT ON TABLES TO app_read;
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

-- refreshing the materialized view is done by its owner, through refresh_endpoint_daily_stats() (V15)

-- ---------------------------------------------------------------- functions
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA public FROM PUBLIC;
REVOKE EXECUTE ON ALL PROCEDURES IN SCHEMA public FROM PUBLIC;
GRANT EXECUTE ON FUNCTION mask_email(text), mask_full_name(text), current_platform_user_id() TO app_read;
-- trigger functions are called by the triggers, which needs no EXECUTE grant for the caller

-- ================================================================ the three services (V14 to V16 and V20, ADR 0017)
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
-- further problems of a recommendation, append-only links; the worker's UPDATE on recommendation narrowed to the
-- columns of its upsert and status change, so merged_into_id is set only by the migration (V20, ADR 0034)
GRANT SELECT, INSERT ON recommendation_problem TO svc_worker;
GRANT SELECT ON recommendation_problem TO svc_api;
REVOKE UPDATE ON recommendation FROM svc_worker;
GRANT UPDATE (problem_id, summary, before_sql, status) ON recommendation TO svc_worker;
-- AI assistant answers and their recommendations, append-only evidence (V22, ADR 0027)
GRANT SELECT, INSERT ON assistant_answer, assistant_recommendation TO svc_worker;
GRANT SELECT ON assistant_answer, assistant_recommendation TO svc_api;

-- stored scenario versions of a suggestion, append-only (V23, ADR 0042)
GRANT SELECT, INSERT ON scenario_version TO svc_api;
GRANT SELECT ON scenario_version TO svc_worker;

-- facts of the checks of the catalog, append-only evidence (V24, ADR 0050)
GRANT SELECT, INSERT ON problem_fact TO svc_worker;
GRANT SELECT ON problem_fact TO svc_api;

-- model settings of the query tuning assistant, key encrypted; app_read without the key (V25, ADR 0054)
REVOKE SELECT ON assistant_model_setting FROM app_read;
GRANT SELECT (slot, provider, base_url, model, reasoning_effort, input_usd_per_million, output_usd_per_million,
    updated_by_user_id, updated_at) ON assistant_model_setting TO app_read;
GRANT SELECT, INSERT, UPDATE, DELETE ON assistant_model_setting TO svc_api;

-- V26, ADR 0060: connection status; the digest of the replaced key is hidden from app_read
REVOKE SELECT ON collector_contact FROM app_read;
GRANT SELECT (project_id, last_seen_at, last_data_at, previous_token_hint, last_rejected_at, rejected_count)
    ON collector_contact TO app_read;
GRANT SELECT, INSERT, UPDATE (last_seen_at, last_data_at, last_rejected_at, rejected_count)
    ON collector_contact TO svc_ingest;
GRANT SELECT, INSERT, UPDATE (previous_token_sha256, previous_token_hint, last_rejected_at, rejected_count)
    ON collector_contact TO svc_api;
GRANT SELECT, INSERT ON mapping_report TO svc_ingest;
GRANT SELECT ON mapping_report TO svc_worker;
GRANT SELECT, INSERT ON problem_trace_measure TO svc_worker;
GRANT SELECT ON problem_trace_measure TO svc_api;
GRANT SELECT, INSERT, UPDATE ON batch_write_recommendation TO svc_worker;
GRANT SELECT ON batch_write_recommendation TO svc_api;

-- personal keys of AI agents, digest hidden from app_read; revoked, never deleted (V31, ADR 0063)
REVOKE SELECT ON agent_key FROM app_read;
GRANT SELECT (id, user_id, project_id, name, scope, key_hint, created_at, expires_at, last_used_at, revoked_at)
    ON agent_key TO app_read;
GRANT SELECT, INSERT ON agent_key TO svc_api;
GRANT UPDATE (revoked_at, last_used_at) ON agent_key TO svc_api;

-- members of a project, added and removed by the API (V33, ADR 0073)
GRANT SELECT, INSERT, DELETE ON project_member TO svc_api;

-- request times per endpoint (V34, ADR 0076)
GRANT SELECT, INSERT, UPDATE (database_ns, statement_count) ON request_event TO svc_ingest;
GRANT SELECT, INSERT, UPDATE (requests, duration_ns, database_ns, statement_count, min_duration_ns, max_duration_ns)
    ON endpoint_hourly TO svc_ingest;
GRANT EXECUTE ON FUNCTION duration_bucket(bigint) TO svc_ingest, svc_api;
GRANT SELECT ON request_event, endpoint_hourly TO svc_api;

-- a deleted database copy keeps its row for the results (V37, ADR 0078)
GRANT UPDATE (file_deleted_at) ON database_snapshot TO svc_api;

-- the last runs of rare jobs for the analysis (V38, ADR 0086)
GRANT SELECT ON request_event TO svc_worker;

-- fix plan of a project, and when an application started (V41, ADR 0091)
GRANT SELECT, INSERT, DELETE ON fix_plan_item TO svc_api;
GRANT UPDATE (code_changed_at, code_changed_by_user_id) ON fix_plan_item TO svc_api;
GRANT SELECT (project_id, received_at) ON mapping_report TO svc_api;

-- pull requests from the fix plan; the GitHub token is readable by svc_api only (V42, ADR 0092)
REVOKE SELECT ON repository_connection FROM app_read;
GRANT SELECT (project_id, repository, base_branch, workflow_found, connected_at, connected_by_user_id)
    ON repository_connection TO app_read;
GRANT SELECT, INSERT, UPDATE, DELETE ON repository_connection TO svc_api;
GRANT SELECT, INSERT ON fix_pull_request, fix_pull_request_item TO svc_api;
GRANT UPDATE (branch, status, failure, checks, run_id, number, url, looked_at, finished_at) ON fix_pull_request TO svc_api;

-- versions tested under equal conditions (V43, ADR 0093)
GRANT SELECT, INSERT ON version_test TO svc_ingest;
GRANT SELECT ON version_test TO svc_api;

-- the mark "Won't fix" (V47, ADR 0099)
GRANT UPDATE (status, wont_fix_reason, wont_fix_at, wont_fix_by_user_id) ON problem TO svc_api;

-- GitHub App of the platform; its secrets are readable by svc_api only (V48, ADR 0102)
REVOKE SELECT ON github_app FROM app_read;
GRANT SELECT (id, app_id, slug, client_id, created_at, created_by_user_id) ON github_app TO app_read;
GRANT SELECT, INSERT, UPDATE ON github_app TO svc_api;
GRANT SELECT (installation_id, workflow_pull_number, workflow_pull_url) ON repository_connection TO app_read;

-- progress of a running verification (V49, ADR 0103)
GRANT UPDATE (progress_step, progress_run) ON verification_run TO svc_worker;

-- result of a fix that works live (V52, ADR 0107)
GRANT UPDATE (fixed_at, after_requests, after_statements, after_executions, after_duration_ns, after_held_median_ns,
              after_held_max_ns) ON fix_plan_item TO svc_api;

-- totals per query (V53, ADR 0112)
GRANT SELECT, INSERT, UPDATE (executions, failed, duration_ns, min_duration_ns, max_duration_ns, rows_read, rows_counted)
    ON query_hourly TO svc_ingest;
GRANT SELECT ON query_hourly TO svc_api;

-- outcomes of requests and runs, and the Kafka lag (V54, ADR 0113)
GRANT UPDATE (outcomes, failed, retried, waits, waited_ns) ON endpoint_hourly TO svc_ingest;
GRANT SELECT, INSERT, UPDATE (messages, reported_at) ON kafka_lag TO svc_ingest;
GRANT SELECT ON kafka_lag TO svc_api;
