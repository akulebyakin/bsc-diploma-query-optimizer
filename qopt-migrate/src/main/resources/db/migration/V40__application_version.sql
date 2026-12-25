-- ADR 0090: two versions of an application are compared by the version that the collector sends with each batch.
-- Security checklist (docs/database/security.md section 3):
--   1. No new table; app_version is written once with the request.
--   2. No personal data: a version or commit of the application.
--   3. No function.
--   4. svc_ingest writes it with the request (table-wide INSERT), svc_api reads it (table-wide SELECT).
--   5./6. docs/database/sql and the data dictionary change with this migration; no right changes.

ALTER TABLE request_event ADD COLUMN app_version varchar(100) CHECK (btrim(app_version) <> '');
COMMENT ON COLUMN request_event.app_version IS
    'Version of the application that served the request; NULL when the collector did not send one (ADR 0090)';

-- the runs of one version, per endpoint
CREATE INDEX request_event_version_idx ON request_event (project_id, app_version, endpoint_id)
    WHERE app_version IS NOT NULL;
