-- 90_check_constraints.sql - negative tests: every statement below must be REJECTED by the database.
-- Run as qopt_app after the test data. Each case runs in its own sub-transaction; the script fails if a bad row
-- is accepted. Output: one NOTICE line per case.
\set ON_ERROR_STOP on
SET search_path = public;

CREATE OR REPLACE FUNCTION pg_temp.expect_error(p_case text, p_sql text, p_sqlstate text) RETURNS void
    LANGUAGE plpgsql
AS $$
BEGIN
    BEGIN
        EXECUTE p_sql;
    EXCEPTION WHEN OTHERS THEN
        IF SQLSTATE <> p_sqlstate THEN
            RAISE EXCEPTION 'case "%": expected SQLSTATE %, got % (%)', p_case, p_sqlstate, SQLSTATE, SQLERRM;
        END IF;
        RAISE NOTICE 'ok   %  -> % %', rpad(p_case, 58), SQLSTATE, left(SQLERRM, 70);
        RETURN;
    END;
    RAISE EXCEPTION 'case "%": the statement was accepted but must be rejected', p_case;
END $$;

SELECT pg_temp.expect_error('plain-text password',
  $q$INSERT INTO user_account (email, full_name, password_hash) VALUES ('x@example.org', 'X Y', 'secret123')$q$, '23514');
SELECT pg_temp.expect_error('MD5 password hash',
  $q$INSERT INTO user_account (email, full_name, password_hash) VALUES ('x@example.org', 'X Y', md5('secret123'))$q$, '23514');
SELECT pg_temp.expect_error('unsalted SHA-256 hex digest as password',
  $q$INSERT INTO user_account (email, full_name, password_hash) VALUES ('x@example.org', 'X Y', encode(sha256('a'), 'hex'))$q$, '23514');
SELECT pg_temp.expect_error('duplicate e-mail in other letter case',
  $q$INSERT INTO user_account (email, full_name, password_hash) SELECT upper(email), 'X Y', password_hash FROM user_account LIMIT 1$q$, '23505');
SELECT pg_temp.expect_error('invalid e-mail',
  $q$INSERT INTO user_account (email, full_name, password_hash) SELECT 'not-an-email', 'X Y', password_hash FROM user_account LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('unknown role',
  $q$INSERT INTO user_role (user_id, role_code) SELECT id, 'SUPERHERO' FROM user_account LIMIT 1$q$, '23503');
SELECT pg_temp.expect_error('duplicate project name',
  $q$INSERT INTO project (name, token_sha256) VALUES ('petclinic-demo', sha256('other'))$q$, '23505');
SELECT pg_temp.expect_error('token digest of wrong length',
  $q$INSERT INTO project (name, token_sha256) VALUES ('p2', '\x0102')$q$, '23514');
SELECT pg_temp.expect_error('statement of another project''s batch',
  $q$INSERT INTO statement_event (project_id, batch_id, statement_text_id, started_at, duration_ns, success)
     SELECT (SELECT id FROM project WHERE name = 'orders-service'), b.id, t.id, now(), 1, true
       FROM ingest_batch b JOIN statement_text t ON t.project_id = b.project_id
      WHERE b.project_id = (SELECT id FROM project WHERE name = 'petclinic-demo') LIMIT 1$q$, '23503');
SELECT pg_temp.expect_error('negative duration',
  $q$INSERT INTO statement_event (project_id, batch_id, statement_text_id, started_at, duration_ns, success)
     SELECT b.project_id, b.id, t.id, now(), -5, true FROM ingest_batch b JOIN statement_text t ON t.project_id = b.project_id LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('params is not a JSON array',
  $q$INSERT INTO statement_event (project_id, batch_id, statement_text_id, started_at, duration_ns, params, success)
     SELECT b.project_id, b.id, t.id, now(), 5, '{"value":"anna@example.org"}', true FROM ingest_batch b JOIN statement_text t ON t.project_id = b.project_id LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('share of endpoint time above 100%',
  $q$UPDATE problem_detection SET share_of_endpoint_time = 1.2$q$, '23514');
SELECT pg_temp.expect_error('N+1 details for a full-scan problem',
  $q$INSERT INTO n_plus_one_evidence (problem_id, analysis_run_id, repeat_max, repeat_median, affected_requests)
     SELECT d.problem_id, d.analysis_run_id, 12, 12, 1 FROM problem_detection d JOIN problem p ON p.id = d.problem_id
      WHERE p.type = 'FULL_SCAN' LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('change problem type',
  $q$UPDATE problem SET type = 'FULL_SCAN' WHERE type = 'N_PLUS_ONE'$q$, '23514');
SELECT pg_temp.expect_error('index recommendation without CREATE INDEX',
  $q$UPDATE index_recommendation SET index_ddl = 'DROP TABLE owners'$q$, '23514');
SELECT pg_temp.expect_error('skip verification: UNVERIFIED -> ACCEPTED',
  $q$UPDATE recommendation SET status = 'ACCEPTED' WHERE status = 'UNVERIFIED'$q$, '23514');
SELECT pg_temp.expect_error('VERIFIED without a verdict',
  $q$UPDATE recommendation SET status = 'VERIFIED' WHERE status = 'UNVERIFIED'$q$, '23514');
SELECT pg_temp.expect_error('second active verification of one recommendation',
  $q$INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, order_seed, synthesis_seed)
     SELECT project_id, recommendation_id, snapshot_id, 1, 1 FROM verification_run WHERE status = 'QUEUED' LIMIT 1$q$, '23505');
SELECT pg_temp.expect_error('fewer than 10 repetitions',
  $q$INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, order_seed, synthesis_seed, repetitions)
     SELECT project_id, recommendation_id, snapshot_id, 1, 1, 5 FROM verification_run WHERE status = 'DONE' LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('snapshot of another project',
  $q$INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, order_seed, synthesis_seed)
     SELECT r.project_id, r.id, s.id, 1, 1 FROM recommendation r JOIN database_snapshot s ON s.project_id <> r.project_id LIMIT 1$q$, '23503');
SELECT pg_temp.expect_error('failed verification without reason',
  $q$UPDATE verification_run SET failure_reason = NULL WHERE status = 'FAILED'$q$, '23514');
SELECT pg_temp.expect_error('measurement added after the run finished',
  $q$INSERT INTO verification_measurement (verification_run_id, sequence_no, variant, is_warmup, duration_ns, statement_count)
     SELECT id, 999, 'AFTER', false, 1000, 1 FROM verification_run WHERE status = 'DONE' LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('edit a stored verdict (evidence is read-only)',
  $q$UPDATE verification_verdict SET ci_upper = ratio / 2$q$, '42501');
SELECT pg_temp.expect_error('verdict for a verification that is not running',
  $q$INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df, baseline_cv, harmful)
     SELECT id, 'IMPROVES', 0.5, 0.4, 0.6, 10, 0.01, false FROM verification_run WHERE status = 'QUEUED' LIMIT 1$q$, '23514');
SELECT pg_temp.expect_error('delete SQL text still used by statements',
  $q$DELETE FROM statement_text$q$, '23503');
SELECT pg_temp.expect_error('application changes reference data',
  $q$DELETE FROM verdict WHERE code = 'NEUTRAL'$q$, '42501');
SELECT pg_temp.expect_error('application edits the audit log',
  $q$DELETE FROM audit_log$q$, '42501');
SELECT pg_temp.expect_error('application rewrites status history',
  $q$UPDATE recommendation_status_history SET new_status = 'ACCEPTED'$q$, '42501');
