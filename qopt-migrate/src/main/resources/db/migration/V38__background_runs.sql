-- ADR 0084: SQL of background work. A run of a job, activity or listener is stored like a request; its endpoint name
-- starts with the kind of work (JOB InvoiceJob.sendPending).
-- Security checklist (docs/database/security.md section 3):
--   1. No new table; endpoint.kind is computed from the name, workload_period is written once with the job.
--   2. No personal data: a kind and a period.
--   3. No function.
--   4. svc_worker reads request_event to find the last runs of rare jobs; it writes nothing there.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

-- "OTHER /route" and "OTHER [unmatched]" are requests with an unusual HTTP method, not background work
ALTER TABLE endpoint ADD COLUMN kind varchar(10) NOT NULL GENERATED ALWAYS AS (
    CASE WHEN split_part(name, ' ', 1) IN ('ACTIVITY', 'JOB', 'ASYNC') THEN split_part(name, ' ', 1)
         WHEN split_part(name, ' ', 1) IN ('KAFKA', 'RABBIT', 'JMS') THEN 'LISTENER'
         WHEN name ~ '^OTHER [^/\[]' THEN 'OTHER'
         ELSE 'HTTP' END) STORED;
COMMENT ON COLUMN endpoint.kind IS
    'Kind of work: HTTP, ACTIVITY, JOB, LISTENER, ASYNC or OTHER; computed from the first word of the name (ADR 0084)';

-- the last runs of one endpoint
CREATE INDEX request_event_endpoint_started_idx ON request_event (endpoint_id, started_at DESC);

ALTER TABLE verification_run ADD COLUMN workload_period varchar(3) CHECK (workload_period IN ('24h', '7d', '30d'));
COMMENT ON COLUMN verification_run.workload_period IS
    'Period before requested_at whose recorded executions are replayed; NULL = all (jobs before ADR 0084)';

GRANT SELECT ON request_event TO svc_worker;
