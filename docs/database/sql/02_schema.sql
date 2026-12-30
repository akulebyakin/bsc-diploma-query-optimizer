-- 02_schema.sql - target structure of the platform database (tables, keys, constraints, indexes).
-- Run as app_admin in database qopt. This is the reference DDL; the application creates the same structure with
-- Flyway migrations (qopt-platform/src/main/resources/db/migration; see docs/database/design.md, section 8).
\set ON_ERROR_STOP on
SET search_path = public;

-- =====================================================================================================
-- Block 1. Reference tables (fixed values, filled by 10_reference_data.sql; changed only by migrations)
-- =====================================================================================================
CREATE TABLE role (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);
COMMENT ON TABLE role IS 'User roles of the platform (US7.2): developer, tech lead, DBA, administrator';

CREATE TABLE problem_type (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);
COMMENT ON TABLE problem_type IS 'Kinds of detected problems (detectors), for example N+1 and full table scan';

CREATE TABLE problem_status (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);

CREATE TABLE recommendation_kind (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);

CREATE TABLE recommendation_status (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL,
    is_final    boolean      NOT NULL DEFAULT false
);

CREATE TABLE recommendation_status_transition (
    from_status varchar(20) NOT NULL REFERENCES recommendation_status (code),
    to_status   varchar(20) NOT NULL REFERENCES recommendation_status (code),
    PRIMARY KEY (from_status, to_status),
    CHECK (from_status <> to_status)
);
COMMENT ON TABLE recommendation_status_transition IS 'Allowed status changes of a recommendation; checked by a trigger';

CREATE TABLE verification_status (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL,
    is_active   boolean      NOT NULL   -- true = the job is waiting or running
);

CREATE TABLE verdict (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);
COMMENT ON TABLE verdict IS 'Outcome of a verification (US4.2, ADR 0006)';

