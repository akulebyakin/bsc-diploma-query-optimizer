-- ADR 0050 (docs/checks/README.md): the checks of the catalog store their evidence as named facts instead of one
-- evidence table per check. A fact belongs to one detection (problem and analysis run), like n_plus_one_evidence and
-- full_scan_evidence; N+1 and full scan keep their tables. The problem types of batch 1 are added by the repeatable
-- migration R__reference_data.sql, which Flyway runs after this one.
-- Security checklist (docs/database/security.md section 3):
--   1. Evidence: svc_worker SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data or secrets: values are counts, table, index and column names, shortened SQL with
--      placeholders and fixed advice text; bind values are never collected (US1.4). app_read reads it.
--   3. No function.
--   4. svc_worker writes it, svc_api reads it; svc_ingest nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE problem_fact (
    problem_id      bigint       NOT NULL,
    analysis_run_id bigint       NOT NULL,
    position        smallint     NOT NULL CHECK (position >= 1),
    name            varchar(40)  NOT NULL CHECK (name ~ '^[a-z][a-z0-9_]*$'),
    label           varchar(100) NOT NULL CHECK (btrim(label) <> ''),
    value           text         NOT NULL,
    unit            varchar(20)  CHECK (btrim(unit) <> ''),
    PRIMARY KEY (problem_id, analysis_run_id, position),
    UNIQUE (problem_id, analysis_run_id, name),
    FOREIGN KEY (problem_id, analysis_run_id) REFERENCES problem_detection (problem_id, analysis_run_id)
        ON DELETE CASCADE
);
COMMENT ON TABLE problem_fact IS
    'Evidence of a detection by a check of the catalog (ADR 0050): named facts in display order; append-only';
COMMENT ON COLUMN problem_fact.name IS 'Stable key of the fact, e.g. repeats_max';
COMMENT ON COLUMN problem_fact.label IS 'English label shown in the interface';
COMMENT ON COLUMN problem_fact.value IS 'Value formatted by the worker';

GRANT SELECT, INSERT ON problem_fact TO svc_worker;
GRANT SELECT ON problem_fact TO svc_api;
