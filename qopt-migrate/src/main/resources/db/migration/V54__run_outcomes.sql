-- ADR 0113: how requests and runs of background work ended, for the Live page. For an application
-- that does not send it the new columns stay NULL and their totals 0.
-- Security checklist (docs/database/security.md section 3):
--   1. kafka_lag holds the last reading per group and topic and is updated in place; no other table changes its rules.
--   2. No personal data: states, counts and times, and the names of consumer groups and topics; no message and no key.
--   3. rebuild_endpoint_hourly stays executable by its owner only.
--   4. svc_ingest reads and writes kafka_lag, svc_api reads, svc_worker nothing; svc_ingest may add to the new totals.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

ALTER TABLE request_event
    ADD COLUMN failed      boolean,
    ADD COLUMN http_status smallint CHECK (http_status BETWEEN 100 AND 999),
    ADD COLUMN attempt     integer  CHECK (attempt >= 1),
    ADD COLUMN waited_ns   bigint   CHECK (waited_ns >= 0),
    ADD CONSTRAINT request_event_outcome_ck CHECK (
        failed IS NOT NULL OR num_nonnulls(http_status, attempt, waited_ns) = 0);
COMMENT ON COLUMN request_event.failed IS
    'Response of 500 or above, or a run that ended with an exception; NULL when the collector did not say (ADR 0113)';
COMMENT ON COLUMN request_event.http_status IS 'Status of the response; NULL for background work (ADR 0113)';
COMMENT ON COLUMN request_event.attempt IS 'Attempt of a Temporal activity, from 1; NULL for other work (ADR 0113)';
COMMENT ON COLUMN request_event.waited_ns IS
    'Time the attempt of a Temporal activity waited in its task queue; NULL if not known (ADR 0113)';

ALTER TABLE endpoint_hourly
    ADD COLUMN outcomes  bigint NOT NULL DEFAULT 0,
    ADD COLUMN failed    bigint NOT NULL DEFAULT 0,
    ADD COLUMN retried   bigint NOT NULL DEFAULT 0,
    ADD COLUMN waits     bigint NOT NULL DEFAULT 0,
    ADD COLUMN waited_ns bigint NOT NULL DEFAULT 0,
    ADD CONSTRAINT endpoint_hourly_outcomes_ck CHECK (outcomes BETWEEN 0 AND requests AND failed BETWEEN 0 AND outcomes
        AND retried BETWEEN 0 AND outcomes AND waits BETWEEN 0 AND outcomes AND waited_ns >= 0);
COMMENT ON COLUMN endpoint_hourly.outcomes IS 'Requests whose outcome is known (ADR 0113)';
COMMENT ON COLUMN endpoint_hourly.retried IS 'Runs that were not the first attempt (ADR 0113)';
COMMENT ON COLUMN endpoint_hourly.waits IS 'Runs whose waiting time is known; waited_ns is the sum over these (ADR 0113)';

CREATE TABLE kafka_lag (
    project_id     bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    consumer_group varchar(500) NOT NULL CHECK (btrim(consumer_group) <> ''),
    topic          varchar(500) NOT NULL CHECK (btrim(topic) <> ''),
    messages       bigint       NOT NULL CHECK (messages >= 0),
    reported_at    timestamptz  NOT NULL,
    PRIMARY KEY (project_id, consumer_group, topic)
);
COMMENT ON TABLE kafka_lag IS
    'Messages of a Kafka topic that a consumer group of the application has not read, last reading only (ADR 0113)';
COMMENT ON COLUMN kafka_lag.messages IS 'Over the partitions of the instance that reported last';

CREATE OR REPLACE FUNCTION rebuild_endpoint_hourly(p_project_id bigint) RETURNS void
    LANGUAGE sql SET search_path = public, pg_temp
AS $$
    DELETE FROM endpoint_hourly WHERE project_id = p_project_id;
    INSERT INTO endpoint_hourly (project_id, hour, endpoint_id, source, duration_bucket, requests, duration_ns,
                                 database_ns, statement_count, min_duration_ns, max_duration_ns, outcomes, failed,
                                 retried, waits, waited_ns)
    SELECT project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source, duration_bucket(duration_ns),
           count(*), coalesce(sum(duration_ns), 0), sum(database_ns), sum(statement_count), min(duration_ns),
           max(duration_ns), count(failed), count(*) FILTER (WHERE failed), count(*) FILTER (WHERE attempt > 1),
           count(waited_ns), coalesce(sum(waited_ns), 0)
      FROM request_event
     WHERE project_id = p_project_id
     GROUP BY project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source, duration_bucket(duration_ns);
$$;

GRANT UPDATE (outcomes, failed, retried, waits, waited_ns) ON endpoint_hourly TO svc_ingest;
GRANT SELECT, INSERT, UPDATE (messages, reported_at) ON kafka_lag TO svc_ingest;
GRANT SELECT ON kafka_lag TO svc_api;
