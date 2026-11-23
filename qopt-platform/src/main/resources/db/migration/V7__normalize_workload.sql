-- Third normal form for the collected workload, step 1 of 3: expand (block 4 of docs/database/sql/02_schema.sql,
-- GitHub issue #45). SQL text, fingerprint, endpoint and code location are stored once and referenced by every
-- statement_event row instead of being repeated in it (docs/database/design.md section 2).
--   V7   (this file, SQL)  new tables, new nullable columns, endpoints and code locations moved
--   V7_1 (Java)            fingerprint texts and SQL texts moved; the fingerprint text needs Fingerprints.normalize
--   V7_2 (SQL)             new columns NOT NULL, old columns dropped, constraints and indexes of the design
-- All data moves are set-based statements. Flyway runs each migration in its own transaction; statement_event is
-- locked (ACCESS EXCLUSIVE) by the ALTER TABLE statements for the duration of V7 and V7_2 respectively.

-- ingest_batch as in 02_schema.sql: rows go with their project, receive time defaults to now, protocol version
-- checked, (id, project_id) unique for the composite foreign key of statement_event
ALTER TABLE ingest_batch DROP CONSTRAINT ingest_batch_project_id_fkey;
ALTER TABLE ingest_batch ADD CONSTRAINT ingest_batch_project_id_fkey
    FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE;
ALTER TABLE ingest_batch ALTER COLUMN received_at SET DEFAULT now();
ALTER TABLE ingest_batch ADD CONSTRAINT ingest_batch_protocol_version_check CHECK (protocol_version >= 1);
ALTER TABLE ingest_batch ADD CONSTRAINT ingest_batch_id_project_uq UNIQUE (id, project_id);
COMMENT ON TABLE ingest_batch IS 'One HTTP request of the collector with a batch of statements';

CREATE TABLE endpoint (
    id         bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name       varchar(500) NOT NULL CHECK (btrim(name) <> ''),  -- HTTP method and route, e.g. 'GET /owners/{id}'
    CONSTRAINT endpoint_name_uq UNIQUE (project_id, name),
    CONSTRAINT endpoint_id_project_uq UNIQUE (id, project_id)
);

CREATE TABLE code_location (
    id          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id  bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    class_name  varchar(500) NOT NULL CHECK (btrim(class_name) <> ''),
    method_name varchar(200) NOT NULL CHECK (btrim(method_name) <> ''),
    line_number integer      NOT NULL CHECK (line_number >= -1),  -- -1 = line unknown (no debug information)
    CONSTRAINT code_location_uq UNIQUE (project_id, class_name, method_name, line_number),
    CONSTRAINT code_location_id_project_uq UNIQUE (id, project_id)
);
COMMENT ON TABLE code_location IS 'First application frame in the call stack of a statement (US1.2)';

CREATE TABLE query_fingerprint (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id      bigint      NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    fingerprint     char(64)    NOT NULL CHECK (fingerprint ~ '^[0-9a-f]{64}$'),  -- SHA-256 of fingerprint_sql
    fingerprint_sql text        NOT NULL CHECK (fingerprint_sql <> ''),
    first_seen_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT query_fingerprint_uq UNIQUE (project_id, fingerprint),
    CONSTRAINT query_fingerprint_id_project_uq UNIQUE (id, project_id)
);
COMMENT ON TABLE query_fingerprint IS 'Group of statements that differ only in literals and IN-list length';

CREATE TABLE statement_text (
    id             bigint   GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id     bigint   NOT NULL,
    sql_sha256     char(64) NOT NULL CHECK (sql_sha256 ~ '^[0-9a-f]{64}$'),  -- SHA-256 of normalized_sql
    normalized_sql text     NOT NULL CHECK (normalized_sql <> ''),           -- bind values replaced by ?
    fingerprint_id bigint   NOT NULL,
    CONSTRAINT statement_text_uq UNIQUE (project_id, sql_sha256),
    CONSTRAINT statement_text_id_project_uq UNIQUE (id, project_id),
    CONSTRAINT statement_text_fingerprint_fk FOREIGN KEY (fingerprint_id, project_id)
        REFERENCES query_fingerprint (id, project_id) ON DELETE CASCADE
);
CREATE INDEX statement_text_fingerprint_idx ON statement_text (fingerprint_id);
COMMENT ON TABLE statement_text IS 'Distinct normalized SQL text, stored once and referenced by every execution';

ALTER TABLE statement_event ADD COLUMN statement_text_id bigint;
ALTER TABLE statement_event ADD COLUMN endpoint_id bigint;
ALTER TABLE statement_event ADD COLUMN code_location_id bigint;

-- Blank values cannot be stored any more (CHECK btrim(...) <> ''); they carried no information and become NULL,
-- like a missing value. The ingest API now rejects them (HTTP 400).
UPDATE statement_event SET endpoint = NULL WHERE btrim(endpoint) = '';
UPDATE statement_event SET request_id = NULL WHERE btrim(request_id) = '';

-- endpoints: one row per distinct name and project
INSERT INTO endpoint (project_id, name)
SELECT DISTINCT project_id, endpoint FROM statement_event WHERE endpoint IS NOT NULL;
UPDATE statement_event e SET endpoint_id = p.id
FROM endpoint p WHERE p.project_id = e.project_id AND p.name = e.endpoint;

-- code locations: class and method known; an unknown line (NULL in V3, -1 from the collector) becomes -1
INSERT INTO code_location (project_id, class_name, method_name, line_number)
SELECT DISTINCT project_id, location_class, location_method, coalesce(location_line, -1)
FROM statement_event
WHERE btrim(location_class) <> '' AND btrim(location_method) <> '';
UPDATE statement_event e SET code_location_id = l.id
FROM code_location l
WHERE l.project_id = e.project_id AND l.class_name = e.location_class AND l.method_name = e.location_method
  AND l.line_number = coalesce(e.location_line, -1);
