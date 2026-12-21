-- ADR 0065: every analysis measures each problem of the project in the trace of its window: requests of the
-- problem's endpoint, executions of its statement and the largest JDBC batch. The first run that found the problem and
-- a later run compare "before" and "after" the fix (method T of docs/checks/README.md section 2a).
-- Security checklist (docs/database/security.md section 3):
--   1. Append-only evidence: svc_worker SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data or secrets: counts only.
--   3. No function.
--   4. svc_worker writes it, svc_api reads it; svc_ingest nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE problem_trace_measure (
    problem_id          bigint  NOT NULL REFERENCES problem (id) ON DELETE CASCADE,
    analysis_run_id     bigint  NOT NULL REFERENCES analysis_run (id) ON DELETE CASCADE,
    requests            bigint  NOT NULL CHECK (requests > 0),
    executions          bigint  NOT NULL CHECK (executions >= 0),
    endpoint_statements bigint  NOT NULL CHECK (endpoint_statements >= executions),
    max_batch_size      integer NOT NULL CHECK (max_batch_size >= 0),
    PRIMARY KEY (problem_id, analysis_run_id)
);
CREATE INDEX problem_trace_measure_run_idx ON problem_trace_measure (analysis_run_id);
COMMENT ON TABLE problem_trace_measure IS
    'Trace of a problem''s endpoint in one analysis window, for the before/after comparison of a fix (ADR 0065)';
COMMENT ON COLUMN problem_trace_measure.requests IS 'Requests of the endpoint in the window';
COMMENT ON COLUMN problem_trace_measure.executions IS
    'Executions of the problem''s statement on the endpoint; a batch counts once';
COMMENT ON COLUMN problem_trace_measure.max_batch_size IS 'Largest JDBC batch of the statement; 0 when it did not run';

GRANT SELECT, INSERT ON problem_trace_measure TO svc_worker;
GRANT SELECT ON problem_trace_measure TO svc_api;
