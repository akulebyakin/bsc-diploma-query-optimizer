# qopt-ingest

Ingest service (step B4; ADR 0017, 0018, 0020, 0022, 0023). Spring Boot 4, Java 25, virtual threads.

```mermaid
flowchart LR
    C[Collector starter] -->|POST /api/v1/ingest/batches<br/>project key| I[qopt-ingest]
    I -->|key digest| R[(Redis cache)]
    I -->|one transaction, JDBC batch| P[(PostgreSQL)]
    I -->|after commit: IngestBatchReceived| K{{Kafka}}
    K -->|ProjectKeyRotated| I
```

Contract: `qopt-protocol/README.md`.

## Run
```bash
./mvnw -pl qopt-ingest -am package -DskipTests
QOPT_DB_INGEST_PASSWORD=... QOPT_REDIS_PASSWORD=... java -jar qopt-ingest/target/qopt-ingest-*-exec.jar
```
Needs PostgreSQL (schema from the `qopt-migrate` job), Kafka and Redis; full stack: `docs/run-locally.md`.

| Variable | Default | Meaning |
|---|---|---|
| `QOPT_DB_URL` | `jdbc:postgresql://localhost:55433/qopt` | platform database |
| `QOPT_DB_INGEST_USER` | `qopt_ingest` | login role, member of `svc_ingest` (migration V14) |
| `QOPT_DB_INGEST_PASSWORD` | none | password of that role; required |
| `QOPT_DB_INGEST_POOL_SIZE` | `10` | connection pool size (explicit: virtual threads add no database capacity, ADR 0020) |
| `QOPT_KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers |
| `QOPT_KAFKA_MAX_BLOCK_MS` | `5000` | longest wait for broker metadata in a request when Kafka is down |
| `QOPT_KAFKA_TOPIC_PARTITIONS`, `QOPT_KAFKA_TOPIC_REPLICAS` | `1`, `1` | layout of the topics this service creates if missing |
| `QOPT_REDIS_HOST`, `QOPT_REDIS_PORT`, `QOPT_REDIS_PASSWORD`, `QOPT_REDIS_TIMEOUT` | `localhost`, `6379`, none, `2s` | Redis |
| `QOPT_VIRTUAL_THREADS` | `true` | request handling on virtual threads (ADR 0020); `false` only for the comparison in `docs/testing/load/README.md` |
| `QOPT_INGEST_PORT` | `8080` | HTTP port of the ingest endpoint |
| `QOPT_MANAGEMENT_PORT` | `8081` | Actuator (`health`, `info`, `prometheus`); never routed by the reverse proxy |
| `QOPT_INGEST_MAX_BODY_SIZE` | `8MB` | larger requests get `400` |
| `QOPT_INGEST_MAX_STATEMENTS` | `5000` | batches with more statements get `400` |
| `QOPT_INGEST_MAX_CONNECTIONS` | `200` | concurrent connections (see Memory) |
| `QOPT_INGEST_KEY_CACHE_TTL` | `10m` | fallback lifetime of a cached key digest (ADR 0022) |

The `qopt.ingest.*` settings are validated at start-up (`IngestProperties`); an invalid value stops the service.

## Answers
| Status | When |
|---|---|
| `202` | stored; body `{batchId, statements}` |
| `401` | missing or invalid key (`WWW-Authenticate: Bearer`); also every other path; nothing read |
| `400` | malformed JSON; contract violation; unknown field (could carry a value, NFR4); unknown `protocolVersion`; body > `QOPT_INGEST_MAX_BODY_SIZE` or > `QOPT_INGEST_MAX_STATEMENTS`; field longer than its column; NUL; timestamp outside 1970..9999; `lineNumber` < -1 |
| `415` | content type not `application/json` |
| `500` | database failure: rollback, no event, only the exception type logged (messages contain the row) |

## Storage
A batch and its statements are stored in one transaction in the workload tables (third normal form since `V7`):
`ingest_batch`, `statement_event` and, stored once per project and referenced, `statement_text`, `query_fingerprint`,
`endpoint` and `code_location` (`docs/database/design.md` section 2). Shared rows: `INSERT ... ON CONFLICT DO NOTHING`
in sorted key order (no duplicates from parallel batches). Fingerprint: `StatementFingerprint` of
`qopt-service-commons`, shared with the worker's analysis (ADR 0029).

## Events (ADR 0018) and key cache (ADR 0022)
| Item | Behaviour |
|---|---|
| `IngestBatchReceived` | after commit to `qopt.ingest.batch-received` `{eventId, schemaVersion, occurredAt, projectId, batchId}`, key = project, JSON without type headers, idempotent producer, `acks=all`. Failure → `qopt_events_publish_failures_total{topic}`, still `202`, no retry (database is the source of truth) |
| `ProjectKeyRotated` | from the API on `qopt.project.key-rotated`; clears the whole key cache (the event names the project, not the digest); group `qopt-ingest`; after 2 retries → `.DLT` |
| Key cache | `qopt:ingest:projectByKeyDigest::<sha256>` → project ID, TTL `QOPT_INGEST_KEY_CACHE_TTL`; unknown keys not cached; Redis failure on read/write → database; failure to clear → rethrown (event retried) |

## Observability (ADR 0023)
ECS JSON logs with `traceId`/`spanId` (also in Kafka headers). Never logged: bodies, SQL, parser messages, keys; only
project ID, batch ID, counts. Meters on `:8081/actuator/prometheus` (plus Spring Boot defaults):

| Meter | Tags |
|---|---|
| `qopt_ingest_batches_total` | `result` = `accepted`, `rejected` (400), `unauthorized` (401), `failed` (500) |
| `qopt_ingest_statements_total` | - |
| `qopt_events_publish_failures_total` | `topic` |


## Memory
The body is buffered (up to `QOPT_INGEST_MAX_BODY_SIZE`) and parsed into records: one request can hold a few times
that in heap. With virtual threads `QOPT_INGEST_MAX_CONNECTIONS` (200) bounds requests in flight; lower it or the body
limit for a small heap.

## Tests
| Test | Covers |
|---|---|
| `*Test` (no Docker) | validation; controller with mocked storage (auth, limits, parsing, meters, no SQL or key in logs); publisher; meters; key lookup and format; rotation listener; cache error handler; Kafka beans; fingerprint; configuration |
| `IngestIT` (`postgres:18.0`, `apache/kafka:4.1.1`, `redis:8.2.2-alpine`, over HTTP) | valid batch stored, one event (key, fields, trace header), digest cached; bad key → 401, oversized or malformed → 400, nothing stored, no event (with positive controls); rotated key accepted until the event, refused after; database failure → 500, rollback, no event; NFR4 scan of text columns and logs; Actuator only on the management port |
