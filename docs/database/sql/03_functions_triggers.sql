-- 03_functions_triggers.sql - business rules kept in the database: functions, procedures and triggers.
-- Run as app_admin after 02_schema.sql. Functions that write to protected tables are SECURITY DEFINER (they run with
-- the rights of app_admin) and have a fixed search_path, so app_write needs no direct write access to those tables.
\set ON_ERROR_STOP on
SET search_path = public;

-- ---------------------------------------------------------------------------------------------
-- 1. Current platform user of the transaction. The application runs
--      SET LOCAL qopt.current_user_id = '<id>'
--    at the start of every transaction made on behalf of a signed-in user. NULL = system job.
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION current_platform_user_id() RETURNS bigint
    LANGUAGE sql STABLE
AS $$ SELECT nullif(current_setting('qopt.current_user_id', true), '')::bigint $$;

-- ---------------------------------------------------------------------------------------------
-- 2. updated_at is maintained by the database, not by each caller
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION trg_set_updated_at() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    NEW.updated_at := greatest(now(), OLD.updated_at);
    RETURN NEW;
END $$;

CREATE TRIGGER user_account_updated_at BEFORE UPDATE ON user_account
    FOR EACH ROW EXECUTE FUNCTION trg_set_updated_at();
CREATE TRIGGER project_updated_at BEFORE UPDATE ON project
    FOR EACH ROW EXECUTE FUNCTION trg_set_updated_at();
CREATE TRIGGER problem_updated_at BEFORE UPDATE ON problem
    FOR EACH ROW EXECUTE FUNCTION trg_set_updated_at();
CREATE TRIGGER recommendation_updated_at BEFORE UPDATE ON recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_set_updated_at();

-- ---------------------------------------------------------------------------------------------
-- 3. Detail rows must match the type of their parent (an N+1 detail only for an N+1 problem, and so on).
--    A foreign key cannot express this, so a trigger checks it.
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION trg_check_detail_type() RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    expected text := TG_ARGV[0];
    actual   text;
BEGIN
    IF TG_TABLE_NAME IN ('n_plus_one_evidence', 'full_scan_evidence') THEN
        SELECT p.type INTO actual FROM problem p WHERE p.id = NEW.problem_id;
    ELSE
        SELECT r.kind INTO actual FROM recommendation r WHERE r.id = NEW.recommendation_id;
    END IF;
    IF actual IS DISTINCT FROM expected THEN
        RAISE EXCEPTION '% row requires parent of type %, found %', TG_TABLE_NAME, expected, coalesce(actual, 'none')
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER n_plus_one_evidence_type BEFORE INSERT OR UPDATE ON n_plus_one_evidence
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('N_PLUS_ONE');
CREATE TRIGGER full_scan_evidence_type BEFORE INSERT OR UPDATE ON full_scan_evidence
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('FULL_SCAN');
CREATE TRIGGER index_recommendation_kind BEFORE INSERT OR UPDATE ON index_recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('CREATE_INDEX');
CREATE TRIGGER orm_fix_recommendation_kind BEFORE INSERT OR UPDATE ON orm_fix_recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('N_PLUS_ONE_FIX');
CREATE TRIGGER rewrite_recommendation_kind BEFORE INSERT OR UPDATE ON rewrite_recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('QUERY_REWRITE');

-- The type of a problem and the kind of a recommendation do not change after creation.
CREATE FUNCTION trg_forbid_type_change() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'column % of % cannot be changed', TG_ARGV[0], TG_TABLE_NAME USING ERRCODE = 'check_violation';
END $$;
CREATE TRIGGER problem_type_fixed BEFORE UPDATE OF type ON problem
    FOR EACH ROW WHEN (OLD.type IS DISTINCT FROM NEW.type) EXECUTE FUNCTION trg_forbid_type_change('type');
CREATE TRIGGER recommendation_kind_fixed BEFORE UPDATE OF kind ON recommendation
    FOR EACH ROW WHEN (OLD.kind IS DISTINCT FROM NEW.kind) EXECUTE FUNCTION trg_forbid_type_change('kind');