-- =====================================================================================================
-- Block 2. Users and access (US7.1, US7.2)
-- =====================================================================================================
CREATE TABLE user_account (
    id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         varchar(254) NOT NULL CHECK (email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$'),
    full_name     varchar(200) NOT NULL CHECK (btrim(full_name) <> ''),
    -- only a bcrypt or Argon2id hash, optionally with the Spring Security prefix; plain text cannot match the pattern;
    -- NULL for accounts that sign in through Keycloak (ADR 0019)
    password_hash varchar(255) CHECK (
        password_hash ~ '^(\{bcrypt\})?\$2[aby]\$(0[4-9]|[12][0-9]|3[01])\$[./A-Za-z0-9]{53}$'
        OR password_hash ~ '^(\{argon2\})?\$argon2id\$v=19\$m=[0-9]+,t=[0-9]+,p=[0-9]+\$[A-Za-z0-9+/]+\$[A-Za-z0-9+/]+$'),
    is_active     boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    last_login_at timestamptz,
    -- subject (sub claim) of the linked Keycloak user (ADR 0019)
    idp_subject   uuid,
    CONSTRAINT user_account_idp_subject_uq UNIQUE (idp_subject),
    CHECK (updated_at >= created_at),
    CHECK (last_login_at IS NULL OR last_login_at >= created_at)
);
-- e-mail is the login name: unique regardless of letter case
CREATE UNIQUE INDEX user_account_email_lower_uq ON user_account (lower(email));
COMMENT ON TABLE user_account IS 'Platform users. Personal data: email, full_name (masked for app_read)';
COMMENT ON COLUMN user_account.idp_subject IS 'Subject (sub claim) of the linked Keycloak user; NULL until the first sign-in through Keycloak';
COMMENT ON COLUMN user_account.password_hash IS 'Hash of a password of the retired form sign-in (ADR 0009); NULL for accounts that sign in through Keycloak';

CREATE TABLE user_role (
    user_id            bigint      NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    role_code          varchar(20) NOT NULL REFERENCES role (code),
    granted_at         timestamptz NOT NULL DEFAULT now(),
    granted_by_user_id bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    PRIMARY KEY (user_id, role_code)
);
CREATE INDEX user_role_role_idx ON user_role (role_code);
COMMENT ON TABLE user_role IS 'Many-to-many link between users and roles';

-- =====================================================================================================
-- Block 3. Projects and database snapshots (US7.1, ADR 0005)
-- =====================================================================================================
CREATE TABLE project (
    id                 bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name               varchar(100) NOT NULL CHECK (btrim(name) <> ''),
    -- the ingest token is a random 32-byte value; only its SHA-256 digest is stored (ADR 0007)
    token_sha256       bytea        NOT NULL CHECK (octet_length(token_sha256) = 32),
    created_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    -- last 4 characters of the current key, shown masked (SCR-04); NULL for keys created before V13
    token_hint         char(4)      CHECK (token_hint ~ '^[A-Za-z0-9_-]{4}$'),
    token_created_at   timestamptz  NOT NULL DEFAULT now(),
    -- for links of the live check (V52, ADR 0107)
    application_url    varchar(300) CHECK (application_url ~ '^https?://[^[:space:]]+$'),
    CONSTRAINT project_token_sha256_uq UNIQUE (token_sha256),
    CHECK (updated_at >= created_at)
);
-- names are unique without regard to letter case (ERR-03)
CREATE UNIQUE INDEX project_name_lower_uq ON project (lower(name));
COMMENT ON TABLE project IS 'A connected application whose SQL is collected';
COMMENT ON COLUMN project.application_url IS
    'Where the application runs, without a slash at the end; for links of the live check (ADR 0107)';
COMMENT ON COLUMN project.token_hint IS 'Last 4 characters of the current access key, shown masked; NULL for keys created before V13';
COMMENT ON COLUMN project.token_created_at IS 'When the current access key was created';

CREATE TABLE database_snapshot (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id            bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    file_name             varchar(255) NOT NULL CHECK (btrim(file_name) <> ''),
    file_sha256           char(64)     NOT NULL CHECK (file_sha256 ~ '^[0-9a-f]{64}$'),
    size_bytes            bigint       NOT NULL CHECK (size_bytes > 0),
    server_version        varchar(20)  NOT NULL CHECK (server_version ~ '^[0-9]+(\.[0-9]+)?$'),
    registered_at         timestamptz  NOT NULL DEFAULT now(),
    registered_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    stored_name           varchar(60)  CHECK (stored_name ~ '^[0-9a-f-]{36}\.dump$'),
    file_deleted_at       timestamptz,
    CONSTRAINT database_snapshot_id_project_uq UNIQUE (id, project_id)
);
-- the same file once per project; a deleted copy may be added again (ADR 0078)
CREATE UNIQUE INDEX database_snapshot_file_uq ON database_snapshot (project_id, file_sha256)
    WHERE file_deleted_at IS NULL;
CREATE INDEX database_snapshot_project_idx ON database_snapshot (project_id);
COMMENT ON TABLE database_snapshot IS 'A pg_dump file of the target database registered for analysis and replay (ADR 0005)';
COMMENT ON COLUMN database_snapshot.stored_name IS
    'Name of an uploaded file in the upload folder; NULL for a file of the server folder (ADR 0078)';
COMMENT ON COLUMN database_snapshot.file_deleted_at IS
    'When the copy was deleted; the row stays for the results of its verifications. NULL = usable';

-- =====================================================================================================
-- Block 4. Collected workload (US1.1, US1.2, US1.4)
-- =====================================================================================================
CREATE TABLE ingest_batch (
    id                bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id        bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    received_at       timestamptz  NOT NULL DEFAULT now(),
    sent_at           timestamptz  NOT NULL,
    protocol_version  integer      NOT NULL CHECK (protocol_version >= 1),
    app_name          varchar(200) NOT NULL,
    collector_version varchar(50)  NOT NULL,
    dropped_events    bigint       NOT NULL CHECK (dropped_events >= 0),
    statement_count   integer      NOT NULL CHECK (statement_count >= 0),
    CONSTRAINT ingest_batch_id_project_uq UNIQUE (id, project_id),
    source            varchar(20)  NOT NULL DEFAULT 'APPLICATION'  -- V53, ADR 0112
        CONSTRAINT ingest_batch_source_ck CHECK (source IN ('APPLICATION', 'TESTS'))
);
CREATE INDEX ingest_batch_project_received_idx ON ingest_batch (project_id, received_at);
COMMENT ON TABLE ingest_batch IS 'One HTTP request of the collector with a batch of statements';
COMMENT ON COLUMN ingest_batch.source IS 'What the application ran for: APPLICATION (normal run) or TESTS (ADR 0112)';

-- ADR 0064: JPA mapping of the application, sent once after start; the worker reads the newest per project
CREATE TABLE mapping_report (
    id                bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id        bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    received_at       timestamptz  NOT NULL DEFAULT now(),
    sent_at           timestamptz  NOT NULL,
    app_name          varchar(200) NOT NULL,
    collector_version varchar(50)  NOT NULL,
    orm_version       varchar(100),
    entity_count      integer      NOT NULL CHECK (entity_count >= 0),
    report            jsonb        NOT NULL CHECK (jsonb_typeof(report) = 'object')
);
CREATE INDEX mapping_report_project_received_idx ON mapping_report (project_id, received_at);
COMMENT ON TABLE mapping_report IS
    'JPA mapping and selected Hibernate settings of an application, sent by the collector after start (ADR 0064)';
COMMENT ON COLUMN mapping_report.report IS 'The MappingReport of qopt-protocol as received; names and settings only';

-- ADR 0093: two versions of the application under equal conditions, sent by qopt-compare
CREATE TABLE version_test (
    id                   bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id           bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    received_at          timestamptz  NOT NULL DEFAULT now(),
    tested_at            timestamptz  NOT NULL,
    before_version       varchar(100) NOT NULL CHECK (btrim(before_version) <> ''),
    after_version        varchar(100) NOT NULL CHECK (btrim(after_version) <> ''),
    measure              varchar(500) NOT NULL CHECK (btrim(measure) <> ''),
    scenario             varchar(200) CHECK (btrim(scenario) <> ''),
    outcome              varchar(20)  NOT NULL CHECK (outcome IN
        ('DIFFERENT_RESULT', 'TOO_NOISY', 'SLOWER', 'FASTER', 'NO_DIFFERENCE', 'INCONCLUSIVE')),
    changed_fingerprints text[]       NOT NULL,
    report               jsonb        NOT NULL CHECK (jsonb_typeof(report) = 'object')
);
CREATE INDEX version_test_versions_idx ON version_test (project_id, before_version, after_version, tested_at);
COMMENT ON TABLE version_test IS
    'One scenario that two versions of an application ran under equal conditions, sent by qopt-compare (ADR 0093)';
COMMENT ON COLUMN version_test.measure IS 'Name of the measured work, as endpoint.name';
COMMENT ON COLUMN version_test.changed_fingerprints IS
    'query_fingerprint.fingerprint of the statements that one version sends more often than the other';
COMMENT ON COLUMN version_test.report IS 'The VersionTestReport of qopt-protocol as received; no result and no value';

CREATE TABLE endpoint (
    id         bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name       varchar(500) NOT NULL CHECK (btrim(name) <> ''),  -- HTTP method and route, e.g. 'GET /owners/{id}',
                                                                  -- or background work, e.g. 'JOB InvoiceJob.send'
    -- "OTHER /route" and "OTHER [unmatched]" are requests with an unusual HTTP method (V38, ADR 0086)
    kind       varchar(10)  NOT NULL GENERATED ALWAYS AS (
        CASE WHEN split_part(name, ' ', 1) IN ('ACTIVITY', 'JOB', 'ASYNC') THEN split_part(name, ' ', 1)
             WHEN split_part(name, ' ', 1) IN ('KAFKA', 'RABBIT', 'JMS') THEN 'LISTENER'
             WHEN name ~ '^OTHER [^/\[]' THEN 'OTHER'
             ELSE 'HTTP' END) STORED,
    CONSTRAINT endpoint_name_uq UNIQUE (project_id, name),
    CONSTRAINT endpoint_id_project_uq UNIQUE (id, project_id)
);
COMMENT ON COLUMN endpoint.kind IS
    'Kind of work: HTTP, ACTIVITY, JOB, LISTENER, ASYNC or OTHER; computed from the first word of the name (ADR 0086)';

CREATE TABLE code_location (
    id          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id  bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    class_name  varchar(500) NOT NULL CHECK (btrim(class_name) <> ''),
    method_name varchar(200) NOT NULL CHECK (btrim(method_name) <> ''),
    line_number integer      NOT NULL CHECK (line_number >= -1),  -- -1 = line unknown (no debug information)
    CONSTRAINT code_location_uq UNIQUE (project_id, class_name, method_name, line_number),
    CONSTRAINT code_location_id_project_uq UNIQUE (id, project_id)
);
COMMENT ON TABLE code_location IS 'First application frame in the call stack of a statement (US1.2)';

CREATE TABLE query_fingerprint (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id      bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    fingerprint     char(64)    NOT NULL CHECK (fingerprint ~ '^[0-9a-f]{64}$'),  -- SHA-256 of fingerprint_sql
    fingerprint_sql text        NOT NULL CHECK (fingerprint_sql <> ''),
    first_seen_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT query_fingerprint_uq UNIQUE (project_id, fingerprint),
    CONSTRAINT query_fingerprint_id_project_uq UNIQUE (id, project_id)
);
COMMENT ON TABLE query_fingerprint IS 'Group of statements that differ only in literals and IN-list length';

CREATE TABLE statement_text (
    id             bigint   GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id     bigint   NOT NULL,
    sql_sha256     char(64) NOT NULL CHECK (sql_sha256 ~ '^[0-9a-f]{64}$'),  -- SHA-256 of normalized_sql
    normalized_sql text     NOT NULL CHECK (normalized_sql <> ''),           -- bind values replaced by ?
    fingerprint_id bigint   NOT NULL,
    CONSTRAINT statement_text_uq UNIQUE (project_id, sql_sha256),
    CONSTRAINT statement_text_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT statement_text_fingerprint_fk FOREIGN KEY (fingerprint_id, project_id)
        REFERENCES query_fingerprint (id, project_id) ON DELETE CASCADE
);
CREATE INDEX statement_text_fingerprint_idx ON statement_text (fingerprint_id);
COMMENT ON TABLE statement_text IS 'Distinct normalized SQL text, stored once and referenced by every execution';

CREATE TABLE statement_event (
    id                bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id        bigint       NOT NULL,
    batch_id          bigint       NOT NULL,
    statement_text_id bigint       NOT NULL,
    endpoint_id       bigint,      -- NULL = not inside an HTTP request (scheduled job, start-up)
    code_location_id  bigint,      -- NULL = no application frame found
    request_id        varchar(100),
    started_at        timestamptz  NOT NULL,
    duration_ns       bigint       NOT NULL CHECK (duration_ns >= 0),
    -- parameter SHAPES only, never values (US1.4); JSON array defined by qopt-protocol ParamShape
    params            jsonb        NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(params) = 'array'),
    batch_size        integer      NOT NULL DEFAULT 1 CHECK (batch_size >= 1),
    success           boolean      NOT NULL,
    rows_read         bigint       CHECK (rows_read >= 0),
    rows_repeated     bigint,
    transaction_no    integer      CONSTRAINT statement_event_transaction_ck CHECK (transaction_no >= 1),  -- V50, ADR 0105
    CONSTRAINT statement_event_rows_repeated_ck CHECK (
        rows_repeated IS NULL OR (rows_read IS NOT NULL AND rows_repeated BETWEEN 0 AND rows_read)),  -- V40, ADR 0087
    CONSTRAINT statement_event_batch_fk FOREIGN KEY (batch_id, project_id)
        REFERENCES ingest_batch (id, project_id) ON DELETE CASCADE,
    CONSTRAINT statement_event_text_fk FOREIGN KEY (statement_text_id, project_id)
        REFERENCES statement_text (id, project_id),
    CONSTRAINT statement_event_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id),
    CONSTRAINT statement_event_location_fk FOREIGN KEY (code_location_id, project_id)
        REFERENCES code_location (id, project_id),
    CHECK (request_id IS NULL OR btrim(request_id) <> '')
);
-- N+1 detection groups the statements of one request
CREATE INDEX statement_event_project_request_idx ON statement_event (project_id, request_id) WHERE request_id IS NOT NULL;
-- problem list and live metrics per endpoint and time window
CREATE INDEX statement_event_endpoint_started_idx ON statement_event (endpoint_id, started_at) INCLUDE (duration_ns);
CREATE INDEX statement_event_text_idx ON statement_event (statement_text_id);
CREATE INDEX statement_event_batch_idx ON statement_event (batch_id);
CREATE INDEX statement_event_location_idx ON statement_event (code_location_id);
-- append-only table, rows arrive in time order: a small BRIN index serves time-range scans and retention
CREATE INDEX statement_event_started_brin ON statement_event USING brin (started_at);
COMMENT ON TABLE statement_event IS 'One executed SQL statement reported by the collector';
COMMENT ON COLUMN statement_event.rows_read IS
    'Result rows the application read; NULL when the collector did not count them (ADR 0086)';
