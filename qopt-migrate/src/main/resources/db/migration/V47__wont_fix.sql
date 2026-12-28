-- ADR 0099: "Won't fix" on one problem: a tech lead's decision with a reason, kept across analysis runs.
-- Security checklist (docs/database/security.md section 3):
--   1. Not evidence: svc_api sets and clears the mark; audit_log keeps who did it and when.
--   2. The reason is text of the team, as in recommendation_status_history; app_read keeps its default SELECT.
--   3. complete_analysis_run is replaced with the same signature and keeps its EXECUTE rights.
--   4. svc_api updates only the status and the mark; svc_worker keeps its rights of V14.
--   5./6. DatabasePrivilegesIT has the table already; docs/database/sql and the data dictionary change with this
--         migration. The status WONT_FIX itself comes with R__reference_data.sql.

ALTER TABLE problem
    ADD COLUMN wont_fix_reason     varchar(500),
    ADD COLUMN wont_fix_at         timestamptz,
    ADD COLUMN wont_fix_by_user_id bigint REFERENCES user_account (id) ON DELETE SET NULL,
    ADD CONSTRAINT problem_wont_fix_ck CHECK (
        CASE WHEN status = 'WONT_FIX' THEN wont_fix_at IS NOT NULL AND wont_fix_reason IS NOT NULL
             ELSE wont_fix_at IS NULL AND wont_fix_reason IS NULL AND wont_fix_by_user_id IS NULL END);
COMMENT ON COLUMN problem.wont_fix_reason IS 'Why the team will not fix it (ADR 0099); set only with status WONT_FIX';
COMMENT ON COLUMN problem.wont_fix_at IS 'When it was marked WONT_FIX';
COMMENT ON COLUMN problem.wont_fix_by_user_id IS 'Who marked it; NULL after the user was deleted';

CREATE OR REPLACE PROCEDURE complete_analysis_run(p_run_id bigint)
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

-- only the mark: the status changes of an analysis run are no decision of a person
CREATE TRIGGER problem_wont_fix_audit AFTER UPDATE ON problem
    FOR EACH ROW WHEN (OLD.wont_fix_at IS DISTINCT FROM NEW.wont_fix_at
                       OR OLD.wont_fix_reason IS DISTINCT FROM NEW.wont_fix_reason)
    EXECUTE FUNCTION trg_audit_row();

GRANT UPDATE (status, wont_fix_reason, wont_fix_at, wont_fix_by_user_id) ON problem TO svc_api;
