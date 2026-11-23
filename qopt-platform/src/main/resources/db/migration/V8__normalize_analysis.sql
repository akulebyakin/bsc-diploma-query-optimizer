-- Third normal form for analysis results (blocks 5 and 6 of docs/database/sql/02_schema.sql, GitHub issue #46).
-- Load measured in a run depends on the problem AND the run, so it moves to problem_detection (one row per problem
-- and run that found it); type-specific details move from nullable columns of problem and recommendation to
-- one-to-one detail tables. Problem and recommendation ids are kept: later verifications reference them.
-- All data moves are set-based; problem, recommendation and analysis_run are locked for the migration.

-- ------------------------------------------------------------------ analysis_run
-- snapshot_id: the copy used for execution plans; its foreign key to database_snapshot is added by V9
ALTER TABLE analysis_run ADD COLUMN snapshot_id bigint;
ALTER TABLE analysis_run ADD COLUMN started_by_user_id bigint REFERENCES user_account (id) ON DELETE SET NULL;
ALTER TABLE analysis_run DROP CONSTRAINT analysis_run_project_id_fkey;
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_project_id_fkey
    FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE;
ALTER TABLE analysis_run ALTER COLUMN plans_explained SET DEFAULT 0;
ALTER TABLE analysis_run ALTER COLUMN plans_failed SET DEFAULT 0;
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_statements_check CHECK (statements >= 0);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_requests_check CHECK (requests >= 0);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_n_plus_one_threshold_check CHECK (n_plus_one_threshold >= 2);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_full_scan_row_threshold_check CHECK (full_scan_row_threshold >= 1);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_plans_explained_check CHECK (plans_explained >= 0);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_plans_failed_check CHECK (plans_failed >= 0);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_check CHECK (finished_at >= started_at);
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_check1
    CHECK (full_scan_status <> 'SKIPPED' OR (plans_explained = 0 AND plans_failed = 0));
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_id_project_uq UNIQUE (id, project_id);
DROP INDEX analysis_run_project_idx;
CREATE INDEX analysis_run_project_started_idx ON analysis_run (project_id, started_at DESC);
CREATE INDEX analysis_run_snapshot_idx ON analysis_run (snapshot_id);

-- ------------------------------------------------------------------ detections and evidence
CREATE TABLE problem_detection (
    problem_id             bigint           NOT NULL,
    analysis_run_id        bigint           NOT NULL,
    project_id             bigint           NOT NULL,
    calls                  bigint           NOT NULL CHECK (calls >= 1),
    total_duration_ns      bigint           NOT NULL CHECK (total_duration_ns >= 0),
    share_of_endpoint_time double precision NOT NULL CHECK (share_of_endpoint_time BETWEEN 0 AND 1),
    PRIMARY KEY (problem_id, analysis_run_id),
    CONSTRAINT problem_detection_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE,
    CONSTRAINT problem_detection_run_fk FOREIGN KEY (analysis_run_id, project_id)
        REFERENCES analysis_run (id, project_id) ON DELETE CASCADE
);
CREATE INDEX problem_detection_run_idx ON problem_detection (analysis_run_id);
COMMENT ON TABLE problem_detection IS 'Many-to-many link between problems and the analysis runs that found them, with measured load';

CREATE TABLE n_plus_one_evidence (
    problem_id            bigint           NOT NULL,
    analysis_run_id       bigint           NOT NULL,
    parent_fingerprint_id bigint           REFERENCES query_fingerprint (id),  -- NULL = no parent statement found
    repeat_max            integer          NOT NULL CHECK (repeat_max >= 2),
    repeat_median         double precision NOT NULL CHECK (repeat_median >= 1),
    affected_requests     integer          NOT NULL CHECK (affected_requests >= 1),
    PRIMARY KEY (problem_id, analysis_run_id),
    FOREIGN KEY (problem_id, analysis_run_id) REFERENCES problem_detection (problem_id, analysis_run_id) ON DELETE CASCADE,
    CHECK (repeat_median <= repeat_max)
);
CREATE INDEX n_plus_one_evidence_parent_idx ON n_plus_one_evidence (parent_fingerprint_id);
COMMENT ON TABLE n_plus_one_evidence IS 'Details of an N+1 detection (one-to-one with problem_detection)';

CREATE TABLE full_scan_evidence (
    problem_id      bigint           NOT NULL,
    analysis_run_id bigint           NOT NULL,
    table_schema    varchar(63)      NOT NULL,
    table_name      varchar(63)      NOT NULL,
    table_rows      double precision NOT NULL CHECK (table_rows >= 0),  -- planner estimate
    plan_rows       double precision NOT NULL CHECK (plan_rows >= 0),
    scan_filter     text,
    PRIMARY KEY (problem_id, analysis_run_id),
    FOREIGN KEY (problem_id, analysis_run_id) REFERENCES problem_detection (problem_id, analysis_run_id) ON DELETE CASCADE
);
COMMENT ON TABLE full_scan_evidence IS 'Details of a full table scan detection (one-to-one with problem_detection)';

-- ------------------------------------------------------------------ problem: references instead of copies
ALTER TABLE problem ADD COLUMN fingerprint_id bigint;
ALTER TABLE problem ADD COLUMN endpoint_id bigint;
ALTER TABLE problem ADD COLUMN code_location_id bigint;
ALTER TABLE problem ADD COLUMN first_detected_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE problem ADD COLUMN last_detected_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE problem ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();

-- A problem's fingerprint always comes from stored statements, so it exists in query_fingerprint (V7). Fallback
-- for statements deleted by hand: the problem's sample SQL becomes the fingerprint text.
INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
SELECT DISTINCT ON (project_id, fingerprint) project_id, fingerprint, statement_sql FROM problem
ORDER BY project_id, fingerprint, id
ON CONFLICT (project_id, fingerprint) DO NOTHING;
UPDATE problem p SET fingerprint_id = f.id
FROM query_fingerprint f WHERE f.project_id = p.project_id AND f.fingerprint = p.fingerprint;
INSERT INTO endpoint (project_id, name)
SELECT DISTINCT project_id, endpoint FROM problem WHERE btrim(endpoint) <> ''
ON CONFLICT (project_id, name) DO NOTHING;
UPDATE problem p SET endpoint_id = e.id FROM endpoint e WHERE e.project_id = p.project_id AND e.name = p.endpoint;
INSERT INTO code_location (project_id, class_name, method_name, line_number)
SELECT DISTINCT project_id, location_class, location_method, coalesce(location_line, -1) FROM problem
WHERE btrim(location_class) <> '' AND btrim(location_method) <> ''
ON CONFLICT (project_id, class_name, method_name, line_number) DO NOTHING;
UPDATE problem p SET code_location_id = l.id
FROM code_location l
WHERE l.project_id = p.project_id AND l.class_name = p.location_class AND l.method_name = p.location_method
  AND l.line_number = coalesce(p.location_line, -1);
-- V4 kept only the last run that found a problem: that run becomes its (first and last) detection
UPDATE problem p SET first_detected_at = r.finished_at, last_detected_at = r.finished_at, updated_at = r.finished_at
FROM analysis_run r WHERE r.id = p.analysis_run_id;

INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns, share_of_endpoint_time)
SELECT id, analysis_run_id, project_id, calls, total_duration_ns, share_of_endpoint_time FROM problem;
-- Details only where V4 stored them (the analysis always did; rows written by hand may lack them).
-- The parent statement's fingerprint: parent_sql was the normalized text of a stored statement.
INSERT INTO n_plus_one_evidence (problem_id, analysis_run_id, parent_fingerprint_id, repeat_max, repeat_median,
                                 affected_requests)
