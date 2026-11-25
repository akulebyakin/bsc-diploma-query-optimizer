-- Third normal form for the collected workload, step 3 of 3: contract (GitHub issue #45; see V7 for the plan).
-- After V7_1 every statement references its SQL text; the repeated columns are dropped and statement_event gets
-- the constraints and indexes of docs/database/sql/02_schema.sql.

ALTER TABLE statement_event ALTER COLUMN statement_text_id SET NOT NULL;

-- direct foreign keys of V3 -> composite foreign keys: all rows of one chain belong to the same project
ALTER TABLE statement_event DROP CONSTRAINT statement_event_project_id_fkey;
ALTER TABLE statement_event DROP CONSTRAINT statement_event_batch_id_fkey;
ALTER TABLE statement_event ADD CONSTRAINT statement_event_batch_fk FOREIGN KEY (batch_id, project_id)
    REFERENCES ingest_batch (id, project_id) ON DELETE CASCADE;
ALTER TABLE statement_event ADD CONSTRAINT statement_event_text_fk FOREIGN KEY (statement_text_id, project_id)
    REFERENCES statement_text (id, project_id);
ALTER TABLE statement_event ADD CONSTRAINT statement_event_endpoint_fk FOREIGN KEY (endpoint_id, project_id)
    REFERENCES endpoint (id, project_id);
ALTER TABLE statement_event ADD CONSTRAINT statement_event_location_fk FOREIGN KEY (code_location_id, project_id)
    REFERENCES code_location (id, project_id);

-- repeated values, now in statement_text, query_fingerprint, endpoint and code_location; their indexes
-- (statement_event_project_endpoint_idx, statement_event_project_fingerprint_idx) and the line CHECK go with them
ALTER TABLE statement_event DROP COLUMN normalized_sql;
ALTER TABLE statement_event DROP COLUMN fingerprint;
ALTER TABLE statement_event DROP COLUMN endpoint;
ALTER TABLE statement_event DROP COLUMN location_class;
ALTER TABLE statement_event DROP COLUMN location_method;
ALTER TABLE statement_event DROP COLUMN location_line;

ALTER TABLE statement_event ALTER COLUMN params SET DEFAULT '[]';
ALTER TABLE statement_event ADD CONSTRAINT statement_event_params_check CHECK (jsonb_typeof(params) = 'array');
ALTER TABLE statement_event ALTER COLUMN batch_size SET DEFAULT 1;
ALTER TABLE statement_event ADD CONSTRAINT statement_event_request_id_check
    CHECK (request_id IS NULL OR btrim(request_id) <> '');

-- indexes of the design (docs/database/design.md section 7)
DROP INDEX statement_event_project_request_idx;
-- N+1 detection groups the statements of one request
CREATE INDEX statement_event_project_request_idx ON statement_event (project_id, request_id) WHERE request_id IS NOT NULL;
-- problem list and live metrics per endpoint and time window
CREATE INDEX statement_event_endpoint_started_idx ON statement_event (endpoint_id, started_at) INCLUDE (duration_ns);
CREATE INDEX statement_event_text_idx ON statement_event (statement_text_id);
CREATE INDEX statement_event_location_idx ON statement_event (code_location_id);
-- append-only table, rows arrive in time order: a small BRIN index serves time-range scans and retention
CREATE INDEX statement_event_started_brin ON statement_event USING brin (started_at);
COMMENT ON TABLE statement_event IS 'One executed SQL statement reported by the collector';
