-- Database snapshots, verification by replay, recommendation status history and audit log (blocks 3, 6, 7 and 8
-- of docs/database/sql/02_schema.sql, GitHub issue #47; US4.1, US4.2, US5.2, ADR 0005 "stored evidence").

CREATE TABLE database_snapshot (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id            bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    file_name             varchar(255) NOT NULL CHECK (btrim(file_name) <> ''),
    file_sha256           char(64)     NOT NULL CHECK (file_sha256 ~ '^[0-9a-f]{64}$'),
    size_bytes            bigint       NOT NULL CHECK (size_bytes > 0),
    server_version        varchar(20)  NOT NULL CHECK (server_version ~ '^[0-9]+(\.[0-9]+)?$'),
    registered_at         timestamptz  NOT NULL DEFAULT now(),
    registered_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    CONSTRAINT database_snapshot_file_uq UNIQUE (project_id, file_sha256),
    CONSTRAINT database_snapshot_id_project_uq UNIQUE (id, project_id)
);
COMMENT ON TABLE database_snapshot IS 'A pg_dump file of the target database registered for analysis and replay (ADR 0005)';

-- the copy an analysis run used for execution plans (column added by V8)
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_snapshot_fk FOREIGN KEY (snapshot_id, project_id)
    REFERENCES database_snapshot (id, project_id);

CREATE TABLE recommendation_status_history (
    id                 bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recommendation_id  bigint      NOT NULL REFERENCES recommendation (id) ON DELETE CASCADE,
    old_status         varchar(20) REFERENCES recommendation_status (code),  -- NULL for the first row
    new_status         varchar(20) NOT NULL REFERENCES recommendation_status (code),
    changed_at         timestamptz NOT NULL DEFAULT now(),
    changed_by_user_id bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    reason             text,
    CHECK (old_status IS DISTINCT FROM new_status)
);
CREATE INDEX recommendation_status_history_rec_idx ON recommendation_status_history (recommendation_id, changed_at);
COMMENT ON TABLE recommendation_status_history IS 'Append-only history of status changes, written by a trigger';

CREATE TABLE verification_run (
    id                   bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id           bigint       NOT NULL,
    recommendation_id    bigint       NOT NULL,
    snapshot_id          bigint       NOT NULL,
    requested_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    status               varchar(20)  NOT NULL DEFAULT 'QUEUED' REFERENCES verification_status (code),
    requested_at         timestamptz  NOT NULL DEFAULT now(),
    started_at           timestamptz,
    finished_at          timestamptz,
    repetitions          integer      NOT NULL DEFAULT 10 CHECK (repetitions >= 10),
    warmup_runs          integer      NOT NULL DEFAULT 3 CHECK (warmup_runs >= 0),
    order_seed           bigint       NOT NULL,
    synthesis_seed       bigint       NOT NULL,
    latency_ms           numeric(8,3) NOT NULL DEFAULT 0 CHECK (latency_ms >= 0),
    cpu_limit            numeric(5,2) NOT NULL DEFAULT 2 CHECK (cpu_limit > 0),
    memory_limit_mb      integer      NOT NULL DEFAULT 2048 CHECK (memory_limit_mb >= 256),
    image_digest         varchar(100) CHECK (image_digest ~ '^sha256:[0-9a-f]{64}$'),
    batch_form           varchar(20)  CHECK (batch_form IN ('ANY_ARRAY', 'IN_LIST')),
    failure_reason       text,
    -- remaining replay evidence (bindings, notes, server settings); JSON object, structure in data dictionary
    evidence             jsonb        NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(evidence) = 'object'),
    CONSTRAINT verification_run_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT verification_run_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE,
    CONSTRAINT verification_run_snapshot_fk FOREIGN KEY (snapshot_id, project_id)
        REFERENCES database_snapshot (id, project_id),
    CHECK (started_at IS NULL OR started_at >= requested_at),
    CHECK (finished_at IS NULL OR (started_at IS NOT NULL AND finished_at >= started_at)),
    CHECK (status NOT IN ('FAILED', 'REFUSED') OR failure_reason IS NOT NULL),
    CHECK (status NOT IN ('DONE', 'FAILED') OR finished_at IS NOT NULL),
    CHECK (status <> 'RUNNING' OR started_at IS NOT NULL)
);
-- business rule: at most one waiting or running verification per recommendation
CREATE UNIQUE INDEX verification_run_one_active_uq ON verification_run (recommendation_id)
    WHERE status IN ('QUEUED', 'RUNNING');
