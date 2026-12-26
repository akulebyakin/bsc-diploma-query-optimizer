-- ADR 0076: response times per endpoint for the Live page. The collector reports every HTTP request with its total time,
-- its time in the database and what the application ran for (normal run or tests); qopt-ingest stores the request and
-- adds it to hourly totals, so that "all time" reads a few rows per hour instead of every request.
-- Security checklist (docs/database/security.md section 3):
--   1. request_event is written once; ingest may only add database time of an unmeasured request that an old collector
--      split over two batches. endpoint_hourly is a sum of it and is updated in place.
--   2. No personal data: route patterns, times and counts; no URL, user or parameter.
--   3. duration_bucket is executable by svc_ingest and svc_api, rebuild_endpoint_hourly by its owner only.
--   4. svc_ingest reads and writes, svc_api reads, svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE request_event (
    project_id      bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    request_id      varchar(100) NOT NULL CHECK (btrim(request_id) <> ''),
    endpoint_id     bigint       NOT NULL,
    source          varchar(20)  NOT NULL CHECK (source IN ('APPLICATION', 'TESTS')),
    started_at      timestamptz  NOT NULL,
    duration_ns     bigint       CHECK (duration_ns >= 0),  -- NULL = not measured (collector before ADR 0076)
    database_ns     bigint       NOT NULL CHECK (database_ns >= 0),
    statement_count integer      NOT NULL CHECK (statement_count >= 0),
    PRIMARY KEY (project_id, request_id),
    CONSTRAINT request_event_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id)
);
CREATE INDEX request_event_project_started_idx ON request_event (project_id, started_at);
COMMENT ON TABLE request_event IS 'One HTTP request of the application with its time in the database (ADR 0076)';
COMMENT ON COLUMN request_event.duration_ns IS
    'Time of the whole request; NULL when the collector did not measure it (before ADR 0076)';

CREATE TABLE endpoint_hourly (
    project_id      bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    hour            timestamptz NOT NULL,
    endpoint_id     bigint      NOT NULL,
    source          varchar(20) NOT NULL CHECK (source IN ('APPLICATION', 'TESTS')),
    duration_bucket smallint    NOT NULL CHECK (duration_bucket >= -1),
    requests        bigint      NOT NULL CHECK (requests >= 0),
    duration_ns     bigint      NOT NULL CHECK (duration_ns >= 0),
    database_ns     bigint      NOT NULL CHECK (database_ns >= 0),
    statement_count bigint      NOT NULL CHECK (statement_count >= 0),
    min_duration_ns bigint,
    max_duration_ns bigint,
    PRIMARY KEY (project_id, hour, endpoint_id, source, duration_bucket),
    CONSTRAINT endpoint_hourly_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
        REFERENCES endpoint (id, project_id),
    CONSTRAINT endpoint_hourly_measured_ck CHECK ((duration_bucket = -1) = (min_duration_ns IS NULL)
        AND (min_duration_ns IS NULL) = (max_duration_ns IS NULL))
);
COMMENT ON TABLE endpoint_hourly IS
    'Totals of request_event per hour, endpoint, source and duration bucket (ADR 0076), so that long periods read fast';
COMMENT ON COLUMN endpoint_hourly.duration_bucket IS 'duration_bucket(duration_ns) of the requests; -1 = not measured';

CREATE FUNCTION duration_bucket(p_duration_ns bigint) RETURNS smallint
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
AS $$ SELECT CASE WHEN p_duration_ns IS NULL THEN -1
                  ELSE floor(8 * ln(greatest(p_duration_ns, 1000) / 1000.0::float8) / ln(2.0::float8)) END::smallint $$;
COMMENT ON FUNCTION duration_bucket(bigint) IS
    'Bucket of a request time: 8 per doubling from 1 microsecond on, -1 for NULL (ADR 0076)';

CREATE FUNCTION rebuild_endpoint_hourly(p_project_id bigint) RETURNS void
    LANGUAGE sql SET search_path = public, pg_temp
AS $$
    DELETE FROM endpoint_hourly WHERE project_id = p_project_id;
    INSERT INTO endpoint_hourly (project_id, hour, endpoint_id, source, duration_bucket, requests, duration_ns,
                                 database_ns, statement_count, min_duration_ns, max_duration_ns)
    SELECT project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source, duration_bucket(duration_ns),
           count(*), coalesce(sum(duration_ns), 0), sum(database_ns), sum(statement_count), min(duration_ns),
           max(duration_ns)
      FROM request_event
     WHERE project_id = p_project_id
     GROUP BY project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source, duration_bucket(duration_ns);
$$;
COMMENT ON FUNCTION rebuild_endpoint_hourly(bigint) IS
    'Computes endpoint_hourly of a project again from request_event; for migrations and scripts of the owner only';

-- requests stored before: database time only, the endpoint of the last statement (earlier ones may be "[unmatched]")
INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, database_ns, statement_count)
SELECT project_id, request_id, (array_agg(endpoint_id ORDER BY started_at DESC, id DESC))[1], 'APPLICATION',
       min(started_at), sum(duration_ns), count(*)
  FROM statement_event
 WHERE request_id IS NOT NULL AND endpoint_id IS NOT NULL
 GROUP BY project_id, request_id;
SELECT rebuild_endpoint_hourly(id) FROM project;

GRANT SELECT, INSERT, UPDATE (database_ns, statement_count) ON request_event TO svc_ingest;
GRANT SELECT, INSERT, UPDATE (requests, duration_ns, database_ns, statement_count, min_duration_ns, max_duration_ns)
    ON endpoint_hourly TO svc_ingest;
GRANT EXECUTE ON FUNCTION duration_bucket(bigint) TO svc_ingest, svc_api;
GRANT SELECT ON request_event, endpoint_hourly TO svc_api;
