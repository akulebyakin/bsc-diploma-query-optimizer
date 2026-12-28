-- ADR 0098: whether the longest wait of a request with a connection was inside a transaction. If not, and Open Session
-- in View is on, that setting keeps the connection.
-- Security checklist (docs/database/security.md section 3): no new object; the rights on request_event are for the
-- table; no value and no personal data.

ALTER TABLE request_event ADD COLUMN idle_in_transaction boolean,
    ADD CONSTRAINT request_event_idle_ck CHECK (idle_in_transaction IS NULL OR idle_ns IS NOT NULL);
COMMENT ON COLUMN request_event.idle_in_transaction IS
    'Whether idle_ns was inside a transaction; NULL without idle_ns or from an older collector (ADR 0098)';
