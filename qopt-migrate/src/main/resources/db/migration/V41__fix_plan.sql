-- ADR 0091: the fix plan of a project, shared by its members: fixes chosen for the next change of the code, the
-- load of their endpoint before the change, and when the code was changed.
-- Security checklist (docs/database/security.md section 3):
--   1. Not evidence: svc_api adds and removes rows and updates only the code change (time and user).
--   2. No personal data: account ids and counts only, so app_read keeps its default SELECT.
--   3. No function.
--   4. svc_api only; svc_ingest and svc_worker nothing. svc_api also reads when an application started
--      (project_id and received_at of mapping_report, not the report).
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE fix_plan_item (
    id                      bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id              bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    problem_id              bigint      NOT NULL REFERENCES problem (id) ON DELETE CASCADE,
    recommendation_id       bigint      UNIQUE REFERENCES recommendation (id) ON DELETE CASCADE,
    added_at                timestamptz NOT NULL DEFAULT now(),
    added_by_user_id        bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    before_requests         bigint      NOT NULL DEFAULT 0 CHECK (before_requests >= 0),
    before_statements       bigint      NOT NULL DEFAULT 0 CHECK (before_statements >= 0),
    before_executions       bigint      NOT NULL DEFAULT 0 CHECK (before_executions BETWEEN 0 AND before_statements),
    before_duration_ns      bigint      NOT NULL DEFAULT 0 CHECK (before_duration_ns >= 0),
    code_changed_at         timestamptz,
    code_changed_by_user_id bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    CONSTRAINT fix_plan_item_code_changed_ck CHECK (code_changed_at IS NOT NULL OR code_changed_by_user_id IS NULL)
);
CREATE UNIQUE INDEX fix_plan_item_advice_uq ON fix_plan_item (problem_id) WHERE recommendation_id IS NULL;
CREATE INDEX fix_plan_item_problem_idx ON fix_plan_item (problem_id);
CREATE INDEX fix_plan_item_project_idx ON fix_plan_item (project_id, added_at);
COMMENT ON TABLE fix_plan_item IS
    'Fixes chosen for the next change of the code, one plan per project (ADR 0091)';
COMMENT ON COLUMN fix_plan_item.problem_id IS 'Problem it fixes; the primary problem of the suggestion if it has one';
COMMENT ON COLUMN fix_plan_item.recommendation_id IS 'Suggestion; NULL when the problem has only advice, so no test';
COMMENT ON COLUMN fix_plan_item.before_requests IS
    'Requests of the problem''s endpoint in the 24 hours of traffic before the fix was added';
COMMENT ON COLUMN fix_plan_item.before_statements IS 'All statements of these requests; a batch counts once';
COMMENT ON COLUMN fix_plan_item.before_executions IS 'Executions of the problem''s statement in these requests';
COMMENT ON COLUMN fix_plan_item.before_duration_ns IS 'Database time of the problem''s statement in these requests';
COMMENT ON COLUMN fix_plan_item.code_changed_at IS 'When a person or an agent said that the code was changed';

GRANT SELECT, INSERT, DELETE ON fix_plan_item TO svc_api;
GRANT UPDATE (code_changed_at, code_changed_by_user_id) ON fix_plan_item TO svc_api;
GRANT SELECT (project_id, received_at) ON mapping_report TO svc_api;
