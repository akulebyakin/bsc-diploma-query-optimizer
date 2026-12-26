-- ADR 0091: results of tests that ran two versions of an application under equal conditions. The command line of
-- qopt-compare sends them; the page "Versions" shows them and lists the work that uses a changed query untested.
-- Security checklist (docs/database/security.md section 3):
--   1. Append-only evidence: svc_ingest SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data: versions, names of work and fields, figures and SQL without values. app_read reads it.
--   3. No function.
--   4. svc_ingest writes it, svc_api reads it; svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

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
    'One scenario that two versions of an application ran under equal conditions, sent by qopt-compare (ADR 0091)';
COMMENT ON COLUMN version_test.measure IS 'Name of the measured work, as endpoint.name';
COMMENT ON COLUMN version_test.changed_fingerprints IS
    'query_fingerprint.fingerprint of the statements that one version sends more often than the other';
COMMENT ON COLUMN version_test.report IS 'The VersionTestReport of qopt-protocol as received; no result and no value';

GRANT SELECT, INSERT ON version_test TO svc_ingest;
GRANT SELECT ON version_test TO svc_api;