SELECT p.id, p.analysis_run_id, t.fingerprint_id, p.repeat_max, p.repeat_median, p.affected_requests
FROM problem p
LEFT JOIN statement_text t ON t.project_id = p.project_id AND t.normalized_sql = p.parent_sql
WHERE p.type = 'N_PLUS_ONE' AND p.repeat_max IS NOT NULL AND p.repeat_median IS NOT NULL
  AND p.affected_requests IS NOT NULL;
INSERT INTO full_scan_evidence (problem_id, analysis_run_id, table_schema, table_name, table_rows, plan_rows, scan_filter)
SELECT id, analysis_run_id, table_schema, table_name, table_rows, plan_rows, scan_filter FROM problem
WHERE type = 'FULL_SCAN' AND table_schema IS NOT NULL AND table_name IS NOT NULL AND table_rows IS NOT NULL
  AND plan_rows IS NOT NULL;

-- ------------------------------------------------------------------ recommendation subtypes
CREATE TABLE index_recommendation (
    recommendation_id bigint      PRIMARY KEY REFERENCES recommendation (id) ON DELETE CASCADE,
    table_schema      varchar(63) NOT NULL,
    table_name        varchar(63) NOT NULL,
    index_ddl         text        NOT NULL CHECK (index_ddl ~* '^CREATE (UNIQUE )?INDEX ')
);
COMMENT ON TABLE index_recommendation IS 'CREATE INDEX proposal (US3.1); one-to-one with recommendation';

