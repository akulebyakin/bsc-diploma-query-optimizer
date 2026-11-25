-- US7.1: registered projects. The ingest token is stored only as its SHA-256 digest (ADR 0007).
CREATE TABLE project (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         varchar(100) NOT NULL,
    token_sha256 bytea        NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT project_name_uq UNIQUE (name),
    CONSTRAINT project_token_sha256_uq UNIQUE (token_sha256),
    CONSTRAINT project_token_sha256_len CHECK (octet_length(token_sha256) = 32)
);
