-- PLAN.md Phase 2a step 6: raw collected data as received from the collector (qopt-protocol, version 1).
-- No bind values exist in the contract; params holds parameter shapes only (US1.4, NFR4).
-- Fingerprints and detection results are added by later migrations.

CREATE TABLE ingest_batch (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id        bigint       NOT NULL REFERENCES project (id),
    received_at       timestamptz  NOT NULL,
    sent_at           timestamptz  NOT NULL,
    protocol_version  integer      NOT NULL,
    app_name          varchar(200) NOT NULL,
    collector_version varchar(50)  NOT NULL,
    dropped_events    bigint       NOT NULL CHECK (dropped_events >= 0),
    statement_count   integer      NOT NULL CHECK (statement_count >= 0)
);

CREATE INDEX ingest_batch_project_received_idx ON ingest_batch (project_id, received_at);

CREATE TABLE statement_event (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id      bigint       NOT NULL REFERENCES project (id),
    batch_id        bigint       NOT NULL REFERENCES ingest_batch (id),
    request_id      varchar(100),
    endpoint        varchar(500),
    started_at      timestamptz  NOT NULL,
    duration_ns     bigint       NOT NULL CHECK (duration_ns >= 0),
    normalized_sql  text         NOT NULL,
    params          jsonb        NOT NULL,
    location_class  varchar(500),
    location_method varchar(200),
    location_line   integer      CHECK (location_line >= -1),
    batch_size      integer      NOT NULL CHECK (batch_size >= 1),
    success         boolean      NOT NULL
);

-- statements of one request (N+1 detection groups by request) and of one endpoint (problem list)
CREATE INDEX statement_event_project_request_idx ON statement_event (project_id, request_id);
CREATE INDEX statement_event_project_endpoint_idx ON statement_event (project_id, endpoint);
CREATE INDEX statement_event_batch_idx ON statement_event (batch_id);