CREATE TABLE orm_fix_recommendation (
    recommendation_id    bigint      PRIMARY KEY REFERENCES recommendation (id) ON DELETE CASCADE,
    association          varchar(300),  -- entity association, e.g. Pet.visits; NULL if not resolved
    parent_table         varchar(63),   -- NULL = parent table not resolved (no catalog foreign key, no parent statement)
    child_table          varchar(63) NOT NULL,
    fk_column            varchar(63) NOT NULL,
    batch_size           integer     CHECK (batch_size >= 2),
    after_sql_template   text,          -- SQL the proposed ORM change would emit (ADR 0005)
    after_sql_note       text,          -- why no after-variant was generated
    supporting_index_ddl text        CHECK (supporting_index_ddl ~* '^CREATE (UNIQUE )?INDEX '),
    -- list of proposed ORM changes; JSON array of objects {"type", "target", "snippet"} (structure in data dictionary)
    orm_changes          jsonb       NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(orm_changes) = 'array'),
    CHECK (after_sql_template IS NOT NULL OR after_sql_note IS NOT NULL)
);
COMMENT ON TABLE orm_fix_recommendation IS 'Fix for an N+1 problem (US3.2); one-to-one with recommendation';

CREATE TABLE rewrite_recommendation (
    recommendation_id bigint PRIMARY KEY REFERENCES recommendation (id) ON DELETE CASCADE,
    rewritten_sql     text   NOT NULL CHECK (btrim(rewritten_sql) <> ''),
    explanation       text
);
COMMENT ON TABLE rewrite_recommendation IS 'Query rewrite proposal (US3.3, US3.4); one-to-one with recommendation';

INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
SELECT c.id, p.table_schema, p.table_name, c.index_ddl
FROM recommendation c JOIN problem p ON p.id = c.problem_id
WHERE c.kind = 'CREATE_INDEX';
INSERT INTO orm_fix_recommendation (recommendation_id, association, parent_table, child_table, fk_column, batch_size,
                                    after_sql_template, after_sql_note, supporting_index_ddl, orm_changes)
SELECT id, association, parent_table, child_table, fk_column, batch_size, after_sql_template, after_sql_note,
       index_ddl, coalesce(orm_changes, '[]')
FROM recommendation WHERE kind = 'N_PLUS_ONE_FIX';

