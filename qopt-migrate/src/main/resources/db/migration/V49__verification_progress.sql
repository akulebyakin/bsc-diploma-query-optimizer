-- ADR 0103: how far a running verification has come, for the progress page (SCR-08).
-- Security checklist (docs/database/security.md section 3):
--   1. Not evidence: the worker overwrites both columns while the job runs.
--   2. No personal data; app_read keeps its default SELECT.
--   3. trg_audit_row is replaced with the same signature and rights; it ignores the two columns, so audit_log does not
--      get a row per second of a run.
--   4. svc_worker updates the columns, svc_api reads them.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

ALTER TABLE verification_run
    ADD COLUMN progress_step integer,
    ADD COLUMN progress_run  integer,
    ADD CONSTRAINT verification_run_progress_ck CHECK (
        (progress_step IS NULL OR progress_step BETWEEN 2 AND 4)
        AND (progress_run IS NULL OR (progress_run >= 1 AND progress_step IS NOT DISTINCT FROM 3)));
COMMENT ON COLUMN verification_run.progress_step IS
    'Last step of SCR-08 the worker reported, 2 to 4; NULL while the copy is restored and for jobs before ADR 0103';
COMMENT ON COLUMN verification_run.progress_run IS
    'Measured run of step 3, counted over both variants; NULL in other steps';

CREATE OR REPLACE FUNCTION trg_audit_row() RETURNS trigger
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

GRANT UPDATE (progress_step, progress_run) ON verification_run TO svc_worker;