-- ---------------------------------------------------------------------------------------------
-- 4. Recommendation life cycle: only allowed transitions; VERIFIED needs a verdict; every change is
--    written to recommendation_status_history.
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION trg_recommendation_status_check() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM recommendation_status_transition t
                   WHERE t.from_status = OLD.status AND t.to_status = NEW.status) THEN
        RAISE EXCEPTION 'recommendation %: status change % -> % is not allowed', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.status = 'VERIFIED' AND NOT EXISTS (
            SELECT 1 FROM verification_run v JOIN verification_verdict d ON d.verification_run_id = v.id
            WHERE v.recommendation_id = NEW.id AND v.status = 'DONE') THEN
        RAISE EXCEPTION 'recommendation %: VERIFIED requires a finished verification with a verdict', NEW.id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER recommendation_status_check BEFORE UPDATE OF status ON recommendation
    FOR EACH ROW WHEN (OLD.status IS DISTINCT FROM NEW.status) EXECUTE FUNCTION trg_recommendation_status_check();

CREATE FUNCTION trg_recommendation_status_history() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
AS $$
BEGIN
    INSERT INTO recommendation_status_history (recommendation_id, old_status, new_status, changed_by_user_id, reason)
    VALUES (NEW.id,
            CASE WHEN TG_OP = 'UPDATE' THEN OLD.status END,
            NEW.status,
            current_platform_user_id(),
            nullif(current_setting('qopt.status_reason', true), ''));
    RETURN NULL;
END $$;
CREATE TRIGGER recommendation_status_history_ins AFTER INSERT ON recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_recommendation_status_history();
CREATE TRIGGER recommendation_status_history_upd AFTER UPDATE OF status ON recommendation
    FOR EACH ROW WHEN (OLD.status IS DISTINCT FROM NEW.status) EXECUTE FUNCTION trg_recommendation_status_history();

-- ---------------------------------------------------------------------------------------------
-- 5. Storing a verdict finishes the verification and marks an unverified recommendation as VERIFIED,
--    in the same transaction.
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION trg_verdict_completes_verification() RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    rec_id bigint;
BEGIN
    UPDATE verification_run
       SET status = 'DONE', finished_at = coalesce(finished_at, greatest(now(), started_at))
     WHERE id = NEW.verification_run_id
       AND status = 'RUNNING'
    RETURNING recommendation_id INTO rec_id;
    IF rec_id IS NULL THEN
        RAISE EXCEPTION 'verification %: a verdict can only be stored for a RUNNING verification', NEW.verification_run_id
            USING ERRCODE = 'check_violation';
    END IF;
    UPDATE recommendation SET status = 'VERIFIED' WHERE id = rec_id AND status = 'UNVERIFIED';
    RETURN NULL;
END $$;
CREATE TRIGGER verification_verdict_complete AFTER INSERT ON verification_verdict
    FOR EACH ROW EXECUTE FUNCTION trg_verdict_completes_verification();

-- Raw measurements can only be added while the verification is running (evidence cannot be changed later).
CREATE FUNCTION trg_measurement_requires_running() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM verification_run WHERE id = NEW.verification_run_id AND status = 'RUNNING') THEN
        RAISE EXCEPTION 'verification %: measurements can only be added while it is RUNNING', NEW.verification_run_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER verification_measurement_running BEFORE INSERT ON verification_measurement
    FOR EACH ROW EXECUTE FUNCTION trg_measurement_requires_running();

-- ---------------------------------------------------------------------------------------------
-- 6. Procedure called at the end of an analysis run (in the same transaction as its results):
--    problems found by the run are OPEN, earlier problems of the project that the run did not find become
--    NOT_DETECTED (US2.1, US2.2: a problem keeps its id across runs); WONT_FIX stays (V47, ADR 0099).
-- ---------------------------------------------------------------------------------------------
CREATE PROCEDURE complete_analysis_run(p_run_id bigint)
    LANGUAGE plpgsql
AS $$
DECLARE
    v_project bigint;
    v_time    timestamptz;
BEGIN
    SELECT project_id, finished_at INTO v_project, v_time FROM analysis_run WHERE id = p_run_id;
    IF v_project IS NULL THEN
        RAISE EXCEPTION 'analysis run % does not exist', p_run_id USING ERRCODE = 'no_data_found';
    END IF;

    UPDATE problem p
       SET status = CASE WHEN p.status = 'WONT_FIX' THEN p.status ELSE 'OPEN' END,
           last_detected_at = greatest(p.last_detected_at, v_time)
     WHERE p.project_id = v_project
       AND EXISTS (SELECT 1 FROM problem_detection d WHERE d.problem_id = p.id AND d.analysis_run_id = p_run_id);

    UPDATE problem p
       SET status = 'NOT_DETECTED'
     WHERE p.project_id = v_project
       AND p.status = 'OPEN'
       AND NOT EXISTS (SELECT 1 FROM problem_detection d WHERE d.problem_id = p.id AND d.analysis_run_id = p_run_id);
