-- DEF-83: the collector no longer numbers statements with auto-commit (ADR 0105). Only the comment changes.
COMMENT ON COLUMN statement_event.transaction_no IS
    'Number of the transaction within the request or run; NULL with auto-commit, outside a request or from an older collector (ADR 0105)';
