-- Schema part of the injected defects of the JHipster sample (docs/experiments/evaluation).
-- J-I4: table of the TransferLog entity and its sequence with increment 1
CREATE SEQUENCE IF NOT EXISTS transfer_log_seq INCREMENT BY 1;
CREATE TABLE IF NOT EXISTS transfer_log (
  id              BIGINT PRIMARY KEY,
  bank_account_id BIGINT,
  note            VARCHAR(255)
);
-- J-I7: two identical indexes on bank_account (name)
CREATE INDEX IF NOT EXISTS bank_account_name_idx ON bank_account (name);
CREATE INDEX IF NOT EXISTS idx_bank_account_name ON bank_account (name);
ANALYZE;