COMMENT ON COLUMN statement_event.rows_repeated IS
    'How many of rows_read the previous run of the same job or activity read as well; an estimate above 128 rows, NULL if not compared (ADR 0087)';
COMMENT ON COLUMN statement_event.transaction_no IS
    'Number of the transaction within the request or run; NULL with auto-commit, outside a request or from an older collector (ADR 0105)';

-- =====================================================================================================
-- Block 5. Analysis and problems (US2.1-US2.4, US5.1)
-- =====================================================================================================
CREATE TABLE analysis_run (
    id                      bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id              bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    snapshot_id             bigint,     -- copy used for execution plans; NULL = full-scan step skipped
    started_by_user_id      bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    started_at              timestamptz NOT NULL,
    finished_at             timestamptz NOT NULL,
    statements              bigint      NOT NULL CHECK (statements >= 0),
    requests                bigint      NOT NULL CHECK (requests >= 0),
    n_plus_one_threshold    integer     NOT NULL CHECK (n_plus_one_threshold >= 2),
    full_scan_row_threshold bigint      NOT NULL CHECK (full_scan_row_threshold >= 1),
    full_scan_status        varchar(20) NOT NULL CHECK (full_scan_status IN ('DONE', 'PARTIAL', 'SKIPPED')),
    full_scan_note          text,
    plans_explained         integer     NOT NULL DEFAULT 0 CHECK (plans_explained >= 0),
    plans_failed            integer     NOT NULL DEFAULT 0 CHECK (plans_failed >= 0),
    CONSTRAINT analysis_run_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT analysis_run_snapshot_fk FOREIGN KEY (snapshot_id, project_id)
        REFERENCES database_snapshot (id, project_id),
    CHECK (finished_at >= started_at),
    CHECK (full_scan_status <> 'SKIPPED' OR (plans_explained = 0 AND plans_failed = 0))
);
CREATE INDEX analysis_run_project_started_idx ON analysis_run (project_id, started_at DESC);
CREATE INDEX analysis_run_snapshot_idx ON analysis_run (snapshot_id);

CREATE TABLE problem (
    id                bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id        bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    -- SHA-256 of type, fingerprint, endpoint and scanned table: identity of a problem across runs
    problem_key       char(64)    NOT NULL CHECK (problem_key ~ '^[0-9a-f]{64}$'),
    type              varchar(20) NOT NULL REFERENCES problem_type (code),
    status            varchar(20) NOT NULL DEFAULT 'OPEN' REFERENCES problem_status (code),
    fingerprint_id    bigint      NOT NULL,
    endpoint_id       bigint,
    code_location_id  bigint,
    first_detected_at timestamptz NOT NULL DEFAULT now(),
    last_detected_at  timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    -- the mark "Won't fix" of a tech lead (V47, ADR 0099)
    wont_fix_reason     varchar(500),
    wont_fix_at         timestamptz,
    wont_fix_by_user_id bigint REFERENCES user_account (id) ON DELETE SET NULL,
    CONSTRAINT problem_key_uq UNIQUE (project_id, problem_key),
    CONSTRAINT problem_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT problem_fingerprint_fk FOREIGN KEY (fingerprint_id, project_id)
        REFERENCES query_fingerprint (id, project_id),
    CONSTRAINT problem_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id),
    CONSTRAINT problem_location_fk FOREIGN KEY (code_location_id, project_id)
        REFERENCES code_location (id, project_id),
    CHECK (last_detected_at >= first_detected_at),
    CONSTRAINT problem_wont_fix_ck CHECK (
        CASE WHEN status = 'WONT_FIX' THEN wont_fix_at IS NOT NULL AND wont_fix_reason IS NOT NULL
             ELSE wont_fix_at IS NULL AND wont_fix_reason IS NULL AND wont_fix_by_user_id IS NULL END)
);
-- the problem list shows open problems of one project and endpoint (US5.1): partial index on the common filter
CREATE INDEX problem_open_endpoint_idx ON problem (project_id, endpoint_id) WHERE status = 'OPEN';
CREATE INDEX problem_fingerprint_idx ON problem (fingerprint_id);
CREATE INDEX problem_location_idx ON problem (code_location_id);
CREATE INDEX problem_endpoint_idx ON problem (endpoint_id);
COMMENT ON TABLE problem IS 'A detected inefficiency, stable across analysis runs';
COMMENT ON COLUMN problem.wont_fix_reason IS 'Why the team will not fix it (ADR 0099); set only with status WONT_FIX';
COMMENT ON COLUMN problem.wont_fix_at IS 'When it was marked WONT_FIX';
COMMENT ON COLUMN problem.wont_fix_by_user_id IS 'Who marked it; NULL after the user was deleted';