END $$;

-- ---------------------------------------------------------------------------------------------
-- 7. Audit trigger: who changed which row of which table and which columns (names only).
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION trg_audit_row() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
AS $$
DECLARE
    new_row jsonb := CASE WHEN TG_OP <> 'DELETE' THEN to_jsonb(NEW) END;
    old_row jsonb := CASE WHEN TG_OP <> 'INSERT' THEN to_jsonb(OLD) END;
    pk      text;
    cols    text[];
BEGIN
    pk := CASE TG_TABLE_NAME
              WHEN 'user_role' THEN coalesce(new_row, old_row) ->> 'user_id' || '/' || (coalesce(new_row, old_row) ->> 'role_code')
              ELSE coalesce(new_row, old_row) ->> 'id'
          END;
    IF TG_OP = 'UPDATE' THEN
        SELECT array_agg(n.key ORDER BY n.key) INTO cols
          FROM jsonb_each(new_row) n
         WHERE n.value IS DISTINCT FROM old_row -> n.key AND n.key NOT IN ('updated_at', 'progress_step', 'progress_run');
        IF cols IS NULL THEN
            RETURN NULL;  -- nothing worth a row changed
        END IF;
    END IF;
    INSERT INTO audit_log (actor_user_id, action, table_name, row_pk, changed_columns)
    VALUES (current_platform_user_id(), TG_OP, TG_TABLE_NAME, pk, cols);
    RETURN NULL;
END $$;

CREATE TRIGGER user_account_audit AFTER INSERT OR UPDATE OR DELETE ON user_account
    FOR EACH ROW EXECUTE FUNCTION trg_audit_row();
CREATE TRIGGER user_role_audit AFTER INSERT OR UPDATE OR DELETE ON user_role
    FOR EACH ROW EXECUTE FUNCTION trg_audit_row();
CREATE TRIGGER project_audit AFTER INSERT OR UPDATE OR DELETE ON project
    FOR EACH ROW EXECUTE FUNCTION trg_audit_row();
CREATE TRIGGER database_snapshot_audit AFTER INSERT OR UPDATE OR DELETE ON database_snapshot
    FOR EACH ROW EXECUTE FUNCTION trg_audit_row();
CREATE TRIGGER recommendation_audit AFTER UPDATE OR DELETE ON recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_audit_row();
CREATE TRIGGER verification_run_audit AFTER INSERT OR UPDATE OR DELETE ON verification_run
    FOR EACH ROW EXECUTE FUNCTION trg_audit_row();

-- ---------------------------------------------------------------------------------------------
-- 8. Masking functions for personal data (used by the masked views in 04_views.sql)
-- ---------------------------------------------------------------------------------------------
-- 'anna.petrova@example.org' -> 'a***@example.org'
CREATE FUNCTION mask_email(p_email text) RETURNS text
    LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
AS $$ SELECT left(p_email, 1) || '***@' || split_part(p_email, '@', 2) $$;

-- 'Anna Petrova' -> 'A. P.'
CREATE FUNCTION mask_full_name(p_name text) RETURNS text
    LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
AS $$ SELECT string_agg(left(w, 1) || '.', ' ') FROM regexp_split_to_table(btrim(p_name), '\s+') AS w $$;

-- ---------------------------------------------------------------------------------------------
-- 9. Refresh of the daily endpoint statistics (scheduled job of qopt-worker). The view is created WITH NO DATA, so the
--    first refresh is a plain one; later refreshes are CONCURRENTLY and do not block readers.
-- ---------------------------------------------------------------------------------------------
CREATE FUNCTION refresh_endpoint_daily_stats() RETURNS void
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
AS $$
BEGIN
    IF (SELECT c.relispopulated FROM pg_class c WHERE c.oid = 'public.mv_endpoint_daily_stats'::regclass) THEN
        REFRESH MATERIALIZED VIEW CONCURRENTLY mv_endpoint_daily_stats;
    ELSE
        REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats;
    END IF;
