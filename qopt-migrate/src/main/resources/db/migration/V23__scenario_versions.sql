-- T2 stage 2 of PLAN.md "Next engineering phase" (ADR 0026, ADR 0042): stored versions of a suggestion's verification
-- scenario, and the version a verification ran. A version is never changed; an edit is a new version.
-- Security checklist (docs/database/security.md section 3):
--   1. Append-only: svc_api SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data or secrets: the document holds SQL with placeholders, parameter shapes, values a user typed
--      for a parameter (fixedValues, e.g. a page size) and run settings; the creator is a user id, shown only through
--      the masked view. app_read reads it.
--   3. No function.
--   4. svc_api writes it (a user stores a version), svc_worker reads it (it runs a version); svc_ingest nothing.
--      verification_run.scenario_version_id is inserted by svc_api (whole-row INSERT of V14) and read by svc_worker.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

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

ALTER TABLE verification_run ADD COLUMN scenario_version_id bigint;
ALTER TABLE verification_run ADD CONSTRAINT verification_run_scenario_version_fk
    FOREIGN KEY (scenario_version_id, recommendation_id) REFERENCES scenario_version (id, recommendation_id);
CREATE INDEX verification_run_scenario_version_idx ON verification_run (scenario_version_id)
    WHERE scenario_version_id IS NOT NULL;

GRANT SELECT, INSERT ON scenario_version TO svc_api;
GRANT SELECT ON scenario_version TO svc_worker;