CREATE TABLE problem_detection (
    problem_id             bigint           NOT NULL,
    analysis_run_id        bigint           NOT NULL,
    project_id             bigint           NOT NULL,
    calls                  bigint           NOT NULL CHECK (calls >= 1),
    total_duration_ns      bigint           NOT NULL CHECK (total_duration_ns >= 0),
    share_of_endpoint_time double precision CHECK (share_of_endpoint_time BETWEEN 0 AND 1),
    PRIMARY KEY (problem_id, analysis_run_id),
    CONSTRAINT problem_detection_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE,
    CONSTRAINT problem_detection_run_fk FOREIGN KEY (analysis_run_id, project_id)
        REFERENCES analysis_run (id, project_id) ON DELETE CASCADE
);
CREATE INDEX problem_detection_run_idx ON problem_detection (analysis_run_id);
COMMENT ON TABLE problem_detection IS 'Many-to-many link between problems and the analysis runs that found them, with measured load';
COMMENT ON COLUMN problem_detection.share_of_endpoint_time IS
    'Share of the endpoint''s database time, 0..1 (US2.4); NULL = not measured';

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
    no_suggestion_reason text CHECK (btrim(no_suggestion_reason) <> ''),  -- why no index was proposed (V21)
    PRIMARY KEY (problem_id, analysis_run_id),
    FOREIGN KEY (problem_id, analysis_run_id) REFERENCES problem_detection (problem_id, analysis_run_id) ON DELETE CASCADE
);
COMMENT ON TABLE full_scan_evidence IS 'Details of a full table scan detection (one-to-one with problem_detection)';
COMMENT ON COLUMN full_scan_evidence.no_suggestion_reason IS
    'Why the analysis proposed no index for this scan; NULL when it proposed one';

-- Evidence of the checks of the catalog (ADR 0050, V24): named facts per detection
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

-- Trace of each problem's endpoint per analysis, before/after comparison of a fix (ADR 0065, V29)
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

-- =====================================================================================================
-- Block 6. Recommendations (US3.1-US3.4)
-- =====================================================================================================
CREATE TABLE recommendation (
    id                 bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         bigint      NOT NULL,
    problem_id         bigint      NOT NULL,
    -- SHA-256 identity across runs: of kind and DDL for CREATE_INDEX (ADR 0034), else of problem key, kind and change
    recommendation_key char(64)    NOT NULL CHECK (recommendation_key ~ '^[0-9a-f]{64}$'),
    kind               varchar(20) NOT NULL REFERENCES recommendation_kind (code),
    status             varchar(20) NOT NULL DEFAULT 'UNVERIFIED' REFERENCES recommendation_status (code),
    origin             varchar(20) NOT NULL DEFAULT 'DETECTOR' CHECK (origin IN ('DETECTOR', 'ASSISTANT')),
    summary            text        NOT NULL CHECK (btrim(summary) <> ''),
    before_sql         text        NOT NULL,  -- statement that verification replays on the "before" side
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    -- survivor a duplicate index recommendation was merged into by V20 (ADR 0034); NULL = current
    merged_into_id     bigint,
    CONSTRAINT recommendation_key_uq UNIQUE (project_id, recommendation_key),
    CONSTRAINT recommendation_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT recommendation_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE,
    CONSTRAINT recommendation_merged_into_fk FOREIGN KEY (merged_into_id, project_id)
        REFERENCES recommendation (id, project_id),
    CONSTRAINT recommendation_merged_into_other CHECK (merged_into_id <> id),
    CHECK (updated_at >= created_at)
);
CREATE INDEX recommendation_problem_idx ON recommendation (problem_id);
COMMENT ON COLUMN recommendation.merged_into_id IS
    'Survivor this duplicate index recommendation was merged into by V20 (ADR 0034); NULL for a current recommendation';
CREATE INDEX recommendation_project_status_idx ON recommendation (project_id, status);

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

-- Batch writes proposal of a WRITE_ONE_BY_ONE problem (ADR 0066, V30)
CREATE TABLE batch_write_recommendation (
    recommendation_id bigint  PRIMARY KEY REFERENCES recommendation (id) ON DELETE CASCADE,
    batch_rows        integer NOT NULL CHECK (batch_rows >= 2)
);
COMMENT ON TABLE batch_write_recommendation IS
    'Send one request''s single-row writes as one JDBC batch (ADR 0066); one-to-one with recommendation';
COMMENT ON COLUMN batch_write_recommendation.batch_rows IS
    'Rows one request writes (largest repeat in a request); the verification writes this many';

-- Further problems one recommendation addresses besides its primary problem recommendation.problem_id (ADR 0034):
-- the same index for several statement forms or endpoints. Append-only, written by the worker.
CREATE TABLE recommendation_problem (
    recommendation_id bigint      NOT NULL,
    problem_id        bigint      NOT NULL,
    project_id        bigint      NOT NULL,
    linked_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT recommendation_problem_pk PRIMARY KEY (recommendation_id, problem_id),
    CONSTRAINT recommendation_problem_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE,
    CONSTRAINT recommendation_problem_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE
);
CREATE INDEX recommendation_problem_problem_idx ON recommendation_problem (problem_id);
COMMENT ON TABLE recommendation_problem IS
    'Further problems one recommendation addresses besides its primary problem (ADR 0034); append-only';

-- AI assistant answers and the recommendations they produced (V22, ADR 0027)
CREATE TABLE assistant_answer (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id      bigint       NOT NULL,
    problem_id      bigint       NOT NULL,
    provider        varchar(50)  NOT NULL CHECK (btrim(provider) <> ''),
    model           varchar(200),
    prompt_sha256   char(64)     NOT NULL CHECK (prompt_sha256 ~ '^[0-9a-f]{64}$'),
    input_tokens    integer      CHECK (input_tokens >= 0),
    output_tokens   integer      CHECK (output_tokens >= 0),
    outcome         varchar(20)  NOT NULL CHECK (outcome IN ('USED', 'NO_ANSWER', 'INVALID', 'UNSAFE')),
    outcome_note    text,
    answer          jsonb,
    answered_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT assistant_answer_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE,
    CONSTRAINT assistant_answer_id_project_uq UNIQUE (id, project_id)
);
CREATE INDEX assistant_answer_problem_prompt_idx ON assistant_answer (problem_id, prompt_sha256);
COMMENT ON TABLE assistant_answer IS
    'Answer of the AI assistant for one problem (ADR 0027): provider, model, prompt hash, tokens, outcome; append-only';

