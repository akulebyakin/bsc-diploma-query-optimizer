-- 91_check_read_role.sql - run as qopt_report (member of app_read). Reads work, personal data are masked,
-- every write is rejected.
\set ON_ERROR_STOP on
SET search_path = public;

-- allowed: problem list, verification summary, masked users
SELECT count(*) AS problems FROM v_problem_list;
SELECT count(*) AS verifications FROM v_verification_summary;
SELECT email_masked, full_name_masked FROM v_user_account_masked ORDER BY id LIMIT 3;
SELECT id, is_active FROM user_account ORDER BY id LIMIT 1;   -- non-personal columns are readable

-- denied: personal data, secrets, writes, DDL
-- (app_read cannot create temporary objects, so the cases run in one DO block)
DO $$
DECLARE
    c record;
BEGIN
    FOR c IN SELECT * FROM (VALUES
        ('read e-mail in clear text',   'SELECT email FROM user_account'),
        ('read password hashes',        'SELECT password_hash FROM user_account'),
        ('read project token digests',  'SELECT token_sha256 FROM project'),
        ('read assistant model keys',   'SELECT api_key_encrypted FROM assistant_model_setting'),
        ('read GitHub tokens',          'SELECT token_encrypted FROM repository_connection'),
        ('read the GitHub App key',     'SELECT private_key_encrypted FROM github_app'),
        ('read replaced key digests',   'SELECT previous_token_sha256 FROM collector_contact'),
        ('read agent key digests',      'SELECT key_sha256 FROM agent_key'),
        ('insert a project',            $q$INSERT INTO project (name, token_sha256) VALUES ('x', sha256('x'))$q$),
        ('update a recommendation',     $q$UPDATE recommendation SET summary = 'x'$q$),
        ('delete statements',           'DELETE FROM statement_event'),
        ('create a table',              'CREATE TABLE public.hack (id int)'),
        ('drop a table',                'DROP TABLE audit_log'),
        ('run the analysis procedure',  'CALL complete_analysis_run(1)')) AS t(name, stmt)
    LOOP
        BEGIN
            EXECUTE c.stmt;
            RAISE EXCEPTION 'case "%": app_read was allowed to do this', c.name;
        EXCEPTION WHEN insufficient_privilege THEN
            RAISE NOTICE 'ok   denied: %', c.name;
        END;
    END LOOP;
END $$;
