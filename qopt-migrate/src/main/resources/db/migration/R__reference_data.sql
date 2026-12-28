-- Fixed values of the reference tables (GitHub issue #43). Flyway runs this repeatable migration after all
-- versioned migrations and again whenever its content changes; it is idempotent (ON CONFLICT DO UPDATE).
-- Source: docs/database/sql/10_reference_data.sql without its psql commands (\set, SET search_path, BEGIN/COMMIT;
-- Flyway runs the migration in one transaction). ReferenceDataScriptTest keeps the two files in step.
INSERT INTO role (code, name, description) VALUES
    ('DEVELOPER',     'Developer',     'Views problems and recommendations of the projects, starts verification'),
    ('TECH_LEAD',     'Tech lead',     'Developer rights plus accepting or rejecting verified recommendations'),
    ('DBA',           'DBA',           'Developer rights plus registering database snapshots'),
    ('ADMINISTRATOR', 'Administrator', 'Manages users, roles, projects and project tokens')
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description;

INSERT INTO problem_type (code, name, description) VALUES
    ('N_PLUS_ONE', 'N+1 queries',
     'One statement followed by many statements of the same form inside one request (US2.1)'),
    ('FULL_SCAN',  'Full table scan',
     'Execution plan on the snapshot copy reads a large table by sequential scan (US2.2)'),
    ('REPEATED_QUERY', 'Repeated identical query',
     'A SELECT without parameters runs more than once in one request (check C03, ADR 0050)'),
    ('CHATTY_REQUEST', 'Too many statements per request',
     'The median number of statements per request of an endpoint reaches the threshold (check C04)'),
    ('WRITE_ONE_BY_ONE', 'Writes without batching',
     'One INSERT, UPDATE or DELETE repeated in one request without JDBC batching (check C05)'),
    ('SEQUENCE_PER_ROW', 'Sequence call per row',
     'select nextval repeated in one request: one round trip per generated id (check C06)'),
    ('PAGE_COUNT_SCAN', 'Page count scans a table',
     'The count query of a paged endpoint reads a large table by sequential scan (check C07)'),
    ('UNBOUNDED_RESULT', 'Unbounded result',
     'A SELECT without LIMIT whose plan estimates many result rows (check C08)'),
    ('DUPLICATE_INDEX', 'Duplicate index',
     'Two indexes of one table with the same definition on the snapshot copy (check C09)'),
    ('EAGER_FETCH', 'Eager association',
     'An EAGER association of the JPA mapping whose table the trace reads (check A01, ADR 0064)'),
    ('IN_MEMORY_PAGINATION', 'Pagination in memory',
     'A counted endpoint reads an entity with a collection join and no LIMIT (check C15, ADR 0064)'),
    ('OPEN_SESSION_IN_VIEW', 'Open Session in View',
     'The persistence context stays open while views render (check C17, ADR 0064)'),
    ('HELD_CONNECTION', 'Connection held without SQL',
     'Requests keep a database connection for long and spend little of the time in SQL (check C19, ADR 0087)'),
    ('ROWS_READ_AGAIN', 'Same rows read again',
     'Every run of a job reads the rows of its previous run and writes nothing (check C20, ADR 0087)'),
    ('FK_WITHOUT_INDEX', 'Foreign key without index',
     'The application uses a foreign key whose columns no index starts with (check C21, ADR 0098)')
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description;

INSERT INTO problem_status (code, name, description) VALUES
    ('OPEN',         'Open',         'Found by the latest analysis run'),
    ('NOT_DETECTED', 'Not detected', 'Not found by the latest analysis run; becomes open again when found'),
    ('WONT_FIX',     'Won''t fix',   'The team decided not to fix it; stays so when found again')
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description;

INSERT INTO recommendation_kind (code, name, description) VALUES
    ('CREATE_INDEX',   'Create index',  'CREATE INDEX statement for a flagged query (US3.1)'),
    ('N_PLUS_ONE_FIX', 'Fix N+1',       'ORM change: batch fetching, fetch join or entity graph (US3.2)'),
    ('QUERY_REWRITE',  'Rewrite query', 'Rewritten SQL statement with the same result (US3.3, US3.4)'),
    ('BATCH_WRITE',    'Batch writes',  'Send single-row writes of one request as one JDBC batch (ADR 0066)')
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description;

INSERT INTO recommendation_status (code, name, description, is_final) VALUES
    ('UNVERIFIED', 'Unverified', 'Proposed, not yet verified by replay', false),
    ('VERIFIED',   'Verified',   'At least one finished verification with a verdict', false),
    ('ACCEPTED',   'Accepted',   'A tech lead decided to apply it, based on the evidence (US5.2)', true),
    ('REJECTED',   'Rejected',   'A tech lead decided not to apply it', true)
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description, is_final = EXCLUDED.is_final;

-- a decision needs evidence: ACCEPTED only after VERIFIED; rejection is possible at any time; a decision can be reopened
DELETE FROM recommendation_status_transition;
INSERT INTO recommendation_status_transition (from_status, to_status) VALUES
    ('UNVERIFIED', 'VERIFIED'),
    ('UNVERIFIED', 'REJECTED'),
    ('VERIFIED',   'ACCEPTED'),
    ('VERIFIED',   'REJECTED'),
    ('ACCEPTED',   'VERIFIED'),
    ('REJECTED',   'UNVERIFIED');

INSERT INTO verification_status (code, name, description, is_active) VALUES
    ('QUEUED',  'Queued',  'Waiting for a free worker', true),
    ('RUNNING', 'Running', 'Snapshot container started, replay in progress', true),
    ('DONE',    'Done',    'Finished, verdict stored', false),
    ('FAILED',  'Failed',  'Stopped by an error; see failure_reason', false),
    ('REFUSED', 'Refused', 'Not started because a precondition failed, e.g. no snapshot; see failure_reason', false),
    ('CANCELLED', 'Cancelled', 'Cancelled by a user while it was queued; never started', false)
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description, is_active = EXCLUDED.is_active;

INSERT INTO verdict (code, name, description) VALUES
    ('IMPROVES',     'Improves',     'The 95% confidence interval of the time ratio lies entirely below 1'),
    ('NEUTRAL',      'Neutral',      'The interval lies entirely within [0.95, 1.05]'),
    ('DEGRADES',     'Degrades',     'The interval lies entirely above 1'),
    ('INCONCLUSIVE', 'Inconclusive', 'Baseline too noisy or the interval crosses a boundary (ADR 0006)')
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description;

