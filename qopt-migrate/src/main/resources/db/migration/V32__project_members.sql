-- ADR 0073: a project is visible to its owner (project.created_by_user_id), its members and administrators only.
-- Security checklist (docs/database/security.md section 3):
--   1. Not evidence: svc_api adds and removes members, nobody updates a row.
--   2. No personal data: account ids only, so app_read keeps its default SELECT.
--   3. No function.
--   4. svc_api only; svc_ingest and svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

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

-- the shared demo account of the experts keeps the demo projects (docs/demo-account.md); no row on other servers
INSERT INTO project_member (project_id, user_id)
SELECT p.id, u.id
  FROM project p
  JOIN user_account u ON lower(u.email) = 'demo@qopt.kulebiakin.com'
 WHERE p.name IN ('petclinic-demo', 'orders-service', 'empty-project', 'live-demo');

GRANT SELECT, INSERT, DELETE ON project_member TO svc_api;