CREATE INDEX verification_run_recommendation_idx ON verification_run (recommendation_id, requested_at DESC);
CREATE INDEX verification_run_snapshot_idx ON verification_run (snapshot_id);
-- the job worker picks the oldest waiting job
CREATE INDEX verification_run_queue_idx ON verification_run (requested_at) WHERE status = 'QUEUED';

CREATE TABLE verification_measurement (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    verification_run_id bigint      NOT NULL REFERENCES verification_run (id) ON DELETE CASCADE,
    sequence_no         integer     NOT NULL CHECK (sequence_no >= 1),  -- position in the interleaved order
    variant             varchar(10) NOT NULL CHECK (variant IN ('BEFORE', 'AFTER')),
    is_warmup           boolean     NOT NULL,
    duration_ns         bigint      NOT NULL CHECK (duration_ns > 0),
    statement_count     integer     NOT NULL CHECK (statement_count >= 1),  -- round trips in this run
    CONSTRAINT verification_measurement_seq_uq UNIQUE (verification_run_id, sequence_no)
);
CREATE INDEX verification_measurement_variant_idx ON verification_measurement (verification_run_id, variant)
    WHERE NOT is_warmup;
COMMENT ON TABLE verification_measurement IS 'Raw time of every replay run (kept as evidence, ADR 0005)';

CREATE TABLE verification_verdict (
    verification_run_id bigint           PRIMARY KEY REFERENCES verification_run (id) ON DELETE CASCADE,
    verdict             varchar(20)      NOT NULL REFERENCES verdict (code),
    ratio               double precision NOT NULL CHECK (ratio > 0),  -- geometric mean after / before
    ci_lower            double precision NOT NULL CHECK (ci_lower > 0),
    ci_upper            double precision NOT NULL,
    welch_df            double precision NOT NULL CHECK (welch_df > 0),
    baseline_cv         double precision NOT NULL CHECK (baseline_cv >= 0),
    harmful             boolean          NOT NULL,
    bootstrap_lower     double precision,
    bootstrap_upper     double precision,
    computed_at         timestamptz      NOT NULL DEFAULT now(),
    CHECK (ci_lower <= ratio AND ratio <= ci_upper),
    CHECK ((bootstrap_lower IS NULL) = (bootstrap_upper IS NULL)),
    CHECK (bootstrap_lower IS NULL OR bootstrap_lower <= bootstrap_upper)
);
COMMENT ON TABLE verification_verdict IS 'Statistical result of a finished verification (one-to-one with verification_run)';

CREATE TABLE audit_log (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at     timestamptz NOT NULL DEFAULT now(),
    actor_user_id   bigint      REFERENCES user_account (id) ON DELETE SET NULL,  -- from the session setting
    db_role         name        NOT NULL DEFAULT current_user,
    transaction_id  bigint      NOT NULL DEFAULT txid_current(),
    action          varchar(10) NOT NULL CHECK (action IN ('INSERT', 'UPDATE', 'DELETE')),
    table_name      varchar(63) NOT NULL,
    row_pk          text        NOT NULL,
    changed_columns text[]      -- names only, never values: the log holds no personal data
);
CREATE INDEX audit_log_table_row_idx ON audit_log (table_name, row_pk);
CREATE INDEX audit_log_occurred_brin ON audit_log USING brin (occurred_at);
COMMENT ON TABLE audit_log IS 'Append-only record of changes to users, roles, projects, snapshots, recommendations and verifications';

-- Rights (docs/database/security.md section 3): the default privileges of V4_1 gave app_write DML on the new tables.
-- History and audit log are append-only and written by SECURITY DEFINER triggers (V10); raw evidence of a
-- verification is never edited.
REVOKE INSERT, UPDATE, DELETE ON recommendation_status_history, audit_log FROM app_write;
REVOKE UPDATE ON verification_measurement, verification_verdict FROM app_write;
