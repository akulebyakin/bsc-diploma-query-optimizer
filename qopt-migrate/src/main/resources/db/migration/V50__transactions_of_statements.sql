-- ADR 0105: which statements of a request were in one transaction, and one held connection problem per endpoint.
-- Security checklist (docs/database/security.md section 3): no new object; the rights on statement_event are for the
-- table; a number without a meaning outside its request, so no value and no personal data.

ALTER TABLE statement_event ADD COLUMN transaction_no integer
    CONSTRAINT statement_event_transaction_ck CHECK (transaction_no >= 1);
COMMENT ON COLUMN statement_event.transaction_no IS
    'Number of the transaction within the request or run; with auto-commit every statement has its own; NULL outside a request or from an older collector (ADR 0105)';

-- HELD_CONNECTION was one problem per statement and is now one per endpoint. One of the older problems of an endpoint
-- gets the new key and keeps its history: an open one before a marked one, so that a mark for one place in the code does
-- not hide the others, then the one found last. Key: Problem.key() of qopt-worker.
UPDATE problem p
   SET problem_key = encode(sha256(convert_to('HELD_CONNECTION' || E'\n\x01' || 'connection' || E'\n' || k.endpoint,
                                              'UTF8')), 'hex')
  FROM (SELECT DISTINCT ON (h.project_id, h.endpoint_id) h.id, e.name AS endpoint
          FROM problem h
          JOIN endpoint e ON e.id = h.endpoint_id
         WHERE h.type = 'HELD_CONNECTION'
         ORDER BY h.project_id, h.endpoint_id, h.status = 'OPEN' DESC, h.last_detected_at DESC, h.id) k
 WHERE p.id = k.id;
