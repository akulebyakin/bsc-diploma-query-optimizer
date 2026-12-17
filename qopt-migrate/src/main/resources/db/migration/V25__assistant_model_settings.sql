-- ADR 0053: the administrator chooses the provider, model and key of the query tuning assistant in the web interface
-- instead of in the deployment's environment. One row per slot (the primary model and the fallback); without a row
-- for the primary the environment (QOPT_ASSISTANT_*) still decides. The key is stored only encrypted by qopt-api
-- (AES-256-GCM, key from the API's environment, never from the database); the API never returns it, only whether
-- one is set and its last four characters.
-- Security checklist (docs/database/security.md section 3):
--   1. Settings: svc_api reads and writes them (an administrator saves and removes a slot); no evidence.
--   2. Secret: api_key_encrypted. app_read loses SELECT on the table and gets the columns without the key.
--   3. No function.
--   4. svc_api only; svc_ingest and svc_worker nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE assistant_model_setting (
    slot                   varchar(20)   PRIMARY KEY CHECK (slot IN ('PRIMARY', 'FALLBACK')),
    provider               varchar(20)   NOT NULL
        CHECK (provider IN ('OPENAI', 'GEMINI', 'ANTHROPIC', 'OPENROUTER', 'CUSTOM')),
    base_url               varchar(500)  NOT NULL CHECK (base_url ~ '^https?://[^\s]+$'),
    model                  varchar(200)  NOT NULL CHECK (btrim(model) <> ''),
    api_key_encrypted      bytea,
    api_key_hint           varchar(4),
    reasoning_effort       varchar(20)   CHECK (reasoning_effort ~ '^[a-z]+$'),
    input_usd_per_million  numeric(10,4) NOT NULL DEFAULT 0 CHECK (input_usd_per_million >= 0),
    output_usd_per_million numeric(10,4) NOT NULL DEFAULT 0 CHECK (output_usd_per_million >= 0),
    updated_by_user_id     bigint        REFERENCES user_account (id) ON DELETE SET NULL,
    updated_at             timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT assistant_model_setting_key_hint_ck CHECK ((api_key_encrypted IS NULL) = (api_key_hint IS NULL))
);
COMMENT ON TABLE assistant_model_setting IS
    'Model of the query tuning assistant chosen in the web interface (ADR 0053): one row per slot, key encrypted';
COMMENT ON COLUMN assistant_model_setting.api_key_encrypted IS
    'AES-256-GCM: 12-byte nonce then ciphertext and tag; the key is in the environment of qopt-api only';
COMMENT ON COLUMN assistant_model_setting.api_key_hint IS 'Last four characters of the key, shown to administrators';

REVOKE SELECT ON assistant_model_setting FROM app_read;
GRANT SELECT (slot, provider, base_url, model, reasoning_effort, input_usd_per_million, output_usd_per_million,
    updated_by_user_id, updated_at) ON assistant_model_setting TO app_read;
GRANT SELECT, INSERT, UPDATE, DELETE ON assistant_model_setting TO svc_api;
