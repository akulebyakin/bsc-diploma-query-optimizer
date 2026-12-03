-- T3 of PLAN.md "Next engineering phase" (ADR 0027 and its amendment of 2026-11-30): the AI assistant proposes
-- candidates for full-scan problems; each answer is stored with what is needed to judge and repeat it (provider,
-- model, hash of the prompt, token counts, the raw answer and why it was or was not used), and the recommendations it
-- produced are linked to it. Candidates are ordinary recommendations with origin = 'ASSISTANT' that go through the
-- same verification as the detector's (no change to recommendation).
-- Security checklist (docs/database/security.md section 3):
--   1. Both tables are evidence: svc_worker SELECT, INSERT; no service UPDATE or DELETE.
--   2. No personal data or secrets: the prompt is stored only as its SHA-256; the answer holds SQL with placeholders
--      and text of the model, never bind values (they are never collected, US1.4); app_read reads both.
--   3. No function.
--   4. svc_worker writes both, svc_api reads both; svc_ingest nothing.
--   5./6. DatabasePrivilegesIT, docs/database/sql and the data dictionary change with this migration.

CREATE TABLE assistant_answer (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id      bigint       NOT NULL,
    problem_id      bigint       NOT NULL,
    provider        varchar(50)  NOT NULL CHECK (btrim(provider) <> ''),
    model           varchar(200),
    prompt_sha256   char(64)     NOT NULL CHECK (prompt_sha256 ~ '^[0-9a-f]{64}$'),
    input_tokens    integer      CHECK (input_tokens >= 0),
    output_tokens   integer      CHECK (output_tokens >= 0),
    outcome         varchar(20)  NOT NULL CHECK (outcome IN ('USED', 'NO_ANSWER', 'INVALID', 'UNSAFE')),
    outcome_note    text,
    answer          jsonb,
    answered_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT assistant_answer_problem_fk FOREIGN KEY (problem_id, project_id)
        REFERENCES problem (id, project_id) ON DELETE CASCADE,
    CONSTRAINT assistant_answer_id_project_uq UNIQUE (id, project_id)
);
CREATE INDEX assistant_answer_problem_prompt_idx ON assistant_answer (problem_id, prompt_sha256);
COMMENT ON TABLE assistant_answer IS
    'Answer of the AI assistant for one problem (ADR 0027): provider, model, prompt hash, tokens, outcome; append-only';

CREATE TABLE assistant_recommendation (
    answer_id         bigint NOT NULL,
    recommendation_id bigint NOT NULL,
    project_id        bigint NOT NULL,
    CONSTRAINT assistant_recommendation_pk PRIMARY KEY (answer_id, recommendation_id),
    CONSTRAINT assistant_recommendation_answer_fk FOREIGN KEY (answer_id, project_id)
        REFERENCES assistant_answer (id, project_id) ON DELETE CASCADE,
    CONSTRAINT assistant_recommendation_recommendation_fk FOREIGN KEY (recommendation_id, project_id)
        REFERENCES recommendation (id, project_id) ON DELETE CASCADE
);
CREATE INDEX assistant_recommendation_recommendation_idx ON assistant_recommendation (recommendation_id);
COMMENT ON TABLE assistant_recommendation IS
    'Recommendations an assistant answer produced (ADR 0027); append-only';

GRANT SELECT, INSERT ON assistant_answer, assistant_recommendation TO svc_worker;
GRANT SELECT ON assistant_answer, assistant_recommendation TO svc_api;
