# qopt-platform

Spring Boot 4 platform (ADR 0007, ADR 0008). Implemented so far: project registration with ingest tokens (US7.1) and the ingest API with storage (PLAN.md Phase 2a steps 4 and 6). Detection, recommendations, verification and the problem list come in later steps.

## Run
```bash
docker compose up -d                                   # metadata database on 127.0.0.1:55433
QOPT_ADMIN_PASSWORD=<choose one> ./mvnw -pl qopt-platform -am spring-boot:run
```
`QOPT_ADMIN_PASSWORD` is required; the platform does not start without it. Other settings: `.env.example`.

## Access (NFR5)
| Path | Authentication | CSRF |
|---|---|---|
| `POST /api/v1/ingest/batches` | `Authorization: Bearer <project token>` only; admin credentials are not accepted | off (non-browser client) |
| everything else (`/`, `/projects`, `POST /api/v1/projects`) | administrator, HTTP Basic (`QOPT_ADMIN_USER`, `QOPT_ADMIN_PASSWORD`) | on |

## Register a project
UI: open `/projects`, enter a name. The token is shown once on the result page and cannot be recovered; only its SHA-256 digest is stored.

REST: `POST /api/v1/projects` with `{"name": "..."}` answers `201` with `{id, name, createdAt, token}`; `409` for a taken name, `400` for a blank name. CSRF protection is on for this endpoint, so a non-browser client first reads the CSRF token from the `/projects` form (keeping the session cookie) and sends it as `X-CSRF-TOKEN`.

## Ingest
Contract: `qopt-protocol/README.md`. Answers:
- `202` stored, body `{batchId, statements}`;
- `401` missing or invalid token, nothing read or stored;
- `400` malformed JSON, contract violation (e.g. missing `appName`, negative duration), unknown field (a field outside the contract could carry a value, NFR4), unknown `protocolVersion`, body larger than `QOPT_INGEST_MAX_BODY_SIZE` (default 8 MB) or more than `QOPT_INGEST_MAX_STATEMENTS` statements (default 5000), field longer than its column, NUL character in a string, timestamp outside 1970-01-01..9999-12-31, `lineNumber` below -1; nothing stored;
- `415` content type other than `application/json`;
- `500` database failure (should not happen for a validated batch); the transaction is rolled back and only the exception type is logged, because database messages contain the bound row.

Memory: the body is buffered in full (up to `QOPT_INGEST_MAX_BODY_SIZE`) and then parsed into records, so one in-flight request can hold a few times that limit in heap (roughly 30-40 MB at the 8 MB default, not measured); concurrent requests are bounded only by the Tomcat thread pool (200 by default). Lower the limit or the pool if the platform runs with a small heap.

A batch and its statements are stored in one transaction (`ingest_batch`, `statement_event`, migration `V3__ingest.sql`). Request bodies, SQL text and parser messages are never logged; log lines carry project id, batch id and counts.

## Tests
- `*Test` (no Docker): token generation and digest, batch validation, ingest controller with mocked storage, `EndpointSecurityTest` (NFR5: every mapped endpoint is 401 without credentials).
- `*IT` (Testcontainers `postgres:18.0`): registration -> ingest -> rows, invalid token -> 401 and no rows, malformed or oversized batch -> 400 and no rows, UI registration; `MetadataDbScannerIT` (NFR4 at platform level).
- `testsupport.MetadataDbScanner` searches every `text`, `varchar`, `char` and `jsonb` column of the metadata database for marker strings; reuse it for the end-to-end NFR4 test.
