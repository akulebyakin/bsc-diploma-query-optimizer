-- PLAN.md Phase 2a steps 7 and 8: fingerprints, analysis runs, detected problems (US2.1, US2.2) and
-- recommendations (US3.1, US3.2). Problems and recommendations are recomputed by each analysis run.

-- SHA-256 (hex) of the fingerprint text (Fingerprints.normalize); filled by the analysis for rows that have none
ALTER TABLE statement_event ADD COLUMN fingerprint char(64);
CREATE INDEX statement_event_project_fingerprint_idx ON statement_event (project_id, fingerprint);

CREATE TABLE analysis_run (
    id                     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id             bigint       NOT NULL REFERENCES project (id),
    started_at             timestamptz  NOT NULL,
    finished_at            timestamptz  NOT NULL,
    statements             bigint       NOT NULL,
    requests               bigint       NOT NULL,
    n_plus_one_threshold   integer      NOT NULL,
    full_scan_row_threshold bigint      NOT NULL,
    -- US2.2 runs only against a configured analysis database (a copy restored from a snapshot, ADR 0005)
    full_scan_status       varchar(20)  NOT NULL CHECK (full_scan_status IN ('DONE', 'SKIPPED')),
    full_scan_note         text,
    plans_explained        integer      NOT NULL,
    plans_failed           integer      NOT NULL
);

CREATE INDEX analysis_run_project_idx ON analysis_run (project_id, id);

CREATE TABLE problem (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id           bigint           NOT NULL REFERENCES project (id),
    analysis_run_id      bigint           NOT NULL REFERENCES analysis_run (id),
    type                 varchar(20)      NOT NULL CHECK (type IN ('N_PLUS_ONE', 'FULL_SCAN')),
    status               varchar(20)      NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN')),
    endpoint             varchar(500),
    fingerprint          char(64)         NOT NULL,
    statement_sql        text             NOT NULL,
    calls                bigint           NOT NULL,
    total_duration_ns    bigint           NOT NULL,
    share_of_endpoint_time double precision NOT NULL,
    location_class       varchar(500),
    location_method      varchar(200),
    location_line        integer,
    -- N_PLUS_ONE
    parent_sql           text,
    repeat_max           integer,
    repeat_median        double precision,
    affected_requests    integer,
    -- FULL_SCAN
    table_schema         text,
    table_name           text,
    table_rows           double precision,
    plan_rows            double precision,
    scan_filter          text
);

CREATE INDEX problem_project_idx ON problem (project_id, endpoint);

CREATE TABLE recommendation (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         bigint      NOT NULL REFERENCES project (id),
    problem_id         bigint      NOT NULL REFERENCES problem (id) ON DELETE CASCADE,
    kind               varchar(20) NOT NULL CHECK (kind IN ('CREATE_INDEX', 'N_PLUS_ONE_FIX')),
    status             varchar(20) NOT NULL DEFAULT 'UNVERIFIED' CHECK (status IN ('UNVERIFIED')),
    summary            text        NOT NULL,
    -- CREATE_INDEX: the index to verify; N_PLUS_ONE_FIX: a supporting index on the foreign key if none exists
    index_ddl          text,
    -- what a later verification replays (ADR 0005)
    before_sql         text        NOT NULL,
    after_sql_template text,
    parent_sql         text,
    child_table        text,
    fk_column          text,
    parent_table       text,
    association        text,
    batch_size         integer,
    orm_changes        jsonb
);

CREATE INDEX recommendation_project_idx ON recommendation (project_id);
CREATE INDEX recommendation_problem_idx ON recommendation (problem_id);
