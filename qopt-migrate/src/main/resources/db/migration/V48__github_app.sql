-- ADR 0102: a project is connected through the GitHub App of the platform instead of a token that a person makes, and
-- qopt proposes the workflow in a pull request.
-- Security checklist (docs/database/security.md section 3):
--   1. svc_api writes github_app and repository_connection; neither is evidence.
--   2. Secrets: client_secret_encrypted and private_key_encrypted (AES-256-GCM, key from the environment of qopt-api).
--      app_read loses SELECT on github_app and gets the columns without the secrets.
--   3. No function.
--   4. svc_api only; svc_ingest and svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE github_app (
    id                      smallint     PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    app_id                  bigint       NOT NULL CHECK (app_id > 0),
    slug                    varchar(100) NOT NULL CHECK (slug ~ '^[a-z0-9-]+$'),
    client_id               varchar(100) NOT NULL CHECK (client_id ~ '^[A-Za-z0-9._-]+$'),
    client_secret_encrypted bytea        NOT NULL,
    private_key_encrypted   bytea        NOT NULL,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    created_by_user_id      bigint       REFERENCES user_account (id) ON DELETE SET NULL
);
COMMENT ON TABLE github_app IS 'GitHub App through which qopt reaches repositories, one row at most (ADR 0102)';
COMMENT ON COLUMN github_app.slug IS 'Name in the addresses of GitHub; the App acts as the user slug[bot]';
COMMENT ON COLUMN github_app.client_secret_encrypted IS
    'AES-256-GCM: 12-byte nonce then ciphertext and tag; the key is in the environment of qopt-api only';
COMMENT ON COLUMN github_app.private_key_encrypted IS 'Private key of the App, encrypted like client_secret_encrypted';

ALTER TABLE repository_connection ALTER COLUMN token_encrypted DROP NOT NULL;
ALTER TABLE repository_connection
    ADD COLUMN installation_id      bigint,
    ADD COLUMN workflow_pull_number integer CHECK (workflow_pull_number > 0),
    ADD COLUMN workflow_pull_url    varchar(500),
    ADD CONSTRAINT repository_connection_access_ck CHECK ((token_encrypted IS NULL) <> (installation_id IS NULL)),
    ADD CONSTRAINT repository_connection_workflow_pull_ck
        CHECK ((workflow_pull_number IS NULL) = (workflow_pull_url IS NULL));
COMMENT ON COLUMN repository_connection.installation_id IS
    'Installation of the GitHub App; NULL for a connection with a token of a person (ADR 0102)';
COMMENT ON COLUMN repository_connection.workflow_pull_number IS
    'Open pull request that adds or changes the workflow; NULL when there is none';

REVOKE SELECT ON github_app FROM app_read;
GRANT SELECT (id, app_id, slug, client_id, created_at, created_by_user_id) ON github_app TO app_read;
GRANT SELECT, INSERT, UPDATE ON github_app TO svc_api;
GRANT SELECT (installation_id, workflow_pull_number, workflow_pull_url) ON repository_connection TO app_read;
