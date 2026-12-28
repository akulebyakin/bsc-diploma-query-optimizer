-- ADR 0107: one path from a problem to its fix. A fix that works live keeps its result, so that the tab "Fixed" does
-- not depend on the traffic of the last day; the address of the application makes links for the live check.
-- Security checklist (docs/database/security.md section 3): no new object; svc_api, which already writes the change of
-- the code, also writes the result and takes it back. Counts and durations only. The address is a URL of the team's
-- application: app_read and the other services do not get it (they have column lists on project).

ALTER TABLE fix_plan_item
    ADD COLUMN fixed_at              timestamptz,
    ADD COLUMN after_requests        bigint,
    ADD COLUMN after_statements      bigint,
    ADD COLUMN after_executions      bigint,
    ADD COLUMN after_duration_ns     bigint,
    ADD COLUMN after_held_median_ns  bigint,
    ADD COLUMN after_held_max_ns     bigint,
    ADD CONSTRAINT fix_plan_item_fixed_ck CHECK (
        CASE WHEN fixed_at IS NULL
             THEN num_nonnulls(after_requests, after_statements, after_executions, after_duration_ns,
                               after_held_median_ns, after_held_max_ns) = 0
             ELSE code_changed_at IS NOT NULL
                  AND num_nulls(after_requests, after_statements, after_executions, after_duration_ns) = 0
                  AND num_nonnulls(after_held_median_ns, after_held_max_ns) IN (0, 2) END);
COMMENT ON COLUMN fix_plan_item.fixed_at IS 'When the fix was first seen to work live (ADR 0107)';
COMMENT ON COLUMN fix_plan_item.after_requests IS
    'Requests of the endpoint since the change of the code, counted at fixed_at; 0 when no request can show the fix';
COMMENT ON COLUMN fix_plan_item.after_statements IS 'All statements of these requests';
COMMENT ON COLUMN fix_plan_item.after_executions IS 'Executions of the problem''s statement in these requests';
COMMENT ON COLUMN fix_plan_item.after_duration_ns IS 'Database time of the problem''s statement in these requests';
COMMENT ON COLUMN fix_plan_item.after_held_median_ns IS
    'Only for a held connection: median time these requests kept a connection';
COMMENT ON COLUMN fix_plan_item.after_held_max_ns IS 'Longest time one of these requests kept a connection';

ALTER TABLE project
    ADD COLUMN application_url varchar(300) CHECK (application_url ~ '^https?://[^[:space:]]+$');
COMMENT ON COLUMN project.application_url IS
    'Where the application runs, without a slash at the end; for links of the live check (ADR 0107)';

GRANT UPDATE (fixed_at, after_requests, after_statements, after_executions, after_duration_ns, after_held_median_ns,
              after_held_max_ns) ON fix_plan_item TO svc_api;
