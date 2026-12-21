-- ADR 0066, method W: a WRITE_ONE_BY_ONE problem (check C05) gets a BATCH_WRITE suggestion that the verification
-- replays on the database copy: the same rows written one statement each and as one JDBC batch, every run rolled
-- back. Amends ADR 0032 for this kind only.
-- Security checklist (docs/database/security.md section 3):
--   1. Like the other recommendation detail tables: svc_worker SELECT, INSERT, UPDATE; svc_api SELECT.
--   2. No personal data or secrets: a row count.
--   3. The detail-type trigger of V10 checks the kind; no new function.
--   4. svc_worker writes it, svc_api reads it; svc_ingest nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE batch_write_recommendation (
    recommendation_id bigint  PRIMARY KEY REFERENCES recommendation (id) ON DELETE CASCADE,
    batch_rows        integer NOT NULL CHECK (batch_rows >= 2)
);
COMMENT ON TABLE batch_write_recommendation IS
    'Send one request''s single-row writes as one JDBC batch (ADR 0066); one-to-one with recommendation';
COMMENT ON COLUMN batch_write_recommendation.batch_rows IS
    'Rows one request writes (largest repeat in a request); the verification writes this many';
CREATE TRIGGER batch_write_recommendation_kind BEFORE INSERT OR UPDATE ON batch_write_recommendation
    FOR EACH ROW EXECUTE FUNCTION trg_check_detail_type('BATCH_WRITE');

GRANT SELECT, INSERT, UPDATE ON batch_write_recommendation TO svc_worker;
GRANT SELECT ON batch_write_recommendation TO svc_api;