CREATE TABLE assistant_recommendation (
    answer_id         bigint NOT NULL,
    recommendation_id bigint NOT NULL,
    project_id        bigint NOT NULL,
    CONSTRAINT assistant_recommendation_pk PRIMARY KEY (answer_id, recommendation_id),
    CONSTRAINT assistant_recommendation_answer_fk FOREIGN KEY (answer_id, project_id)
        REFERENCES assistant_answer (id, project_id) ON DELETE CASCADE,
    CONSTRAINT assistant_recommendation_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE
);
CREATE INDEX assistant_recommendation_recommendation_idx ON assistant_recommendation (recommendation_id);
COMMENT ON TABLE assistant_recommendation IS
    'Recommendations an assistant answer produced (ADR 0027); append-only';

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

-- =====================================================================================================
-- Block 7. Verification by replay (US4.1, US4.2, US5.2, ADR 0005, ADR 0006)
-- =====================================================================================================
CREATE TABLE scenario_version (
    id                 bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         bigint      NOT NULL,
    recommendation_id  bigint      NOT NULL,
    version            integer     NOT NULL CHECK (version >= 1),
    name               varchar(200) CHECK (name IS NULL OR btrim(name) <> ''),
    document           jsonb       NOT NULL CHECK (jsonb_typeof(document) = 'object'),
    document_sha256    char(64)    NOT NULL CHECK (document_sha256 ~ '^[0-9a-f]{64}$'),
    created_by_user_id bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT scenario_version_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE,
    CONSTRAINT scenario_version_number_uq UNIQUE (recommendation_id, version),
    CONSTRAINT scenario_version_id_recommendation_uq UNIQUE (id, recommendation_id)
);
COMMENT ON TABLE scenario_version IS
    'Stored version of the verification scenario of one suggestion (ADR 0026, ADR 0042); append-only';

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
    -- stored scenario the job ran (V23, ADR 0042); NULL for a job with the defaults
    scenario_version_id  bigint,
    workload_period      varchar(3)   CHECK (workload_period IN ('24h', '7d', '30d')),  -- V38, ADR 0086
    -- how far a running job has come (V49, ADR 0103)
    progress_step        integer,
    progress_run         integer,
    CONSTRAINT verification_run_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT verification_run_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE,
    CONSTRAINT verification_run_snapshot_fk FOREIGN KEY (snapshot_id, project_id)
        REFERENCES database_snapshot (id, project_id),
    CONSTRAINT verification_run_scenario_version_fk FOREIGN KEY (scenario_version_id, recommendation_id)
        REFERENCES scenario_version (id, recommendation_id),
    CHECK (started_at IS NULL OR started_at >= requested_at),
    CHECK (finished_at IS NULL OR (started_at IS NOT NULL AND finished_at >= started_at)),
    CHECK (status NOT IN ('FAILED', 'REFUSED') OR failure_reason IS NOT NULL),
    CHECK (status NOT IN ('DONE', 'FAILED') OR finished_at IS NOT NULL),
    CHECK (status <> 'RUNNING' OR started_at IS NOT NULL),
    CONSTRAINT verification_run_progress_ck CHECK (
        (progress_step IS NULL OR progress_step BETWEEN 2 AND 4)
        AND (progress_run IS NULL OR (progress_run >= 1 AND progress_step IS NOT DISTINCT FROM 3)))
);
COMMENT ON COLUMN verification_run.progress_step IS
    'Last step of SCR-08 the worker reported, 2 to 4; NULL while the copy is restored and for jobs before ADR 0103';
COMMENT ON COLUMN verification_run.progress_run IS
    'Measured run of step 3, counted over both variants; NULL in other steps';
COMMENT ON COLUMN verification_run.workload_period IS
    'Period before requested_at whose recorded executions are replayed; NULL = all (jobs before ADR 0086)';
-- business rule: at most one waiting or running verification per recommendation
CREATE UNIQUE INDEX verification_run_one_active_uq ON verification_run (recommendation_id)
    WHERE status IN ('QUEUED', 'RUNNING');
CREATE INDEX verification_run_recommendation_idx ON verification_run (recommendation_id, requested_at DESC);
CREATE INDEX verification_run_snapshot_idx ON verification_run (snapshot_id);
-- list of a project's verifications, newest first
CREATE INDEX verification_run_project_requested_idx ON verification_run (project_id, requested_at DESC);
-- the job worker picks the oldest waiting job
CREATE INDEX verification_run_queue_idx ON verification_run (requested_at) WHERE status = 'QUEUED';
CREATE INDEX verification_run_scenario_version_idx ON verification_run (scenario_version_id)
    WHERE scenario_version_id IS NOT NULL;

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

-- =====================================================================================================
-- Block 8. Audit
-- =====================================================================================================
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

-- Model of the query tuning assistant chosen by an administrator (V25, ADR 0054)
CREATE TABLE assistant_model_setting (
    slot                   varchar(20)   PRIMARY KEY CHECK (slot IN ('PRIMARY', 'FALLBACK')),
    provider               varchar(20)   NOT NULL
        CHECK (provider IN ('OPENAI', 'GEMINI', 'ANTHROPIC', 'OPENROUTER', 'CUSTOM')),
    base_url               varchar(500)  NOT NULL CHECK (base_url ~ '^https?://[^\s]+$'),
    model                  varchar(200)  NOT NULL CHECK (btrim(model) <> ''),
    api_key_encrypted      bytea,
    api_key_hint           varchar(4),
    reasoning_effort       varchar(20)   CHECK (reasoning_effort ~ '^[a-z]+$'),
    input_usd_per_million  numeric(10,4) NOT NULL DEFAULT 0 CHECK (input_usd_per_million >= 0),
    output_usd_per_million numeric(10,4) NOT NULL DEFAULT 0 CHECK (output_usd_per_million >= 0),
    updated_by_user_id     bigint        REFERENCES user_account (id) ON DELETE SET NULL,
    updated_at             timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT assistant_model_setting_key_hint_ck CHECK ((api_key_encrypted IS NULL) = (api_key_hint IS NULL))
);
COMMENT ON TABLE assistant_model_setting IS
    'Model of the query tuning assistant chosen in the web interface (ADR 0054): one row per slot, key encrypted';
COMMENT ON COLUMN assistant_model_setting.api_key_encrypted IS
    'AES-256-GCM: 12-byte nonce then ciphertext and tag; the key is in the environment of qopt-api only';
COMMENT ON COLUMN assistant_model_setting.api_key_hint IS 'Last four characters of the key, shown to administrators';

