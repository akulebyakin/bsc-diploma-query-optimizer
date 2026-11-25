# qopt-ingest

Ingest service (step B4 of `docs/backend/implementation-plan.md`; ADR 0017, 0018, 0020, 0022, 0023). It accepts the
batches of the collector starters on `POST /api/v1/ingest/batches` (contract: `qopt-protocol/README.md`), checks the
project key, stores the batch with JDBC batch inserts and publishes `IngestBatchReceived` to Kafka after the commit.
Spring Boot 4 on Java 25 with virtual threads. The code moved here from `qopt-platform` (`ingest/*`, the project-key
filter and principal, the key lookup); the platform no longer serves this endpoint.

## Run
```bash
./mvnw -pl qopt-ingest -am package -DskipTests
QOPT_DB_INGEST_PASSWORD=... QOPT_REDIS_PASSWORD=... java -jar qopt-ingest/target/qopt-ingest-*-exec.jar
```
The schema must exist (the `qopt-migrate` job applies it); the service has no Flyway. It needs PostgreSQL, Kafka and
Redis; the full local stack comes with step B13.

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
- `202` stored, body `{batchId, statements}`;
- `401` missing or invalid key (`WWW-Authenticate: Bearer`), nothing read or stored;
- `400` malformed JSON, contract violation (e.g. missing `appName`, negative duration), unknown field (a field outside
  the contract could carry a value, NFR4), unknown `protocolVersion`, body larger than `QOPT_INGEST_MAX_BODY_SIZE` or
  more than `QOPT_INGEST_MAX_STATEMENTS` statements, field longer than its column, NUL character in a string,
  timestamp outside 1970-01-01..9999-12-31, `lineNumber` below -1; nothing stored;
- `415` content type other than `application/json`;
- `500` database failure (should not happen for a validated batch); the transaction is rolled back, no event is
  published and only the exception type is logged, because database messages contain the bound row.

Every other path of the application port answers `401`.

## Storage
A batch and its statements are stored in one transaction in the workload tables (third normal form since `V7`):
`ingest_batch`, `statement_event` and, stored once per project and referenced, `statement_text`, `query_fingerprint`,
`endpoint` and `code_location` (`docs/database/design.md` section 2). Shared rows are created with
`INSERT ... ON CONFLICT DO NOTHING` in sorted key order, so parallel batches with the same SQL create no duplicates.
The fingerprint is computed here with `StatementFingerprint` of `qopt-service-commons`, the one implementation that the
analysis of `qopt-worker` also uses to group statements (ADR 0029); before step B11 each service had a copy and a test
compared them.

## Events (ADR 0018)
- After the commit, `IngestBatchReceived {eventId, schemaVersion, occurredAt, projectId, batchId}` goes to
  `qopt.ingest.batch-received`, key = project ID, JSON without type headers, producer idempotence on, `acks=all`.
  A failed publish increments `qopt_events_publish_failures_total{topic}` and is logged; the request still answers
  `202` and is not retried (the database is the source of truth).
- `ProjectKeyRotated` on `qopt.project.key-rotated` (published by the API service, step B8) clears the key cache, so
  an old key is refused at once. Consumer group `qopt-ingest`; a record that still fails after two retries goes to
  `qopt.project.key-rotated.DLT`.

## Key cache (ADR 0022)
`projectByKeyDigest` in Redis, keys `qopt:ingest:projectByKeyDigest::<SHA-256 hex of the key>`, value the project ID
as JSON, TTL `QOPT_INGEST_KEY_CACHE_TTL`. Unknown keys are not cached. The rotation event names the project, not the
old digest, so the whole cache is cleared (key rotation is rare). A Redis failure on read or write falls back to the
database (logged without the key); a failure to clear the cache is rethrown, so the event is retried.

## Observability (ADR 0023)
ECS JSON logs on the console with `traceId` and `spanId` (Micrometer Tracing with the OpenTelemetry bridge, no
exporter); the trace context also travels in the Kafka record headers. Request bodies, SQL text, parser messages and
keys are never logged; log lines carry project ID, batch ID and counts. Meters on `:8081/actuator/prometheus`:

| Meter | Tags |
|---|---|
| `qopt_ingest_batches_total` | `result` = `accepted`, `rejected` (400), `unauthorized` (401), `failed` (500) |
| `qopt_ingest_statements_total` | - |
| `qopt_events_publish_failures_total` | `topic` |

plus the Spring Boot defaults (`http_server_requests_seconds` with histogram buckets, JVM, Hikari, Kafka clients).

## Memory
The body is buffered in full (up to `QOPT_INGEST_MAX_BODY_SIZE`) and then parsed into records, so one in-flight request
can hold a few times that limit in heap (not measured). With virtual threads the Tomcat thread pool no longer bounds
the number of requests in flight; `QOPT_INGEST_MAX_CONNECTIONS` (default 200, the bound the platform had with 200
platform threads) does. Lower it or the body limit for a small heap; measurements come with steps B13 and B17.

## Tests
- `*Test` (no Docker): batch validation, controller with mocked storage (authentication, limits, parsing, meters, no
  SQL or key in logs), event publisher (success, failed future, exception), meters, service, key lookup, key format,
  rotation listener, cache error handler, Kafka beans, fingerprint text, configuration validation.
- `IngestIT` (Testcontainers `postgres:18.0`, `apache/kafka:4.1.1`, `redis:8.2.2-alpine`; the service on random ports,
  called over HTTP): valid batch stored and exactly one event published (key, fields, no type header, trace header),
  key digest cached; invalid, malformed or missing key -> 401, nothing stored, no event (with a positive control);
  oversized, too many statements or malformed -> 400, nothing stored, no event; rotated key still accepted from the
  cache until the event, refused right after it, new key accepted; database failure -> 500, rollback, no event;
  NFR4 scan of all text columns and of the log output for the key and for values put into refused requests (with a
  positive control); Actuator and meters on the management port only.
