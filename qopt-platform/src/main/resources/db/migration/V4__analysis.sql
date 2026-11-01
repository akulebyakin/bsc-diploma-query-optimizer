-- PLAN.md Phase 2a steps 7 and 8: fingerprints, analysis runs, detected problems (US2.1, US2.2) and
-- recommendations (US3.1, US3.2). Problems and recommendations keep their id across runs (upsert by key), so that
-- verification results (wave 3) keep their reference.

-- SHA-256 (hex) of the fingerprint text (Fingerprints.normalize); computed at ingest, back-filled for older rows
ALTER TABLE statement_event ADD COLUMN fingerprint char(64);
CREATE INDEX statement_event_project_fingerprint_idx ON statement_event (project_id, fingerprint);

CREATE TABLE analysis_run (
    id                      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id              bigint       NOT NULL REFERENCES project (id),
    started_at              timestamptz  NOT NULL,
    finished_at             timestamptz  NOT NULL,
    statements              bigint       NOT NULL,
    requests                bigint       NOT NULL,
    n_plus_one_threshold    integer      NOT NULL,
    full_scan_row_threshold bigint       NOT NULL,
    -- US2.2 runs only against a configured analysis database (a copy restored from a snapshot, ADR 0005);
    -- PARTIAL = stopped at the time or fingerprint limit
    full_scan_status        varchar(20)  NOT NULL CHECK (full_scan_status IN ('DONE', 'PARTIAL', 'SKIPPED')),
    full_scan_note          text,
    plans_explained         integer      NOT NULL,
    plans_failed            integer      NOT NULL
);

CREATE INDEX analysis_run_project_idx ON analysis_run (project_id, id);

CREATE TABLE problem (
    id                     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id             bigint           NOT NULL REFERENCES project (id),
    -- SHA-256 of type, fingerprint, endpoint and scanned table: the identity of a problem across runs
    problem_key            char(64)         NOT NULL,
    -- last run that detected the problem
    analysis_run_id        bigint           NOT NULL REFERENCES analysis_run (id),
    type                   varchar(20)      NOT NULL CHECK (type IN ('N_PLUS_ONE', 'FULL_SCAN')),
    -- NOT_DETECTED = not found by the latest run; it returns to OPEN when detected again
    status                 varchar(20)      NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'NOT_DETECTED')),
    endpoint               varchar(500),
    fingerprint            char(64)         NOT NULL,
    statement_sql          text             NOT NULL,
    calls                  bigint           NOT NULL,
    total_duration_ns      bigint           NOT NULL,
    share_of_endpoint_time double precision NOT NULL,
    location_class         varchar(500),
    location_method        varchar(200),
    location_line          integer,
    -- N_PLUS_ONE
    parent_sql             text,
    repeat_max             integer,
    repeat_median          double precision,
    affected_requests      integer,
    -- FULL_SCAN
    table_schema           text,
    table_name             text,
    table_rows             double precision,
    plan_rows              double precision,
    scan_filter            text,
    CONSTRAINT problem_key_uq UNIQUE (project_id, problem_key),
    CONSTRAINT problem_id_project_uq UNIQUE (id, project_id)
);

CREATE INDEX problem_project_idx ON problem (project_id, endpoint);
CREATE INDEX problem_run_idx ON problem (analysis_run_id);

CREATE TABLE recommendation (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         bigint      NOT NULL,
    problem_id         bigint      NOT NULL,
    -- SHA-256 of the problem key, kind and index DDL: the identity of a recommendation across runs
    recommendation_key char(64)    NOT NULL,
    kind               varchar(20) NOT NULL CHECK (kind IN ('CREATE_INDEX', 'N_PLUS_ONE_FIX')),
    -- kept across runs; verification (wave 3) adds further values
    status             varchar(20) NOT NULL DEFAULT 'UNVERIFIED' CHECK (status IN ('UNVERIFIED')),
    summary            text        NOT NULL,
    -- CREATE_INDEX: the index to verify; N_PLUS_ONE_FIX: a supporting index on the foreign key if none exists
    index_ddl          text,
    -- what a later verification replays (ADR 0005)
    before_sql         text        NOT NULL,
    after_sql_template text,
    -- why no after-variant was generated (e.g. LIMIT in the child statement)
    after_sql_note     text,
    parent_sql         text,
    child_table        text,
    fk_column          text,
    parent_table       text,
    association        text,
    batch_size         integer,
    orm_changes        jsonb,
    CONSTRAINT recommendation_key_uq UNIQUE (project_id, recommendation_key),
    -- the recommendation belongs to the same project as its problem
    CONSTRAINT recommendation_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE
);

CREATE INDEX recommendation_problem_idx ON recommendation (problem_id);
