-- Platform users and their roles (block 2 of docs/database/sql/02_schema.sql, GitHub issue #44, US7.2).
-- Passwords are stored only as bcrypt or Argon2id hashes; the CHECK on password_hash rejects anything else.
-- user_account holds personal data (email, full_name): app_read gets no access here; V12 grants it only the
-- non-personal columns and the masked view (docs/database/security.md sections 3 and 5).

CREATE TABLE user_account (
    id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         varchar(254) NOT NULL CHECK (email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$'),
    full_name     varchar(200) NOT NULL CHECK (btrim(full_name) <> ''),
    -- only a bcrypt or Argon2id hash, optionally with the Spring Security prefix; plain text cannot match the pattern
    password_hash varchar(255) NOT NULL CHECK (
        password_hash ~ '^(\{bcrypt\})?\$2[aby]\$(0[4-9]|[12][0-9]|3[01])\$[./A-Za-z0-9]{53}$'
        OR password_hash ~ '^(\{argon2\})?\$argon2id\$v=19\$m=[0-9]+,t=[0-9]+,p=[0-9]+\$[A-Za-z0-9+/]+\$[A-Za-z0-9+/]+$'),
    is_active     boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    last_login_at timestamptz,
    CHECK (updated_at >= created_at),
    CHECK (last_login_at IS NULL OR last_login_at >= created_at)
);
-- e-mail is the login name: unique regardless of letter case
CREATE UNIQUE INDEX user_account_email_lower_uq ON user_account (lower(email));
COMMENT ON TABLE user_account IS 'Platform users. Personal data: email, full_name (masked for app_read)';

CREATE TABLE user_role (
    user_id            bigint      NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    role_code          varchar(20) NOT NULL REFERENCES role (code),
    granted_at         timestamptz NOT NULL DEFAULT now(),
    granted_by_user_id bigint      REFERENCES user_account (id) ON DELETE SET NULL,
    PRIMARY KEY (user_id, role_code)
);
CREATE INDEX user_role_role_idx ON user_role (role_code);
COMMENT ON TABLE user_role IS 'Many-to-many link between users and roles';

-- project: creator and time of the last change; constraints as in 02_schema.sql (names as PostgreSQL generates
-- them for the reference DDL)
ALTER TABLE project ADD COLUMN created_by_user_id bigint REFERENCES user_account (id) ON DELETE SET NULL;
ALTER TABLE project ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE project ADD CONSTRAINT project_name_check CHECK (btrim(name) <> '');
ALTER TABLE project ADD CONSTRAINT project_check CHECK (updated_at >= created_at);
ALTER TABLE project RENAME CONSTRAINT project_token_sha256_len TO project_token_sha256_check;
COMMENT ON TABLE project IS 'A connected application whose SQL is collected';
