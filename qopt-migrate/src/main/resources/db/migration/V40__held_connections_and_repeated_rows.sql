-- ADR 0087: what two more checks need. How long a request kept a database connection without SQL, and how many of the
-- rows that a job read were read by its previous run as well.
-- Security checklist (docs/database/security.md section 3):
--   1. No new table; the columns are written once, with their row.
--   2. No personal data: times and a number of rows. The rows are compared inside the application.
--   3. No function.
--   4. No new right: the roles read and write these tables already.
--   5./6. docs/database/sql and the data dictionary change with this migration.

ALTER TABLE request_event
    ADD COLUMN connection_ns          bigint,
    ADD COLUMN connection_database_ns bigint,
    ADD COLUMN idle_ns                bigint,
    ADD COLUMN idle_since             timestamptz,
    ADD CONSTRAINT request_event_connection_ck CHECK (
        num_nonnulls(connection_ns, connection_database_ns, idle_ns, idle_since) IN (0, 4)
        AND connection_database_ns >= 0 AND idle_ns >= 0
        AND connection_database_ns <= connection_ns AND idle_ns <= connection_ns);
COMMENT ON COLUMN request_event.connection_ns IS
    'Time the request kept a connection, the use with the most time without SQL; NULL below 0.1 s or if not measured (ADR 0087)';
COMMENT ON COLUMN request_event.connection_database_ns IS
    'Time in SQL, commit and rollback during connection_ns (ADR 0087)';
COMMENT ON COLUMN request_event.idle_ns IS 'Longest time without SQL in a row during connection_ns (ADR 0087)';
COMMENT ON COLUMN request_event.idle_since IS 'When idle_ns began, application clock (ADR 0087)';

ALTER TABLE statement_event
    ADD COLUMN rows_repeated bigint,
    ADD CONSTRAINT statement_event_rows_repeated_ck CHECK (
        rows_repeated IS NULL OR (rows_read IS NOT NULL AND rows_repeated BETWEEN 0 AND rows_read));
COMMENT ON COLUMN statement_event.rows_repeated IS
    'How many of rows_read the previous run of the same job or activity read as well; an estimate above 128 rows, NULL if not compared (ADR 0087)';
