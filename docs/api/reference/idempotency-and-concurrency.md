# Idempotency and concurrency

The API has no `Idempotency-Key` header. This page says, per operation, what happens when a request is repeated
(e.g. a client retries after a timeout) and how concurrent changes are detected.

## 1. Per operation
| Operation | Repeating the same request | Why |
|---|---|---|
| Every `GET` | Safe | No side effects; caches change only what is shown, never the data |
| `PATCH /verifications/{id}` `{"status":"CANCELLED"}` | Second call gives 409 `VERIFICATION_NOT_CANCELLABLE`; the state stays CANCELLED | Compare-and-set from QUEUED |
| `PATCH /users/{id}` `{"active":false}` | Idempotent: an inactive account is returned unchanged | Same target state |
| `POST /projects` | Second call gives 409 `PROJECT_NAME_TAKEN`; one project exists | Unique name in any letter case |
| `POST /suggestions/{id}/verifications` | Second call gives 409 `VERIFICATION_RUNNING` with the first job's id while it is queued or running; after it finished, a new verification is created | Unique index on the active job of a suggestion |
| `POST /suggestions/{id}/decision` | Second call gives 409 `DECISION_CONFLICT` (the status no longer equals `expectedStatus`); nothing is written twice | Optimistic check, see section 2 |
| `POST /projects/{id}/snapshots` | Second call gives 409 `SNAPSHOT_EXISTS` | Unique content (SHA-256) per project |
| `POST /users` | Second call gives 409 `EMAIL_TAKEN` | Unique e-mail in any letter case |
| `POST /projects/{id}/access-key` | **Not idempotent**: every call creates a new key and invalidates the previous one | A key is shown once by design |
| `POST /projects/{id}/analyses` | Every call publishes a request; the worker may run an analysis per request | Nothing is stored for the request |

So a client may safely retry every operation except `createAccessKey`; for that one, a lost response means the new
key is lost too: call it again and use the newest key. For the others, a 409 after a retry tells the client that the
first attempt succeeded.

## 2. Concurrent decisions (optimistic concurrency)
Two tech leads may look at the same suggestion. A decision carries `expectedStatus`, the status the client showed.
The server locks the suggestion row, compares, and writes only when they match; otherwise it answers
409 `DECISION_CONFLICT` with `currentStatus`, `decidedAt` and, for a change by a user, `decidedBy`
([example](../examples/decide/409-status-changed.json)).

```mermaid
sequenceDiagram
  participant L1 as Tech lead 1
  participant L2 as Tech lead 2
  participant A as qopt-api
  L1->>A: POST decision ACCEPT, expectedStatus VERIFIED
  L2->>A: POST decision REJECT, expectedStatus VERIFIED
  A-->>L1: 200, status ACCEPTED (row locked, compared, written)
  A-->>L2: 409 DECISION_CONFLICT, currentStatus ACCEPTED, decidedBy "A. P."
  L2->>A: GET /suggestions/{id}
  Note over L2: shows the new status, decides again if still wanted
```

This is the same idea as HTTP `If-Match` with an ETag, carried in the body because the status is the version the
user saw. The API does not send `ETag` headers.

## 3. Other concurrency rules
- **Verification queue.** The worker claims a job with `SELECT ... FOR UPDATE SKIP LOCKED`, so two workers never run the
  same job; a cancel that races with the claim either wins (CANCELLED) or loses (409).
- **Project names and e-mails.** The uniqueness check and the insert can race; the database constraint decides, and
  the loser gets the same 409 as a sequential duplicate.
- **Events.** Kafka delivers at least once; consumers use the event id and the database state, so a redelivered event
  does not run a job twice.
