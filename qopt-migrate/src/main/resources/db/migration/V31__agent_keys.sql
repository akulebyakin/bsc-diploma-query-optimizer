-- ADR 0063: personal keys with which an AI agent (Claude Code, Cursor, ...) reads one project through the MCP endpoint
-- of qopt-api and, with scope VERIFY, starts verifications. Only the SHA-256 digest of a key and its last four
-- characters are stored; the plain key is shown once. A key is revoked, never deleted.
-- Security checklist (docs/database/security.md section 3):
--   1. Not evidence: svc_api inserts keys and updates only revoked_at and last_used_at; nobody deletes.
--   2. Secret: key_sha256. app_read loses SELECT on the table and gets the columns without the digest.
--   3. No function.
--   4. svc_api only; svc_ingest and svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE agent_key (
    id           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      bigint       NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    project_id   bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name         varchar(100) NOT NULL CHECK (btrim(name) <> ''),
    scope        varchar(20)  NOT NULL CHECK (scope IN ('READ', 'VERIFY')),
    key_sha256   bytea        NOT NULL CHECK (octet_length(key_sha256) = 32),
    key_hint     char(4)      NOT NULL CHECK (key_hint ~ '^[A-Za-z0-9_-]{4}$'),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    expires_at   timestamptz  NOT NULL,
    last_used_at timestamptz,
    revoked_at   timestamptz,
    CONSTRAINT agent_key_sha256_uq UNIQUE (key_sha256),
    CONSTRAINT agent_key_expiry_ck CHECK (expires_at > created_at)
);
CREATE INDEX agent_key_user_idx ON agent_key (user_id);
CREATE INDEX agent_key_project_idx ON agent_key (project_id);
COMMENT ON TABLE agent_key IS
    'Personal key of an AI agent for the MCP endpoint (ADR 0063): one user, one project, READ or VERIFY';
COMMENT ON COLUMN agent_key.key_sha256 IS 'SHA-256 digest of the key; the key itself is shown once and never stored';

REVOKE SELECT ON agent_key FROM app_read;
GRANT SELECT (id, user_id, project_id, name, scope, key_hint, created_at, expires_at, last_used_at, revoked_at)
    ON agent_key TO app_read;
GRANT SELECT, INSERT ON agent_key TO svc_api;
GRANT UPDATE (revoked_at, last_used_at) ON agent_key TO svc_api;
