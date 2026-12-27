# ADR 0047: Live ingest telemetry over Server-Sent Events, with Redis as window and fan-out

- Status: accepted (2026-12-27: in production since 2026-12-08, two replicas checked, amendment below)
- Date: 2026-12-03
- Amends ADR 0018 (a second consumer group on `qopt.ingest.batch-received`) and ADR 0022 (one more use of Redis).

## Context
The criterion "Real-time analytics" asks for an event stream, processing with short delay and a user interface that
updates without a reload. The platform already has a real event stream: the collector posts batches to
`qopt-ingest`, which commits them to PostgreSQL and publishes `qopt.ingest.batch-received` to Kafka (ADR 0018). The
SPA only polls REST (`getConnection` every 5 s until the first statements arrive). Analysis runs at most once per
`qopt.analysis.min-interval` (5 min) and verification restores a database copy; neither is real-time, and making them
real-time would change the research method (ADR 0005, ADR 0006). Grafana shows operations, not the product.

The claim is therefore limited to **live ingest telemetry of a project**: cumulative statement, batch and endpoint
counts, the time of the newest batch, and batches and statements in sliding windows of one and five minutes. Not
problems, suggestions or verdicts.

Constraints: `qopt-api` can run as more than one replica (sessions in Redis, ADR 0022); the worker's consumer group
must keep every `batch-received` record; the event contract stays unchanged; no SQL text, bind values, keys or
personal data on the wire to the browser.

## Options
Transport to the browser:

| Criterion | A. Server-Sent Events | B. WebSocket | C. Shorter REST polling |
|---|---|---|---|
| Direction needed | server to browser only: fits | both: more than needed | - |
| Authentication | same session cookie as REST (EventSource sends cookies of the origin) | cookie on the handshake; a separate protocol to secure (origin checks, CSRF of the handshake) | unchanged |
| Spring MVC support | `SseEmitter`, no new dependency | `spring-websocket`, STOMP or raw handler | - |
| Proxy (Traefik) | plain HTTP response; must not be buffered | upgrade must pass | - |
| Reconnect | built into EventSource; the client adds backoff | client code | - |
| Delay | push, bounded by processing | push | up to the poll interval, and load grows with it |

Where the window and the fan-out live:

| Criterion | D. Redis sorted set per project + Redis publish/subscribe | E. In-memory per replica | F. Second Kafka group per replica |
|---|---|---|---|
| Several `qopt-api` replicas | every replica serves every stream | only the replica that consumed the record | each replica needs its own group id; groups multiply and stay behind in the broker |
| New infrastructure | none (Redis is in the stack) | none | none |
| Source of truth | database; window is derived and re-seeded from `ingest_batch` | database | database |

## Decision
Options A and D.
- **Ingestion:** `LiveIngestListener` in `qopt-api` reads `qopt.ingest.batch-received` in its own consumer group
  `qopt-api-live` (never `qopt-worker`, so no record is taken from the automatic analysis; not `qopt-api`, which other
  listeners use). A new group starts at the end of the topic (`auto.offset.reset=latest`). A failure is counted and
  logged, never retried and never sent to the dead-letter topic of this topic, which the worker owns.
- **Processing:** for each event the batch and the project's totals are read from PostgreSQL (committed before the
  event, ADR 0018), the batch is added to the sorted set `qopt:api:live:window:<projectId>` (member
  `<batchId>:<statements>`, score = time stored), entries older than five minutes are removed, and the snapshot is
  computed. Redelivery adds nothing (the member is the batch id). An empty or lost window is seeded from
  `ingest_batch` through its index `(project_id, received_at)`.
- **Serving:** the snapshot is published on `qopt:api:live:events:<projectId>`; every replica subscribes to the
  pattern and writes it to its open streams as event `batch`. Each stream also gets `snapshot` at once and every
  15 s (windows slide, proxies see traffic) and `reconnect` after 15 min, so that the session and the role are checked
  again. `GET /projects/{id}/live` returns the same snapshot for scripts and as the SPA's fallback.
- **Access:** both operations have `@Allowed(VIEW)`, as `getConnection`; the browser uses the session cookie, scripts
  a bearer token. The async dispatch that ends a stream is permitted, because the request was authorized when it
  started.
- **Proxy:** a dedicated Traefik router and service for `^/api/v1/projects/[0-9]+/live/stream$` with
  `responseforwarding.flushinterval=-1`; no compression middleware on the path.

## Consequences
- Delay from a committed batch to the browser is Kafka delivery + two short queries + Redis publish + one HTTP write;
  the collector's flush interval (default 5 s) comes before it. Measured in `docs/realtime/README.md`.
- Redis now holds derived counts besides sessions and caches; losing it loses windows for a moment (re-seeded from
  the database) and, as before, the sessions.
- Each `batch-received` event costs two indexed reads on `ingest_batch` and counts over `statement_event` and
  `endpoint` of the project (the same counts `getConnection` makes on every poll). At high batch rates per project this
  should be coalesced; not needed at the load of the diploma (limitation, `docs/realtime/README.md`).
- Streams are held by the servlet container without a thread per stream (async request); the number of open streams
  is visible as `qopt_live_streams`. There is no limit per user yet (limitation).
- The contract grows by two operations (0.9.0, additive); the SPA keeps REST as fallback while the stream is down and
  says that live data is unavailable.

## Amendment 2026-12-07: statement time per endpoint
US6.1 names execution time and p95 per endpoint; the first version delivered counts and rates only. The snapshot
now also carries `slowestEndpoints`: statements, distinct requests, mean and `percentile_cont(0.95)` of
`duration_ns` per endpoint over the batches received in the last five minutes, at most five endpoints, highest p95
first (the definitions of `mv_endpoint_daily_stats`).

- **Chosen:** one query on every snapshot (`ingest_batch` by `(project_id, received_at)`, `statement_event` by
  `batch_id`). The rows are committed before the event (ADR 0018), so the batch that caused the event is included;
  every replica computes the same values; no new table, index, migration or Redis structure.
- **Rejected:** per-endpoint histograms in Redis, updated per batch. Cheaper per event, but an exact percentile
  needs every duration, and a bucketed one would differ from the daily statistics; more state to seed after a loss.
- **Consequence:** the cost per event and per 15 s refresh of an open stream grows with the statements of the last
  five minutes (a sort per endpoint). Not measured; at a high rate the result should be cached per project for a
  few seconds or moved to bucketed histograms.
- **Payload:** endpoint names (route templates) are now on the wire besides counts and times; still no SQL text,
  parameters or keys.

## Amendment 2026-12-27: two replicas and load
Checked with two replicas of `qopt-api`, 350 statements per second, 20 streams and 1,000,000 stored statements
(`docs/realtime/README.md`, section 5): median 39 ms, no event lost, also when one replica is stopped and started. Three
changes came out of it:

- **Totals:** the sum of `ingest_batch.statement_count` instead of a count over `statement_event`, which took longer with
  every statement ever stored. Coalescing of events is not needed at this load.
- **Shutdown:** a stopping replica ends its streams before the graceful shutdown starts, which would wait for them.
- **Client:** a stream without a first event for 5 s, or without any for 35 s, is opened again.