-- ------------------------------------------------------------------ contract
ALTER TABLE problem ALTER COLUMN fingerprint_id SET NOT NULL;
ALTER TABLE problem DROP COLUMN analysis_run_id;   -- with problem_run_idx and its foreign key
ALTER TABLE problem DROP COLUMN endpoint;          -- with problem_project_idx
ALTER TABLE problem DROP COLUMN fingerprint;
ALTER TABLE problem DROP COLUMN statement_sql;     -- now query_fingerprint.fingerprint_sql
ALTER TABLE problem DROP COLUMN calls;
ALTER TABLE problem DROP COLUMN total_duration_ns;
ALTER TABLE problem DROP COLUMN share_of_endpoint_time;
ALTER TABLE problem DROP COLUMN location_class;
ALTER TABLE problem DROP COLUMN location_method;
ALTER TABLE problem DROP COLUMN location_line;
ALTER TABLE problem DROP COLUMN parent_sql;
ALTER TABLE problem DROP COLUMN repeat_max;
ALTER TABLE problem DROP COLUMN repeat_median;
ALTER TABLE problem DROP COLUMN affected_requests;
ALTER TABLE problem DROP COLUMN table_schema;
ALTER TABLE problem DROP COLUMN table_name;
ALTER TABLE problem DROP COLUMN table_rows;
ALTER TABLE problem DROP COLUMN plan_rows;
ALTER TABLE problem DROP COLUMN scan_filter;
ALTER TABLE problem DROP CONSTRAINT problem_project_id_fkey;
ALTER TABLE problem ADD CONSTRAINT problem_project_id_fkey
    FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE;
ALTER TABLE problem ADD CONSTRAINT problem_problem_key_check CHECK (problem_key ~ '^[0-9a-f]{64}$');
ALTER TABLE problem ADD CONSTRAINT problem_fingerprint_fk FOREIGN KEY (fingerprint_id, project_id)
    REFERENCES query_fingerprint (id, project_id);
ALTER TABLE problem ADD CONSTRAINT problem_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
    REFERENCES endpoint (id, project_id);
ALTER TABLE problem ADD CONSTRAINT problem_location_fk FOREIGN KEY (code_location_id, project_id)
    REFERENCES code_location (id, project_id);
ALTER TABLE problem ADD CONSTRAINT problem_check CHECK (last_detected_at >= first_detected_at);
CREATE INDEX problem_open_endpoint_idx ON problem (project_id, endpoint_id) WHERE status = 'OPEN';
CREATE INDEX problem_fingerprint_idx ON problem (fingerprint_id);
CREATE INDEX problem_location_idx ON problem (code_location_id);
CREATE INDEX problem_endpoint_idx ON problem (endpoint_id);
COMMENT ON TABLE problem IS 'A detected inefficiency, stable across analysis runs';

ALTER TABLE recommendation ADD COLUMN origin varchar(20) NOT NULL DEFAULT 'DETECTOR';
ALTER TABLE recommendation ADD CONSTRAINT recommendation_origin_check CHECK (origin IN ('DETECTOR', 'ASSISTANT'));
ALTER TABLE recommendation ADD COLUMN created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE recommendation ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE recommendation DROP COLUMN index_ddl;
ALTER TABLE recommendation DROP COLUMN after_sql_template;
ALTER TABLE recommendation DROP COLUMN after_sql_note;
ALTER TABLE recommendation DROP COLUMN parent_sql;  -- from n_plus_one_evidence.parent_fingerprint_id
ALTER TABLE recommendation DROP COLUMN child_table;
ALTER TABLE recommendation DROP COLUMN fk_column;
ALTER TABLE recommendation DROP COLUMN parent_table;
ALTER TABLE recommendation DROP COLUMN association;
ALTER TABLE recommendation DROP COLUMN batch_size;
ALTER TABLE recommendation DROP COLUMN orm_changes;
ALTER TABLE recommendation ADD CONSTRAINT recommendation_recommendation_key_check
    CHECK (recommendation_key ~ '^[0-9a-f]{64}$');
ALTER TABLE recommendation ADD CONSTRAINT recommendation_summary_check CHECK (btrim(summary) <> '');
ALTER TABLE recommendation ADD CONSTRAINT recommendation_check CHECK (updated_at >= created_at);
ALTER TABLE recommendation ADD CONSTRAINT recommendation_id_project_uq UNIQUE (id, project_id);
CREATE INDEX recommendation_project_status_idx ON recommendation (project_id, status);