END $$;
COMMENT ON FUNCTION refresh_endpoint_daily_stats() IS 'Refreshes mv_endpoint_daily_stats as its owner; executable by svc_worker only';

-- Detail type of the batch writes proposal (V30, ADR 0066)
CREATE TRIGGER batch_write_recommendation_kind BEFORE INSERT OR UPDATE ON batch_write_recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('BATCH_WRITE');

-- Request times per endpoint (V34, ADR 0076)
CREATE FUNCTION duration_bucket(p_duration_ns bigint) RETURNS smallint
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
AS $$ SELECT CASE WHEN p_duration_ns IS NULL THEN -1
                  ELSE floor(8 * ln(greatest(p_duration_ns, 1000) / 1000.0::float8) / ln(2.0::float8)) END::smallint $$;
COMMENT ON FUNCTION duration_bucket(bigint) IS
    'Bucket of a request time: 8 per doubling from 1 microsecond on, -1 for NULL (ADR 0076)';

CREATE FUNCTION rebuild_endpoint_hourly(p_project_id bigint) RETURNS void
    LANGUAGE sql SET search_path = public, pg_temp
AS $$
    DELETE FROM endpoint_hourly WHERE project_id = p_project_id;
    INSERT INTO endpoint_hourly (project_id, hour, endpoint_id, source, duration_bucket, requests, duration_ns,
                                 database_ns, statement_count, min_duration_ns, max_duration_ns, outcomes, failed,
                                 retried, waits, waited_ns)
    SELECT project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source, duration_bucket(duration_ns),
           count(*), coalesce(sum(duration_ns), 0), sum(database_ns), sum(statement_count), min(duration_ns),
           max(duration_ns), count(failed), count(*) FILTER (WHERE failed), count(*) FILTER (WHERE attempt > 1),
           count(waited_ns), coalesce(sum(waited_ns), 0)
      FROM request_event
     WHERE project_id = p_project_id
     GROUP BY project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source, duration_bucket(duration_ns);
$$;
COMMENT ON FUNCTION rebuild_endpoint_hourly(bigint) IS
    'Computes endpoint_hourly of a project again from request_event; for migrations and scripts of the owner only';

CREATE FUNCTION rebuild_query_hourly(p_project_id bigint) RETURNS void
    LANGUAGE sql SET search_path = public, pg_temp
AS $$
    DELETE FROM query_hourly WHERE project_id = p_project_id;
    INSERT INTO query_hourly (project_id, hour, fingerprint_id, endpoint_id, code_location_id, source, duration_bucket,
                              executions, failed, duration_ns, min_duration_ns, max_duration_ns, rows_read, rows_counted)
    SELECT s.project_id, date_trunc('hour', s.started_at, 'UTC') AS hour, t.fingerprint_id, s.endpoint_id,
           s.code_location_id, coalesce(r.source, b.source), duration_bucket(s.duration_ns) AS bucket, count(*),
           count(*) FILTER (WHERE NOT s.success), sum(s.duration_ns), min(s.duration_ns), max(s.duration_ns),
           coalesce(sum(s.rows_read), 0), count(s.rows_read)
      FROM statement_event s
      JOIN statement_text t ON t.id = s.statement_text_id
      JOIN ingest_batch b ON b.id = s.batch_id
      LEFT JOIN request_event r ON r.project_id = s.project_id AND r.request_id = s.request_id
     WHERE s.project_id = p_project_id
     GROUP BY s.project_id, hour, t.fingerprint_id, s.endpoint_id, s.code_location_id,
              coalesce(r.source, b.source), bucket;
$$;
COMMENT ON FUNCTION rebuild_query_hourly(bigint) IS
    'Computes query_hourly of a project again from statement_event; for migrations and scripts of the owner only';

-- audit of the mark "Won't fix" (V47, ADR 0099)
-- only the mark: the status changes of an analysis run are no decision of a person
CREATE TRIGGER problem_wont_fix_audit AFTER UPDATE ON problem
    FOR EACH ROW WHEN (OLD.wont_fix_at IS DISTINCT FROM NEW.wont_fix_at
                       OR OLD.wont_fix_reason IS DISTINCT FROM NEW.wont_fix_reason)
    EXECUTE FUNCTION trg_audit_row();
