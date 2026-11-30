-- Defect E2E-6 (docs/testing/e2e-petclinic-2026-11-27/README.md section 6; ADR 0034): the same index was proposed
-- once per full-scan problem, so every copy had to be verified and decided on its own and the copies drifted apart.
-- From now on one CREATE_INDEX recommendation per project and DDL addresses several problems:
--   * recommendation.problem_id is the primary problem (its statement is before_sql, the one a verification replays);
--   * recommendation_problem links the further problems; the worker adds links, nothing updates or deletes them;
--   * the key of a CREATE_INDEX recommendation is sha256('CREATE_INDEX' || E'\n' || index DDL), without the problem key;
--   * existing copies are merged: one survivor per project and DDL, the others point to it with merged_into_id and
--     are kept, because their verifications, measurements and status history are evidence.
-- Security checklist (docs/database/security.md section 3):
--   1. recommendation_problem is append-only: svc_worker SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data: app_read reads it (default privileges).
--   3. No function.
--   4. svc_worker writes links, svc_api reads them; svc_ingest nothing.
--      merged_into_id is set only here: svc_worker's table-wide UPDATE on recommendation becomes column UPDATE on the
--      columns its upsert and its status change write (problem_id, summary, before_sql, status).
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE recommendation_problem (
    recommendation_id bigint      NOT NULL,
    problem_id        bigint      NOT NULL,
    project_id        bigint      NOT NULL,
    linked_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT recommendation_problem_pk PRIMARY KEY (recommendation_id, problem_id),
    CONSTRAINT recommendation_problem_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE,
    CONSTRAINT recommendation_problem_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE
);
CREATE INDEX recommendation_problem_problem_idx ON recommendation_problem (problem_id);
COMMENT ON TABLE recommendation_problem IS
    'Further problems one recommendation addresses besides its primary problem (ADR 0034); append-only';

ALTER TABLE recommendation ADD COLUMN merged_into_id bigint;
ALTER TABLE recommendation ADD CONSTRAINT recommendation_merged_into_fk FOREIGN KEY (merged_into_id, project_id)
    REFERENCES recommendation (id, project_id);
ALTER TABLE recommendation ADD CONSTRAINT recommendation_merged_into_other CHECK (merged_into_id <> id);
COMMENT ON COLUMN recommendation.merged_into_id IS
    'Survivor this duplicate index recommendation was merged into by V20 (ADR 0034); NULL for a current recommendation';

-- Merge the existing copies. Survivor per project and DDL: a decided recommendation (latest decision first), then a
-- verified one, then the oldest.
CREATE TABLE v20_groups AS
SELECT r.id,
       r.project_id,
       r.problem_id,
       first_value(r.id) OVER w AS survivor_id
  FROM recommendation r
  JOIN index_recommendation i ON i.recommendation_id = r.id
WINDOW w AS (PARTITION BY r.project_id, i.index_ddl
             ORDER BY CASE r.status WHEN 'ACCEPTED' THEN 0 WHEN 'REJECTED' THEN 0 WHEN 'VERIFIED' THEN 1 ELSE 2 END,
                      CASE WHEN r.status IN ('ACCEPTED', 'REJECTED')
                           THEN (SELECT max(h.changed_at) FROM recommendation_status_history h
                                  WHERE h.recommendation_id = r.id) END DESC NULLS LAST,
                      r.id);

INSERT INTO recommendation_problem (recommendation_id, problem_id, project_id)
SELECT DISTINCT g.survivor_id, g.problem_id, g.project_id
  FROM v20_groups g
 WHERE g.id <> g.survivor_id
   AND g.problem_id <> (SELECT s.problem_id FROM recommendation s WHERE s.id = g.survivor_id);

UPDATE recommendation r
   SET merged_into_id = g.survivor_id
  FROM v20_groups g
 WHERE g.id = r.id AND g.id <> g.survivor_id;

-- The surviving (and every single) CREATE_INDEX recommendation gets the key the worker computes from now on.
UPDATE recommendation r
   SET recommendation_key = encode(sha256(convert_to('CREATE_INDEX' || E'\n' || i.index_ddl, 'UTF8')), 'hex')
  FROM index_recommendation i
 WHERE i.recommendation_id = r.id AND r.merged_into_id IS NULL;

DROP TABLE v20_groups;

-- The overview gets the new column at the end (CREATE OR REPLACE keeps the columns before it).
CREATE OR REPLACE VIEW v_recommendation_overview AS
SELECT r.id AS recommendation_id,
       r.project_id,
       r.problem_id,
       p.type AS problem_type,
       r.kind,
       r.status,
       r.origin,
       r.summary,
       lv.verification_run_id,
       lv.verification_status,
       lv.verdict,
       lv.requested_by,
       r.merged_into_id
  FROM recommendation r
  JOIN problem p ON p.id = r.problem_id
  LEFT JOIN LATERAL (
        SELECT v.id AS verification_run_id, v.status AS verification_status, d.verdict,
               mask_full_name(u.full_name) AS requested_by
          FROM verification_run v
          LEFT JOIN verification_verdict d ON d.verification_run_id = v.id
          LEFT JOIN user_account u ON u.id = v.requested_by_user_id
         WHERE v.recommendation_id = r.id
         ORDER BY v.requested_at DESC, v.id DESC
         LIMIT 1) lv ON true;

GRANT SELECT, INSERT ON recommendation_problem TO svc_worker;
GRANT SELECT ON recommendation_problem TO svc_api;

REVOKE UPDATE ON recommendation FROM svc_worker;
GRANT UPDATE (problem_id, summary, before_sql, status) ON recommendation TO svc_worker;
