-- ADR 0078: a database copy can be uploaded through the web interface, and its file can be deleted.
-- Security checklist (docs/database/security.md section 3):
--   1. Not evidence, but verification_run refers to the row: the row stays, only file_deleted_at is set.
--   2. No personal data in the new columns.
--   3. No function.
--   4. svc_api updates file_deleted_at only; svc_worker keeps SELECT; svc_ingest nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

ALTER TABLE database_snapshot
    ADD COLUMN stored_name     varchar(60) CHECK (stored_name ~ '^[0-9a-f-]{36}\.dump$'),
    ADD COLUMN file_deleted_at timestamptz;

COMMENT ON COLUMN database_snapshot.stored_name IS
    'Name of an uploaded file in the upload folder; NULL for a file of the server folder (ADR 0078)';
COMMENT ON COLUMN database_snapshot.file_deleted_at IS
    'When the copy was deleted; the row stays for the results of its verifications. NULL = usable';

-- a deleted copy may be added again
ALTER TABLE database_snapshot DROP CONSTRAINT database_snapshot_file_uq;
CREATE UNIQUE INDEX database_snapshot_file_uq ON database_snapshot (project_id, file_sha256)
    WHERE file_deleted_at IS NULL;
-- the constraint's index also served the foreign key to project; the partial one cannot
CREATE INDEX database_snapshot_project_idx ON database_snapshot (project_id);

GRANT UPDATE (file_deleted_at) ON database_snapshot TO svc_api;
