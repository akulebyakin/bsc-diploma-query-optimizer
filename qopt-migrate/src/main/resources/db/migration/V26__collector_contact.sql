-- ADR 0060: the platform shows whether a project's application is connected (Live, Idle, No data, Wrong key,
-- Not connected). qopt-ingest records the last contact of the collector (any accepted batch, including the empty
-- heartbeat batch) and the last batch with statements; qopt-api keeps the digest of the replaced key so that ingest can
-- tell an application that still sends the old key from random requests.
-- Security checklist (docs/database/security.md section 3):
--   1. Operational data, updated in place; not evidence.
--   2. Secret: previous_token_sha256 (digest of a replaced key). app_read gets every column except it.
--   3. No function.
--   4. svc_ingest reads and writes the contact columns; svc_api reads the row and writes the replaced key;
--      svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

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

-- projects that already received data keep their state
INSERT INTO collector_contact (project_id, last_seen_at, last_data_at)
SELECT project_id, max(received_at), max(received_at) FILTER (WHERE statement_count > 0)
  FROM ingest_batch
 GROUP BY project_id;

REVOKE SELECT ON collector_contact FROM app_read;
GRANT SELECT (project_id, last_seen_at, last_data_at, previous_token_hint, last_rejected_at, rejected_count)
    ON collector_contact TO app_read;
GRANT SELECT, INSERT, UPDATE (last_seen_at, last_data_at, last_rejected_at, rejected_count)
    ON collector_contact TO svc_ingest;
GRANT SELECT, INSERT, UPDATE (previous_token_sha256, previous_token_hint, last_rejected_at, rejected_count)
    ON collector_contact TO svc_api;