-- ADR 0060 (V26): last contact of the collector and requests with the replaced key
CREATE TABLE collector_contact (
    project_id            bigint      PRIMARY KEY REFERENCES project (id) ON DELETE CASCADE,
    last_seen_at          timestamptz,
    last_data_at          timestamptz,
    previous_token_sha256 bytea       CHECK (octet_length(previous_token_sha256) = 32),
    previous_token_hint   char(4)     CHECK (previous_token_hint ~ '^[A-Za-z0-9_-]{4}$'),
    last_rejected_at      timestamptz,
    rejected_count        integer     NOT NULL DEFAULT 0 CHECK (rejected_count >= 0),
    CONSTRAINT collector_contact_data_seen_ck CHECK (last_data_at IS NULL OR last_seen_at >= last_data_at)
);
CREATE INDEX collector_contact_previous_token_idx ON collector_contact (previous_token_sha256);
COMMENT ON TABLE collector_contact IS
    'Last contact of the collector of a project and requests with its replaced key (ADR 0060); one row per project';
COMMENT ON COLUMN collector_contact.last_seen_at IS 'Last accepted batch, including an empty heartbeat batch';
COMMENT ON COLUMN collector_contact.last_data_at IS 'Last accepted batch with at least one statement';
COMMENT ON COLUMN collector_contact.previous_token_sha256 IS 'SHA-256 of the key replaced last; never accepted';
COMMENT ON COLUMN collector_contact.rejected_count IS 'Requests with the replaced key since the last accepted batch';
-- Personal keys of AI agents for the MCP endpoint (V31, ADR 0063)
CREATE TABLE agent_key (
    id           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      bigint       NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    project_id   bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name         varchar(100) NOT NULL CHECK (btrim(name) <> ''),
    scope        varchar(20)  NOT NULL CHECK (scope IN ('READ', 'VERIFY')),
    key_sha256   bytea        NOT NULL CHECK (octet_length(key_sha256) = 32),
    key_hint     char(4)      NOT NULL CHECK (key_hint ~ '^[A-Za-z0-9_-]{4}$'),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    expires_at   timestamptz  NOT NULL,
    last_used_at timestamptz,
    revoked_at   timestamptz,
    CONSTRAINT agent_key_sha256_uq UNIQUE (key_sha256),
    CONSTRAINT agent_key_expiry_ck CHECK (expires_at > created_at)
);
CREATE INDEX agent_key_user_idx ON agent_key (user_id);
CREATE INDEX agent_key_project_idx ON agent_key (project_id);
COMMENT ON TABLE agent_key IS
    'Personal key of an AI agent for the MCP endpoint (ADR 0063): one user, one project, READ or VERIFY';
COMMENT ON COLUMN agent_key.key_sha256 IS 'SHA-256 digest of the key; the key itself is shown once and never stored';
-- Members of a project besides its owner (V33, ADR 0073)
CREATE TABLE project_member (
    project_id       bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    user_id          bigint      NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    added_at         timestamptz NOT NULL DEFAULT now(),
    added_by_user_id bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    PRIMARY KEY (project_id, user_id)
);
CREATE INDEX project_member_user_idx ON project_member (user_id);
COMMENT ON TABLE project_member IS
    'Users who may open a project besides its owner (project.created_by_user_id) and administrators (ADR 0073)';
-- Requests and their hourly totals per endpoint (V34, ADR 0076)
CREATE TABLE request_event (
    project_id      bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    request_id      varchar(100) NOT NULL CHECK (btrim(request_id) <> ''),
    endpoint_id     bigint       NOT NULL,
    source          varchar(20)  NOT NULL CHECK (source IN ('APPLICATION', 'TESTS')),
    started_at      timestamptz  NOT NULL,
    duration_ns     bigint       CHECK (duration_ns >= 0),  -- NULL = not measured (collector before ADR 0076)
    database_ns     bigint       NOT NULL CHECK (database_ns >= 0),
    statement_count integer      NOT NULL CHECK (statement_count >= 0),
    -- use of a connection (V40, ADR 0087)
    connection_ns          bigint,
    connection_database_ns bigint,
    idle_ns                bigint,
    idle_since             timestamptz,
    CONSTRAINT request_event_connection_ck CHECK (
        num_nonnulls(connection_ns, connection_database_ns, idle_ns, idle_since) IN (0, 4)
        AND connection_database_ns >= 0 AND idle_ns >= 0
        AND connection_database_ns <= connection_ns AND idle_ns <= connection_ns),
    idle_in_transaction    boolean,  -- V46, ADR 0098
    CONSTRAINT request_event_idle_ck CHECK (idle_in_transaction IS NULL OR idle_ns IS NOT NULL),
    app_version     varchar(100) CHECK (btrim(app_version) <> ''),  -- NULL = not sent (V43, ADR 0090)
    -- how it ended (V54, ADR 0113); NULL = the collector did not say
    failed          boolean,
    http_status     smallint     CHECK (http_status BETWEEN 100 AND 999),
    attempt         integer      CHECK (attempt >= 1),
    waited_ns       bigint       CHECK (waited_ns >= 0),
    CONSTRAINT request_event_outcome_ck CHECK (
        failed IS NOT NULL OR num_nonnulls(http_status, attempt, waited_ns) = 0),
    PRIMARY KEY (project_id, request_id),
    CONSTRAINT request_event_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id)
);
CREATE INDEX request_event_project_started_idx ON request_event (project_id, started_at);
-- the last runs of one endpoint (V38, ADR 0086)
CREATE INDEX request_event_endpoint_started_idx ON request_event (endpoint_id, started_at DESC);
-- the runs of one version, per endpoint (V43, ADR 0090)
CREATE INDEX request_event_version_idx ON request_event (project_id, app_version, endpoint_id)
    WHERE app_version IS NOT NULL;
COMMENT ON TABLE request_event IS 'One HTTP request of the application with its time in the database (ADR 0076)';
COMMENT ON COLUMN request_event.duration_ns IS
    'Time of the whole request; NULL when the collector did not measure it (before ADR 0076)';
COMMENT ON COLUMN request_event.connection_ns IS
    'Time the request kept a connection, the use with the most time without SQL; NULL below 0.1 s or if not measured (ADR 0087)';
COMMENT ON COLUMN request_event.connection_database_ns IS
    'Time in SQL, commit and rollback during connection_ns (ADR 0087)';
COMMENT ON COLUMN request_event.idle_ns IS 'Longest time without SQL in a row during connection_ns (ADR 0087)';
COMMENT ON COLUMN request_event.idle_since IS 'When idle_ns began, application clock (ADR 0087)';
COMMENT ON COLUMN request_event.idle_in_transaction IS
    'Whether idle_ns was inside a transaction; NULL without idle_ns or from an older collector (ADR 0098)';
COMMENT ON COLUMN request_event.app_version IS
    'Version of the application that served the request; NULL when the collector did not send one (ADR 0090)';
COMMENT ON COLUMN request_event.failed IS
    'Response of 500 or above, or a run that ended with an exception; NULL when the collector did not say (ADR 0113)';
COMMENT ON COLUMN request_event.http_status IS 'Status of the response; NULL for background work (ADR 0113)';
COMMENT ON COLUMN request_event.attempt IS 'Attempt of a Temporal activity, from 1; NULL for other work (ADR 0113)';
COMMENT ON COLUMN request_event.waited_ns IS
    'Time the attempt of a Temporal activity waited in its task queue; NULL if not known (ADR 0113)';

