-- Reference tables (block 1 of docs/database/sql/02_schema.sql, GitHub issue #43). Their rows are loaded by the
-- repeatable migration R__reference_data.sql, which Flyway runs after all versioned migrations.
-- The hard-coded CHECK (... IN (...)) lists of V4 are replaced by foreign keys to these tables.

CREATE TABLE role (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);
COMMENT ON TABLE role IS 'User roles of the platform (US7.2): developer, tech lead, DBA, administrator';

CREATE TABLE problem_type (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);
COMMENT ON TABLE problem_type IS 'Kinds of detected problems (detectors), for example N+1 and full table scan';

CREATE TABLE problem_status (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);

CREATE TABLE recommendation_kind (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);

CREATE TABLE recommendation_status (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL,
    is_final    boolean      NOT NULL DEFAULT false
);

CREATE TABLE recommendation_status_transition (
    from_status varchar(20) NOT NULL REFERENCES recommendation_status (code),
    to_status   varchar(20) NOT NULL REFERENCES recommendation_status (code),
    PRIMARY KEY (from_status, to_status),
    CHECK (from_status <> to_status)
);
COMMENT ON TABLE recommendation_status_transition IS 'Allowed status changes of a recommendation; checked by a trigger';

CREATE TABLE verification_status (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL,
    is_active   boolean      NOT NULL   -- true = the job is waiting or running
);

CREATE TABLE verdict (
    code        varchar(20)  PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z_]*$'),
    name        varchar(100) NOT NULL UNIQUE,
    description text         NOT NULL
);
COMMENT ON TABLE verdict IS 'Outcome of a verification (US4.2, ADR 0006)';

-- Existing rows (database at V4 with data) must satisfy the new foreign keys before R__reference_data.sql runs,
-- because repeatable migrations always run after the versioned ones. The codes in use are inserted with a
-- placeholder text; R__reference_data.sql then sets the real names and descriptions (ON CONFLICT DO UPDATE).
-- V4's CHECK constraints guarantee that every code in use is one of the reference codes. On a fresh database
-- these statements insert nothing.
INSERT INTO problem_type (code, name, description)
SELECT DISTINCT type, type, 'placeholder, replaced by R__reference_data.sql' FROM problem
ON CONFLICT (code) DO NOTHING;
INSERT INTO problem_status (code, name, description)
SELECT DISTINCT status, status, 'placeholder, replaced by R__reference_data.sql' FROM problem
ON CONFLICT (code) DO NOTHING;
INSERT INTO recommendation_kind (code, name, description)
SELECT DISTINCT kind, kind, 'placeholder, replaced by R__reference_data.sql' FROM recommendation
ON CONFLICT (code) DO NOTHING;
INSERT INTO recommendation_status (code, name, description)
SELECT DISTINCT status, status, 'placeholder, replaced by R__reference_data.sql' FROM recommendation
ON CONFLICT (code) DO NOTHING;

-- CHECK lists of V4 -> foreign keys (names as PostgreSQL generates them for the column REFERENCES of 02_schema.sql)
ALTER TABLE problem DROP CONSTRAINT problem_type_check;
ALTER TABLE problem DROP CONSTRAINT problem_status_check;
ALTER TABLE problem ADD CONSTRAINT problem_type_fkey FOREIGN KEY (type) REFERENCES problem_type (code);
ALTER TABLE problem ADD CONSTRAINT problem_status_fkey FOREIGN KEY (status) REFERENCES problem_status (code);
ALTER TABLE recommendation DROP CONSTRAINT recommendation_kind_check;
ALTER TABLE recommendation DROP CONSTRAINT recommendation_status_check;
ALTER TABLE recommendation ADD CONSTRAINT recommendation_kind_fkey FOREIGN KEY (kind) REFERENCES recommendation_kind (code);
ALTER TABLE recommendation ADD CONSTRAINT recommendation_status_fkey
    FOREIGN KEY (status) REFERENCES recommendation_status (code);

-- Reference data change only through migrations (docs/database/security.md section 3, checklist item 1): the
-- default privileges of V4_1 gave app_write DML on these new tables; take it back.
REVOKE INSERT, UPDATE, DELETE ON role, problem_type, problem_status, recommendation_kind, recommendation_status,
    recommendation_status_transition, verification_status, verdict FROM app_write;
