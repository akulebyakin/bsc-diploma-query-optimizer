-- ADR 0057: the collector sends the JPA mapping of the application once after start (entities, tables, id
-- generators, fetch of associations, selected Hibernate settings, Open Session in View). The worker reads the newest
-- report of a project in every analysis and links it to the trace (mapping checks, docs/checks/README.md).
-- Security checklist (docs/database/security.md section 3):
--   1. Append-only evidence: svc_ingest SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data or secrets: entity, attribute, table and sequence names and the values of six fixed
--      Hibernate settings (MappingReport.SETTINGS; the ingest rejects any other key). app_read reads it.
--   3. No function.
--   4. svc_ingest writes it, svc_worker reads it; svc_api nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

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
    'JPA mapping and selected Hibernate settings of an application, sent by the collector after start (ADR 0057)';
COMMENT ON COLUMN mapping_report.report IS 'The MappingReport of qopt-protocol as received; names and settings only';

GRANT SELECT, INSERT ON mapping_report TO svc_ingest;
GRANT SELECT ON mapping_report TO svc_worker;