CREATE TABLE endpoint_hourly (
    project_id      bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    hour            timestamptz NOT NULL,
    endpoint_id     bigint      NOT NULL,
    source          varchar(20) NOT NULL CHECK (source IN ('APPLICATION', 'TESTS')),
    duration_bucket smallint    NOT NULL CHECK (duration_bucket >= -1),
    requests        bigint      NOT NULL CHECK (requests >= 0),
    duration_ns     bigint      NOT NULL CHECK (duration_ns >= 0),
    database_ns     bigint      NOT NULL CHECK (database_ns >= 0),
    statement_count bigint      NOT NULL CHECK (statement_count >= 0),
    min_duration_ns bigint,
    max_duration_ns bigint,
    -- V54, ADR 0113
    outcomes        bigint      NOT NULL DEFAULT 0,
    failed          bigint      NOT NULL DEFAULT 0,
    retried         bigint      NOT NULL DEFAULT 0,
    waits           bigint      NOT NULL DEFAULT 0,
    waited_ns       bigint      NOT NULL DEFAULT 0,
    CONSTRAINT endpoint_hourly_outcomes_ck CHECK (outcomes BETWEEN 0 AND requests AND failed BETWEEN 0 AND outcomes
        AND retried BETWEEN 0 AND outcomes AND waits BETWEEN 0 AND outcomes AND waited_ns >= 0),
    PRIMARY KEY (project_id, hour, endpoint_id, source, duration_bucket),
    CONSTRAINT endpoint_hourly_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id),
    CONSTRAINT endpoint_hourly_measured_ck CHECK ((duration_bucket = -1) = (min_duration_ns IS NULL)
        AND (min_duration_ns IS NULL) = (max_duration_ns IS NULL))
);
COMMENT ON TABLE endpoint_hourly IS
    'Totals of request_event per hour, endpoint, source and duration bucket (ADR 0076), so that long periods read fast';
COMMENT ON COLUMN endpoint_hourly.duration_bucket IS 'duration_bucket(duration_ns) of the requests; -1 = not measured';

COMMENT ON COLUMN endpoint_hourly.outcomes IS 'Requests whose outcome is known (ADR 0113)';
COMMENT ON COLUMN endpoint_hourly.retried IS 'Runs that were not the first attempt (ADR 0113)';
COMMENT ON COLUMN endpoint_hourly.waits IS 'Runs whose waiting time is known; waited_ns is the sum over these (ADR 0113)';

-- unread messages of the Kafka topics (V54, ADR 0113)
CREATE TABLE kafka_lag (
    project_id     bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    consumer_group varchar(500) NOT NULL CHECK (btrim(consumer_group) <> ''),
    topic          varchar(500) NOT NULL CHECK (btrim(topic) <> ''),
    messages       bigint       NOT NULL CHECK (messages >= 0),
    reported_at    timestamptz  NOT NULL,
    PRIMARY KEY (project_id, consumer_group, topic)
);
COMMENT ON TABLE kafka_lag IS
    'Messages of a Kafka topic that a consumer group of the application has not read, last reading only (ADR 0113)';
COMMENT ON COLUMN kafka_lag.messages IS 'Over the partitions of the instance that reported last';

-- the same per query (V53, ADR 0112)
CREATE TABLE query_hourly (
    id               bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id       bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    hour             timestamptz NOT NULL,
    fingerprint_id   bigint      NOT NULL,
    endpoint_id      bigint,     -- NULL = outside a request or run
    code_location_id bigint,     -- NULL = no application frame found
    source           varchar(20) NOT NULL CHECK (source IN ('APPLICATION', 'TESTS')),
    duration_bucket  smallint    NOT NULL CHECK (duration_bucket >= 0),
    executions       bigint      NOT NULL CHECK (executions > 0),
    failed           bigint      NOT NULL CHECK (failed BETWEEN 0 AND executions),
    duration_ns      bigint      NOT NULL CHECK (duration_ns >= 0),
    min_duration_ns  bigint      NOT NULL,
    max_duration_ns  bigint      NOT NULL,
    rows_read        bigint      NOT NULL CHECK (rows_read >= 0),
    rows_counted     bigint      NOT NULL CHECK (rows_counted BETWEEN 0 AND executions),
    CONSTRAINT query_hourly_uq UNIQUE NULLS NOT DISTINCT
        (project_id, hour, fingerprint_id, endpoint_id, code_location_id, source, duration_bucket),
    CONSTRAINT query_hourly_fingerprint_fk FOREIGN KEY (fingerprint_id, project_id)
        REFERENCES query_fingerprint (id, project_id) ON DELETE CASCADE,
    CONSTRAINT query_hourly_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id),
    CONSTRAINT query_hourly_location_fk FOREIGN KEY (code_location_id, project_id)
        REFERENCES code_location (id, project_id),
    CONSTRAINT query_hourly_times_ck CHECK (min_duration_ns BETWEEN 0 AND max_duration_ns)
);
COMMENT ON TABLE query_hourly IS
    'Totals of statement_event per hour, query, endpoint, place in the code, source and duration bucket (ADR 0112)';
COMMENT ON COLUMN query_hourly.duration_bucket IS 'duration_bucket(duration_ns) of the executions';
COMMENT ON COLUMN query_hourly.rows_counted IS 'Executions whose rows were counted; rows_read is the sum over these';

-- Fix plan of a project (V41, ADR 0091)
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
    -- time a connection was kept, only for a held connection (V45, ADR 0098)
    before_runs             bigint,
    before_long_holds       bigint,
    before_held_median_ns   bigint,
    before_held_max_ns      bigint,
    -- what the requests showed when the fix was first seen to work (V52, ADR 0107)
    fixed_at                timestamptz,
    after_requests          bigint,
    after_statements        bigint,
    after_executions        bigint,
    after_duration_ns       bigint,
    after_held_median_ns    bigint,
    after_held_max_ns       bigint,
    CONSTRAINT fix_plan_item_code_changed_ck CHECK (code_changed_at IS NOT NULL OR code_changed_by_user_id IS NULL),
    CONSTRAINT fix_plan_item_held_ck CHECK (
        num_nonnulls(before_runs, before_long_holds, before_held_median_ns, before_held_max_ns) IN (0, 4)
        AND before_long_holds BETWEEN 0 AND before_runs
        AND before_held_median_ns BETWEEN 0 AND before_held_max_ns),
    CONSTRAINT fix_plan_item_fixed_ck CHECK (
        CASE WHEN fixed_at IS NULL
             THEN num_nonnulls(after_requests, after_statements, after_executions, after_duration_ns,
                               after_held_median_ns, after_held_max_ns) = 0
             ELSE code_changed_at IS NOT NULL
                  AND num_nulls(after_requests, after_statements, after_executions, after_duration_ns) = 0
                  AND num_nonnulls(after_held_median_ns, after_held_max_ns) IN (0, 2) END)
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
COMMENT ON COLUMN fix_plan_item.before_runs IS
    'Only for a held connection (ADR 0098): runs of the endpoint in the 24 hours before the fix was added';
