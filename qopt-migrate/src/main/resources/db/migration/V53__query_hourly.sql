-- ADR 0112: figures per query for the Live page. qopt-ingest adds the statements of a batch to hourly totals per query,
-- as endpoint_hourly does for requests (V34), so that a day or "all time" reads totals instead of every statement.
-- Security checklist (docs/database/security.md section 3):
--   1. query_hourly is a sum of statement_event and is updated in place; no other table changes its rules.
--   2. No personal data: references, times and counts; no SQL text and no parameter.
--   3. rebuild_query_hourly is executable by its owner only.
--   4. svc_ingest reads and writes, svc_api reads, svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

-- what the application ran for: until now known for its requests only
ALTER TABLE ingest_batch ADD COLUMN source varchar(20) NOT NULL DEFAULT 'APPLICATION'
    CONSTRAINT ingest_batch_source_ck CHECK (source IN ('APPLICATION', 'TESTS'));
COMMENT ON COLUMN ingest_batch.source IS 'What the application ran for: APPLICATION (normal run) or TESTS (ADR 0112)';
UPDATE ingest_batch b SET source = 'TESTS'
  FROM (SELECT s.batch_id
          FROM request_event r
          JOIN statement_event s ON s.project_id = r.project_id AND s.request_id = r.request_id
         GROUP BY s.batch_id
        HAVING bool_and(r.source = 'TESTS')) AS t
 WHERE b.id = t.batch_id;

CREATE TABLE query_hourly (
    id               bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id       bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    hour             timestamptz NOT NULL,
    fingerprint_id   bigint      NOT NULL,
    endpoint_id      bigint,     -- NULL = outside a request or run
    code_location_id bigint,     -- NULL = no application frame found
    source           varchar(20) NOT NULL CHECK (source IN ('APPLICATION', 'TESTS')),
    duration_bucket  smallint    NOT NULL CHECK (duration_bucket >= 0),
    executions       bigint      NOT NULL CHECK (executions > 0),
    failed           bigint      NOT NULL CHECK (failed BETWEEN 0 AND executions),
    duration_ns      bigint      NOT NULL CHECK (duration_ns >= 0),
    min_duration_ns  bigint      NOT NULL,
    max_duration_ns  bigint      NOT NULL,
    rows_read        bigint      NOT NULL CHECK (rows_read >= 0),
    rows_counted     bigint      NOT NULL CHECK (rows_counted BETWEEN 0 AND executions),
    CONSTRAINT query_hourly_uq UNIQUE NULLS NOT DISTINCT
        (project_id, hour, fingerprint_id, endpoint_id, code_location_id, source, duration_bucket),
    CONSTRAINT query_hourly_fingerprint_fk FOREIGN KEY (fingerprint_id, project_id)
        REFERENCES query_fingerprint (id, project_id) ON DELETE CASCADE,
    CONSTRAINT query_hourly_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id),
    CONSTRAINT query_hourly_location_fk FOREIGN KEY (code_location_id, project_id)
        REFERENCES code_location (id, project_id),
    CONSTRAINT query_hourly_times_ck CHECK (min_duration_ns BETWEEN 0 AND max_duration_ns)
);
COMMENT ON TABLE query_hourly IS
    'Totals of statement_event per hour, query, endpoint, place in the code, source and duration bucket (ADR 0112)';
COMMENT ON COLUMN query_hourly.duration_bucket IS 'duration_bucket(duration_ns) of the executions';
COMMENT ON COLUMN query_hourly.rows_counted IS 'Executions whose rows were counted; rows_read is the sum over these';

CREATE FUNCTION rebuild_query_hourly(p_project_id bigint) RETURNS void
    LANGUAGE sql SET search_path = public, pg_temp
AS $$
    DELETE FROM query_hourly WHERE project_id = p_project_id;
    INSERT INTO query_hourly (project_id, hour, fingerprint_id, endpoint_id, code_location_id, source, duration_bucket,
                              executions, failed, duration_ns, min_duration_ns, max_duration_ns, rows_read, rows_counted)
    SELECT s.project_id, date_trunc('hour', s.started_at, 'UTC') AS hour, t.fingerprint_id, s.endpoint_id,
           s.code_location_id, coalesce(r.source, b.source), duration_bucket(s.duration_ns) AS bucket, count(*),
           count(*) FILTER (WHERE NOT s.success), sum(s.duration_ns), min(s.duration_ns), max(s.duration_ns),
           coalesce(sum(s.rows_read), 0), count(s.rows_read)
      FROM statement_event s
      JOIN statement_text t ON t.id = s.statement_text_id
      JOIN ingest_batch b ON b.id = s.batch_id
      LEFT JOIN request_event r ON r.project_id = s.project_id AND r.request_id = s.request_id
     WHERE s.project_id = p_project_id
     GROUP BY s.project_id, hour, t.fingerprint_id, s.endpoint_id, s.code_location_id,
              coalesce(r.source, b.source), bucket;
$$;
COMMENT ON FUNCTION rebuild_query_hourly(bigint) IS
    'Computes query_hourly of a project again from statement_event; for migrations and scripts of the owner only';
SELECT rebuild_query_hourly(id) FROM project;

GRANT SELECT, INSERT, UPDATE (executions, failed, duration_ns, min_duration_ns, max_duration_ns, rows_read, rows_counted)
    ON query_hourly TO svc_ingest;
GRANT SELECT ON query_hourly TO svc_api;
