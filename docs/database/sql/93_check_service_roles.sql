-- 93_check_service_roles.sql - run once as each service role: qopt_api, qopt_ingest and qopt_worker (V14 to V16,
-- ADR 0017). Each role does what its service needs; everything else is rejected with "permission denied".
-- The cases mirror DatabasePrivilegesIT. The services cannot create temporary objects, so each branch stores its
-- denied cases as a JSON array in a session setting; one DO block runs them, each in its own subtransaction.
\set ON_ERROR_STOP on
SET search_path = public;

SELECT current_user = 'qopt_api' AS is_api, current_user = 'qopt_ingest' AS is_ingest,
       current_user = 'qopt_worker' AS is_worker \gset
\if :is_api
-- allowed: screens read the views and clear-text users (never password hashes)
SELECT count(*) AS problems FROM v_problem_list;
SELECT count(*) AS masked_users FROM v_user_account_masked;
SELECT count(*) AS users_with_email FROM user_account WHERE email IS NOT NULL;
SELECT set_config('qopt.check_cases', jsonb_agg(jsonb_build_array(name, stmt))::text, false) FROM (VALUES
    ('read password hashes', 'SELECT password_hash FROM user_account'),
    ('change a password hash', 'UPDATE user_account SET password_hash = NULL'),
    ('delete a user', 'DELETE FROM user_account'),
    ('edit a recommendation text', $q$UPDATE recommendation SET summary = 'x'$q$),
    ('edit a verification result', $q$UPDATE verification_run SET failure_reason = 'x'$q$),
    ('store a verdict', $q$INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df, baseline_cv, harmful) VALUES (1, 'IMPROVES', 1, 1, 1, 1, 0, false)$q$),
    ('read the audit log', 'SELECT count(*) FROM audit_log'),
    ('refresh the statistics', 'SELECT refresh_endpoint_daily_stats()'),
    ('create a table', 'CREATE TABLE public.hack (id int)')) AS t(name, stmt) \gset check_
\elif :is_ingest
-- allowed: the key check reads only the token digest
SELECT count(*) AS projects_with_key FROM project WHERE token_sha256 IS NOT NULL;
SELECT set_config('qopt.check_cases', jsonb_agg(jsonb_build_array(name, stmt))::text, false) FROM (VALUES
    ('read users', 'SELECT count(*) FROM user_account'),
    ('read project names', 'SELECT name FROM project'),
    ('read problems', 'SELECT count(*) FROM problem'),
    ('change collected statements', $q$UPDATE endpoint SET name = 'x'$q$),
    ('delete collected statements', 'DELETE FROM statement_event'),
    ('run the analysis procedure', 'CALL complete_analysis_run(1)'),
    ('refresh the statistics', 'SELECT refresh_endpoint_daily_stats()')) AS t(name, stmt) \gset check_
\elif :is_worker
-- allowed: the materialized view is refreshed through the SECURITY DEFINER function
SELECT refresh_endpoint_daily_stats();
SELECT count(*) AS statements FROM statement_event;
SELECT set_config('qopt.check_cases', jsonb_agg(jsonb_build_array(name, stmt))::text, false) FROM (VALUES
    ('change user roles', $q$UPDATE user_role SET role_code = 'DBA'$q$),
    ('read users', 'SELECT count(*) FROM user_account'),
    ('read project token digests', 'SELECT token_sha256 FROM project'),
    ('move a job to another recommendation', 'UPDATE verification_run SET recommendation_id = recommendation_id'),
    ('edit raw measurements', 'UPDATE verification_measurement SET duration_ns = 1'),
    ('delete problems', 'DELETE FROM problem'),
    ('refresh as the owner', 'REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats')) AS t(name, stmt) \gset check_
\else
\warn 'run this script as qopt_api, qopt_ingest or qopt_worker'
DO $$ BEGIN RAISE EXCEPTION 'unexpected role %', current_user; END $$;
\endif
DO $$
DECLARE
    c record;
BEGIN
    FOR c IN SELECT x ->> 0 AS name, x ->> 1 AS stmt
               FROM jsonb_array_elements(current_setting('qopt.check_cases')::jsonb) AS x LOOP
        BEGIN
            EXECUTE c.stmt;
            RAISE EXCEPTION 'case "%": % was allowed to do this', c.name, current_user;
        EXCEPTION WHEN insufficient_privilege THEN
            RAISE NOTICE 'ok   % denied: %', current_user, c.name;
        END;
    END LOOP;
END $$;