COMMENT ON COLUMN fix_plan_item.before_long_holds IS 'Runs among them that kept a connection for 1 s or longer';
COMMENT ON COLUMN fix_plan_item.before_held_median_ns IS 'Median time these runs kept a connection; 0 = below 0.1 s';
COMMENT ON COLUMN fix_plan_item.before_held_max_ns IS 'Longest time one of these runs kept a connection';
COMMENT ON COLUMN fix_plan_item.fixed_at IS 'When the fix was first seen to work live (ADR 0107)';
COMMENT ON COLUMN fix_plan_item.after_requests IS
    'Requests of the endpoint since the change of the code, counted at fixed_at; 0 when no request can show the fix';
COMMENT ON COLUMN fix_plan_item.after_statements IS 'All statements of these requests';
COMMENT ON COLUMN fix_plan_item.after_executions IS 'Executions of the problem''s statement in these requests';
COMMENT ON COLUMN fix_plan_item.after_duration_ns IS 'Database time of the problem''s statement in these requests';
COMMENT ON COLUMN fix_plan_item.after_held_median_ns IS
    'Only for a held connection: median time these requests kept a connection';
COMMENT ON COLUMN fix_plan_item.after_held_max_ns IS 'Longest time one of these requests kept a connection';
-- "Create pull request" of the fix plan (V42, ADR 0092)
CREATE TABLE repository_connection (
    project_id           bigint       PRIMARY KEY REFERENCES project (id) ON DELETE CASCADE,
    repository           varchar(140) NOT NULL CHECK (repository ~ '^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$'),
    base_branch          varchar(255) NOT NULL CHECK (btrim(base_branch) <> ''),
    token_encrypted      bytea,
    workflow_found       boolean      NOT NULL,
    connected_at         timestamptz  NOT NULL DEFAULT now(),
    connected_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    installation_id      bigint,
    workflow_pull_number integer      CHECK (workflow_pull_number > 0),
    workflow_pull_url    varchar(500),
    CONSTRAINT repository_connection_access_ck CHECK ((token_encrypted IS NULL) <> (installation_id IS NULL)),
    CONSTRAINT repository_connection_workflow_pull_ck
        CHECK ((workflow_pull_number IS NULL) = (workflow_pull_url IS NULL))
);
COMMENT ON TABLE repository_connection IS 'GitHub repository in which qopt opens pull requests (ADR 0092)';
COMMENT ON COLUMN repository_connection.token_encrypted IS
    'GitHub token, AES-256-GCM: 12-byte nonce then ciphertext and tag; the key is in the environment of qopt-api only';
COMMENT ON COLUMN repository_connection.workflow_found IS
    'The default branch had .github/workflows/qopt-fix.yml at the last look';
COMMENT ON COLUMN repository_connection.installation_id IS
    'Installation of the GitHub App; NULL for a connection with a token of a person (ADR 0102)';
COMMENT ON COLUMN repository_connection.workflow_pull_number IS
    'Open pull request that adds or changes the workflow; NULL when there is none';

-- GitHub App of the platform (V48, ADR 0102)
CREATE TABLE github_app (
    id                      smallint     PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    app_id                  bigint       NOT NULL CHECK (app_id > 0),
    slug                    varchar(100) NOT NULL CHECK (slug ~ '^[a-z0-9-]+$'),
    client_id               varchar(100) NOT NULL CHECK (client_id ~ '^[A-Za-z0-9._-]+$'),
    client_secret_encrypted bytea        NOT NULL,
    private_key_encrypted   bytea        NOT NULL,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    created_by_user_id      bigint       REFERENCES user_account (id) ON DELETE SET NULL
);
COMMENT ON TABLE github_app IS 'GitHub App through which qopt reaches repositories, one row at most (ADR 0102)';
COMMENT ON COLUMN github_app.slug IS 'Name in the addresses of GitHub; the App acts as the user slug[bot]';
COMMENT ON COLUMN github_app.client_secret_encrypted IS
    'AES-256-GCM: 12-byte nonce then ciphertext and tag; the key is in the environment of qopt-api only';
COMMENT ON COLUMN github_app.private_key_encrypted IS 'Private key of the App, encrypted like client_secret_encrypted';

CREATE TABLE fix_pull_request (
    id                 bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    repository         varchar(140) NOT NULL,
    base_branch        varchar(255) NOT NULL,
    branch             varchar(255),
    status             varchar(20)  NOT NULL DEFAULT 'RUNNING'
        CHECK (status IN ('RUNNING', 'OPEN', 'MERGED', 'CLOSED', 'FAILED')),
    failure            varchar(30)
        CHECK (failure IN ('NO_ACCESS', 'WORKFLOW_MISSING', 'RUN_FAILED', 'NOT_OPENED', 'GITHUB_UNAVAILABLE')),
    checks             varchar(20)  NOT NULL DEFAULT 'NONE' CHECK (checks IN ('NONE', 'RUNNING', 'PASSED', 'FAILED')),
    run_id             bigint,
    number             integer      CHECK (number > 0),
    url                varchar(500),
    started_at         timestamptz  NOT NULL DEFAULT now(),
    started_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    looked_at          timestamptz  NOT NULL DEFAULT now(),
    finished_at        timestamptz,
    CONSTRAINT fix_pull_request_failure_ck CHECK ((status = 'FAILED') = (failure IS NOT NULL)),
    CONSTRAINT fix_pull_request_finished_ck CHECK ((status IN ('RUNNING', 'OPEN')) = (finished_at IS NULL)),
    CONSTRAINT fix_pull_request_number_ck CHECK (number IS NOT NULL OR status IN ('RUNNING', 'FAILED'))
);
CREATE UNIQUE INDEX fix_pull_request_active_uq ON fix_pull_request (project_id) WHERE finished_at IS NULL;
CREATE INDEX fix_pull_request_project_idx ON fix_pull_request (project_id, id);
COMMENT ON TABLE fix_pull_request IS
    'Changes of the code started from the fix plan, at most one unfinished per project (ADR 0092)';
COMMENT ON COLUMN fix_pull_request.status IS
    'RUNNING = Claude Code changes the code in GitHub Actions; then the state of the pull request; FAILED = there is none';
COMMENT ON COLUMN fix_pull_request.url IS 'The pull request, or the workflow run before there is one';
COMMENT ON COLUMN fix_pull_request.looked_at IS 'When qopt last asked GitHub; it asks only while somebody reads the plan';

CREATE TABLE fix_pull_request_item (
    pull_request_id  bigint NOT NULL REFERENCES fix_pull_request (id) ON DELETE CASCADE,
    fix_plan_item_id bigint NOT NULL REFERENCES fix_plan_item (id) ON DELETE CASCADE,
    PRIMARY KEY (pull_request_id, fix_plan_item_id)
);
CREATE INDEX fix_pull_request_item_fix_idx ON fix_pull_request_item (fix_plan_item_id);
COMMENT ON TABLE fix_pull_request_item IS 'Fixes of the plan that a pull request puts into the code (ADR 0092)';
