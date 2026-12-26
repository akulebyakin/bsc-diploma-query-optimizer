-- ADR 0092: "Create pull request" in the fix plan. A project is connected to one GitHub repository with a token of
-- its owner; qopt starts a workflow there in which Claude Code changes the code, opens the pull request and follows it.
-- Security checklist (docs/database/security.md section 3):
--   1. svc_api writes both; a pull request is history of the plan, not evidence.
--   2. Secret: token_encrypted (AES-256-GCM, key from the environment of qopt-api). app_read loses SELECT on
--      repository_connection and gets the columns without the token.
--   3. No function.
--   4. svc_api only; svc_ingest and svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE repository_connection (
    project_id           bigint       PRIMARY KEY REFERENCES project (id) ON DELETE CASCADE,
    repository           varchar(140) NOT NULL CHECK (repository ~ '^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$'),
    base_branch          varchar(255) NOT NULL CHECK (btrim(base_branch) <> ''),
    token_encrypted      bytea        NOT NULL,
    workflow_found       boolean      NOT NULL,
    connected_at         timestamptz  NOT NULL DEFAULT now(),
    connected_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL
);
COMMENT ON TABLE repository_connection IS 'GitHub repository in which qopt opens pull requests (ADR 0092)';
COMMENT ON COLUMN repository_connection.token_encrypted IS
    'GitHub token, AES-256-GCM: 12-byte nonce then ciphertext and tag; the key is in the environment of qopt-api only';
COMMENT ON COLUMN repository_connection.workflow_found IS
    'The default branch had .github/workflows/qopt-fix.yml at the last look';

CREATE TABLE fix_pull_request (
    id                 bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         bigint       NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    repository         varchar(140) NOT NULL,
    base_branch        varchar(255) NOT NULL,
    branch             varchar(255),
    status             varchar(20)  NOT NULL DEFAULT 'RUNNING'
        CHECK (status IN ('RUNNING', 'OPEN', 'MERGED', 'CLOSED', 'FAILED')),
    failure            varchar(30)
        CHECK (failure IN ('NO_ACCESS', 'WORKFLOW_MISSING', 'RUN_FAILED', 'NOT_OPENED', 'GITHUB_UNAVAILABLE')),
    checks             varchar(20)  NOT NULL DEFAULT 'NONE' CHECK (checks IN ('NONE', 'RUNNING', 'PASSED', 'FAILED')),
    run_id             bigint,
    number             integer      CHECK (number > 0),
    url                varchar(500),
    started_at         timestamptz  NOT NULL DEFAULT now(),
    started_by_user_id bigint       REFERENCES user_account (id) ON DELETE SET NULL,
    looked_at          timestamptz  NOT NULL DEFAULT now(),
    finished_at        timestamptz,
    CONSTRAINT fix_pull_request_failure_ck CHECK ((status = 'FAILED') = (failure IS NOT NULL)),
    CONSTRAINT fix_pull_request_finished_ck CHECK ((status IN ('RUNNING', 'OPEN')) = (finished_at IS NULL)),
    CONSTRAINT fix_pull_request_number_ck CHECK (number IS NOT NULL OR status IN ('RUNNING', 'FAILED'))
);
CREATE UNIQUE INDEX fix_pull_request_active_uq ON fix_pull_request (project_id) WHERE finished_at IS NULL;
CREATE INDEX fix_pull_request_project_idx ON fix_pull_request (project_id, id);
COMMENT ON TABLE fix_pull_request IS
    'Changes of the code started from the fix plan, at most one unfinished per project (ADR 0092)';
COMMENT ON COLUMN fix_pull_request.status IS
    'RUNNING = Claude Code changes the code in GitHub Actions; then the state of the pull request; FAILED = there is none';
COMMENT ON COLUMN fix_pull_request.url IS 'The pull request, or the workflow run before there is one';
COMMENT ON COLUMN fix_pull_request.looked_at IS 'When qopt last asked GitHub; it asks only while somebody reads the plan';

CREATE TABLE fix_pull_request_item (
    pull_request_id  bigint NOT NULL REFERENCES fix_pull_request (id) ON DELETE CASCADE,
    fix_plan_item_id bigint NOT NULL REFERENCES fix_plan_item (id) ON DELETE CASCADE,
    PRIMARY KEY (pull_request_id, fix_plan_item_id)
);
CREATE INDEX fix_pull_request_item_fix_idx ON fix_pull_request_item (fix_plan_item_id);
COMMENT ON TABLE fix_pull_request_item IS 'Fixes of the plan that a pull request puts into the code (ADR 0092)';

REVOKE SELECT ON repository_connection FROM app_read;
GRANT SELECT (project_id, repository, base_branch, workflow_found, connected_at, connected_by_user_id)
    ON repository_connection TO app_read;
GRANT SELECT, INSERT, UPDATE, DELETE ON repository_connection TO svc_api;
GRANT SELECT, INSERT ON fix_pull_request, fix_pull_request_item TO svc_api;
GRANT UPDATE (branch, status, failure, checks, run_id, number, url, looked_at, finished_at) ON fix_pull_request TO svc_api;
