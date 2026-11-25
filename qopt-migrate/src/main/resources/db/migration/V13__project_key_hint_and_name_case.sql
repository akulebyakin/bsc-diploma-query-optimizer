-- Issue #62 (SCR-02 to SCR-04):
-- 1. Project names are unique without regard to letter case (ERR-03): "PetClinic" and "petclinic" are one name.
-- 2. The connection screen shows which access key is in use: its last 4 characters and when it was created. The key
--    itself is still never stored (ADR 0007); 4 of 43 base64url characters leave 234 random bits unknown.
-- Checklist of docs/database/security.md section 3: no new table; token_hint is part of a secret, so app_read gets no
-- SELECT on it (its column grants on project stay as they are); app_write keeps its table-level rights.

ALTER TABLE project DROP CONSTRAINT project_name_uq;
CREATE UNIQUE INDEX project_name_lower_uq ON project (lower(name));

ALTER TABLE project ADD COLUMN token_hint char(4) CHECK (token_hint ~ '^[A-Za-z0-9_-]{4}$');
ALTER TABLE project ADD COLUMN token_created_at timestamptz;
UPDATE project SET token_created_at = created_at;
ALTER TABLE project ALTER COLUMN token_created_at SET DEFAULT now();
ALTER TABLE project ALTER COLUMN token_created_at SET NOT NULL;
COMMENT ON COLUMN project.token_hint IS 'Last 4 characters of the current access key, shown masked; NULL for keys created before V13';
COMMENT ON COLUMN project.token_created_at IS 'When the current access key was created';
