# Real-time analytics: live ingest telemetry

Material for the EHU criterion "Real-time analytics". It states what the platform processes in real time, how, with
what delay, and how a reviewer can check each claim. Decision record: [ADR 0047](../decisions/0047-live-ingest-telemetry-over-server-sent-events.md).

## 1. The claim, and what is not claimed
**Real-time:** live ingest telemetry of a project. When a monitored application's collector sends a batch of
executed SQL statements, the project's Connection page shows, without a reload: cumulative statements, batches and
endpoints, the time of the last batch, and batches, statements and statements per second in sliding windows of the
last minute and the last five minutes.

**Not real-time, and not claimed:**

| Part | Why it is not real-time | Delay |
|---|---|---|
| Collector flush (in the monitored application) | Statements are queued and sent in batches | up to `qopt.flush-interval`, default 5 s, or 500 statements, before ingest |
| Automatic analysis (problems, suggestions) | Runs on `batch-received` at most once per `qopt.analysis.min-interval` per project; it reads the whole window of statements (ADR 0018, ADR 0036) | default 5 min |
| Verification of a suggestion | Restores a database copy into a fresh container and repeats the workload (ADR 0005, ADR 0006) | minutes |
| `mv_endpoint_daily_stats` (trend per endpoint and day) | Materialized view refreshed by the worker | `QOPT_ENDPOINT_STATS_REFRESH_INTERVAL`, default 15 min |
| Grafana dashboards | Operations of the platform, not the product interface | Prometheus scrape interval |

**Gap to the diploma application.** The application (`docs/university/diploma-application.md`, row "Real-time
Analytics") and story US6.1 (`docs/requirements/backlog.md`, Should) name real-time display of query metrics: *execution time, frequency, p95 latency per endpoint*. This
work delivers frequency (statements and batches per window) and freshness live; execution time and p95 per endpoint
are shown only by the analysis and by `mv_endpoint_daily_stats`, with the delays above. Extending the live snapshot
with per-endpoint duration percentiles is possible on the same path (`statement_event` rows carry `duration_ns`) but is not
done here.

The research part (verification by replay) is unchanged; the live telemetry tells the user that data arrive and at
what rate, which is what the Connection page needs while an application is being connected.

## 2. Event path
```mermaid
flowchart LR
    subgraph source["Source (monitored Spring application)"]
        app["JDBC call"] --> coll["qopt collector<br/>(normalizes SQL, no bind values)<br/>flush every 5 s or 500 statements"]
    end
    coll -->|"POST /api/v1/ingest/batches<br/>EventBatch JSON, project key"| ingest["qopt-ingest<br/>validate, store in one transaction"]
    ingest -->|"commit"| pg[("PostgreSQL<br/>ingest_batch, statement_event")]
    ingest -->|"after commit: IngestBatchReceived<br/>key = projectId"| kafka[["Kafka topic<br/>qopt.ingest.batch-received"]]
    kafka -->|"group qopt-worker"| worker["qopt-worker<br/>automatic analysis (≤ 1 per 5 min)"]
    kafka -->|"group qopt-api-live"| live["qopt-api LiveIngestListener<br/>read batch + totals"]
    pg -.->|"indexed reads"| live
    live -->|"ZADD, trim to 5 min"| win[("Redis sorted set<br/>qopt:api:live:window:&lt;id&gt;")]
    live -->|"PUBLISH snapshot"| bus(("Redis channel<br/>qopt:api:live:events:&lt;id&gt;"))
    bus -->|"SUBSCRIBE (every replica)"| sse["qopt-api LiveStreams<br/>SseEmitter per browser"]
    sse -->|"text/event-stream via Traefik<br/>event: batch / snapshot / reconnect"| widget["SPA: Live ingest card<br/>(Connection page)"]
    widget -.->|"stream down: GET /live every 5 s"| sse
```

Trigger: every batch the ingest service accepts (HTTP 202) and commits. The event is published after the commit, so
the reader always finds the rows (ADR 0018).

## 3. Source and formats
- **Source:** the in-process collector of the monitored application (`qopt-spring-boot3-starter` /
  `qopt-spring-boot4-starter`, `qopt-collector-core`). SQL is normalized before it leaves the application: inline
  literals become `?`, bind values are never sent, only their shape (`ParamShape`).
- **Ingest request:** `POST /api/v1/ingest/batches` (`Protocol.INGEST_PATH`) with `Authorization: Bearer <project
  key>`; body one `EventBatch` (`qopt-protocol`): `protocolVersion`, `appName`, `collectorVersion`,
  `sentAtEpochMillis`, `droppedEvents`, `statements[]` of `StatementEvent` (`requestId`, `endpoint`,
  `startedAtEpochMillis`, `durationNanos`, `sql`, `params[]`, `location`, `batchSize`, `success`). Answer `202` with
  `{"batchId": …, "statements": …}`. The key is checked against its SHA-256 digest (ADR 0007).
- **Kafka event** (unchanged): `IngestBatchReceived {eventId, schemaVersion, occurredAt, projectId, batchId}` on
  `qopt.ingest.batch-received`, record key = project ID.
- **Live payload** (`LiveIngest`, `docs/api/openapi.yaml`): the body of `GET /api/v1/projects/{id}/live` and the
  `data` of every stream event:

```json
{"projectId": 3, "generatedAt": "2026-12-03T12:00:00.120Z", "totalStatements": 1840, "totalBatches": 19,
 "endpoints": 6, "lastReceivedAt": "2026-12-03T11:59:59.950Z", "lastBatchId": 19,
 "lastMinute": {"seconds": 60, "batches": 1, "statements": 40, "statementsPerSecond": 0.67},
 "lastFiveMinutes": {"seconds": 300, "batches": 3, "statements": 120, "statementsPerSecond": 0.4}}
```
  (illustrative values, not a measurement). Stream events: `snapshot` (on open and every 15 s), `batch` (a stored
  batch changed the figures; `lastBatchId` is that batch), `reconnect` (after 15 min; `data` is `{}`). Each event has
  an `id` (snapshot time in epoch ms). Counts and times only: no SQL text, parameters, keys, tokens or e-mails.

## 4. Layers and technology
| Layer | Where | Technology and why |
|---|---|---|
| Ingestion | `qopt-ingest` (`IngestController`, `IngestService`, `BatchEventPublisher`) → Kafka | Kafka was chosen for the platform's events (ADR 0018): retained log, consumer groups, order per project key. The live listener is one more consumer group, so the worker is not affected |
| Processing | `qopt-api` `live/service` (`LiveIngestListener`, `LiveIngestService`, `LiveWindow`) | Consumer group `qopt-api-live`; per event two indexed reads (batch, totals), sliding windows of 1 and 5 min in a Redis sorted set; idempotent per batch id |
| Storage | PostgreSQL (source of truth), Redis (derived window, expires after 6 min without batches) | Redis is already in the stack for sessions and caches (ADR 0022); a lost window is re-seeded from `ingest_batch` |
| Serving | `qopt-api` `live/web` (`LiveIngestController`, `LiveStreams`), Redis publish/subscribe | Server-Sent Events (`SseEmitter`): one direction is enough, the session cookie works as for REST, EventSource reconnects; Redis pub/sub so that any replica serves any stream (ADR 0047) |
| Presentation | `qopt-web` `entities/project/api/live.ts` (`useLiveIngest`), `widgets/live-ingest/LiveIngestCard.tsx`, Connection page | EventSource, exponential backoff 1 s → 30 s with ±20 % jitter; fallback poll of `getLiveIngest` every 5 s while the stream is down |

**Scaling.**
- Kafka partitions: `QOPT_KAFKA_PARTITIONS` (default 1 on the single VM). Order is per project (record key). Within
  the group `qopt-api-live` at most one consumer per partition is active; more `qopt-api` replicas than partitions are
  idle as consumers but still serve streams.
- Consumer groups: `qopt-worker` (analysis) and `qopt-api-live` (telemetry) each receive every record; neither takes
  records from the other. `qopt-api` (cache eviction listeners) is a third, unrelated group.
- Fan-out: every `qopt-api` replica subscribes to `qopt:api:live:events:*`; a snapshot published once reaches the
  streams on all replicas. Open streams cost no thread each (asynchronous request); `qopt_live_streams` counts them.
- The analysis is not scaled by this work: one analysis at a time per project on a worker, at most every 5 min.

**Limitations.** Each event re-counts `statement_event` and `endpoint` of the project (as `getConnection` does on
every poll); at high batch rates this should be coalesced per project. No limit of open streams per user. The Kafka
group starts at the end of the topic, so events published while no `qopt-api` runs are not replayed (the next
snapshot shows their totals; the window is seeded from the database). Redis pub/sub is at-most-once: a replica that is
disconnected from Redis misses `batch` events and catches up with the next `snapshot` (≤ 15 s).

## 5. Security
- **Authentication:** both operations are under `/api/**`: the browser's `SESSION` cookie (EventSource sends cookies
  of its origin and cannot set headers), or `Authorization: Bearer` of the client `qopt-scripts` for scripts. No
  sign-in: `401` Problem Details before any stream opens (`LiveIngestApiIT.theStreamNeedsASignIn`,
  `ProjectAndUserRoleMatrixIT`).
- **Authorization:** `@Allowed(VIEW)`, the same roles as `getConnection` (`x-qopt-roles` in the contract, checked by
  `OpenApiContractIT`); unknown project: `404` before the stream opens. A stream ends after 15 min with `reconnect`,
  so a deactivated account or a removed role stops receiving at the latest then (the reconnect is authorized again).
- **Project scope:** a stream carries only its project's figures (channel and window per project ID).
- **Masking on the wire:** SQL is normalized in the collector (`SqlNormalizer`); the live payload contains no SQL text
  at all, no parameters, no key or token and no personal data (`LiveIngestApiIT.aStoredBatchReachesTheOpenStream`
  checks the stream body).
- **Proxy:** the stream path has its own Traefik router and service with response flushing on every write
  (`flushinterval: -1`) and no compression; the server writes an event at least every 15 s, below idle timeouts.

## 6. Latency
**Target to argue:** 1-5 s from an accepted batch to the browser. The collector's flush (default 5 s) comes before
the accepted batch and is not part of this delay.

**Method** (`scripts/testing/realtime/measure.sh`, `measure.py`): on the local Docker Compose stack (all services in
containers, requests through the local Traefik on port 8088), the script creates a project and key, opens
`CLIENTS` SSE streams with a bearer token, waits for the first `snapshot` on each, then posts `SAMPLES` real batches
(7 statements each, one per `INTERVAL_MS`) to `/api/v1/ingest/batches`. For every batch and stream it records the
time from the `202` of the ingest service (batch committed) to the arrival of the `batch` event with that
`lastBatchId`, on one monotonic clock of the measuring process. It also copies the server-side histogram
`qopt_live_publish_delay_seconds` (stored batch → snapshot published to Redis). The browser's rendering is not
included; it is one React state update.

**Results:** median 26 ms, p95 40 ms (n = 250, section 6.1).

### 6.1 Results
Run of 3 December 2026 (`results/2026-12-03T162437Z/`: `summary.json`, all 250 samples in `samples.csv`,
`environment.txt`, `server-metrics.txt`).

| Item | Value |
|---|---|
| Commit | `faddd1b`; images `qopt-*:dev` were built from the working tree just before it was committed, with the same code |
| Machine | cloud Linux VM, 4 vCPU Intel Xeon 2.1 GHz, 15.7 GiB, kernel 6.18; Docker 29.9.3; whole stack on this one machine (PostgreSQL, Kafka, Redis, Keycloak, Traefik, four qopt services) |
| Load | 50 batches of 7 statements, one per second; 5 parallel SSE streams on one project; client on the same machine |
| **202 → `batch` event, all streams** | **n = 250, median 26.2 ms, p95 39.7 ms**, min 18.1 ms, max 45.0 ms; 0 events missing |
| 202 → event, first stream only | n = 50, median 26.4 ms, p95 39.8 ms |
| Ingest POST round trip (for scale) | n = 50, median 25.4 ms, p95 36.3 ms |
| Server side, committed batch → published to Redis (`qopt_live_publish_delay_seconds`) | 53 events (50 + 3 of a smoke run before), mean 33 ms, max 308 ms (the first event after start) |

**Interpretation.** On this machine the live path adds about 26 ms (median) and under 40 ms (p95) to an accepted
batch, far inside the 1-5 s target. What a user sees after an SQL call is therefore dominated by the collector's flush
(up to 5 s by default), not by the platform: end to end it is at most about flush interval +
0.05 s. A browser check on the same stack (below) saw the card change 82 ms after the `curl` that posted the batch
was started.

**Limits of this measurement.** One machine, one project, one batch per second, client and server on localhost (no
network latency, no TLS); it says nothing about many projects or high batch rates (see limitations in section 4).
Not measured: latency through the production TLS route (`deploy/compose.prod.yml`), more than one `qopt-api`
replica, and long-running streams beyond a few minutes.

### 6.2 Browser check
`results/2026-12-03-ui-check/` holds four screenshots taken by a Playwright script on the same stack, signed in through
Keycloak as the first administrator: (1) the card "Live" before the first batch, (2) after one posted batch,
"Statements received" 0 → 1 (82 ms after the `curl` started), (3) after `docker compose stop qopt-api`: "Not live" and
"Live data is unavailable." with the time of the last figures, (4) after `docker compose start qopt-api` the card is
"Live" again without a reload (about 26 s, mostly the start of `qopt-api`). The screenshots were taken before commit
"Use the singular for one statement", so they show "1 statements". The stream through the Vite development proxy
(`npm run dev:stack`) was read with `curl -N`: events arrive one by one (first `snapshot` after 0.7 s, then every
15 s), so the proxy does not buffer.

## 7. Criterion map: where and how to verify
Commands assume the repository root, JDK 25, Docker and Node.js 20.19+ (`docs/run-locally.md`).

| Item | Where | How to verify |
|---|---|---|
| Event stream exists | `qopt-ingest` `IngestService`, `BatchEventPublisher`; topic `qopt.ingest.batch-received` (`Topics.java`) | `docker compose up -d`; send a batch (section 8); `docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic qopt.ingest.batch-received --from-beginning --max-messages 1` |
| Processing with short delay | `qopt-api/src/main/java/.../live/service/` (`LiveIngestListener`, `LiveIngestService`, `LiveWindow`) | `./mvnw -pl qopt-api verify -Dit.test=LiveIngestApiIT -Dtest=LiveWindowTest -Dsurefire.failIfNoSpecifiedTests=false` |
| UI updates without reload | `qopt-web/src/widgets/live-ingest/`, `entities/project/api/live.ts`, `pages/settings/ConnectionPage.tsx` | Open `http://localhost:8088/projects/<id>/settings/connection`, send a batch (section 8), watch "Statements received" and "Last minute" change; `cd qopt-web && npx vitest run src/widgets/live-ingest` |
| Short windows and rates | `LiveWindow` (Redis sorted set, 1 and 5 min), `LiveSnapshot.WindowCounts` | `LiveWindowTest`; the card's "Last minute" / "Last 5 minutes" rows; `GET /api/v1/projects/<id>/live` |
| Fan-out to several replicas / clients | `LiveFanOut` (Redis pub/sub), `LiveConfig`, consumer group `qopt-api-live` | Measured with 5 parallel streams on one replica (section 6). Not tested: two `qopt-api` replicas; the design relies on the shared Redis channel (ADR 0047) |
| Own consumer group, worker unaffected | `LiveIngestListener.GROUP` | `LiveIngestApiIT.theLiveListenerHasItsOwnConsumerGroup`; `docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --list` shows `qopt-worker` and `qopt-api-live` |
| Event contract unchanged | `IngestBatchReceived` | `git diff main -- qopt-service-commons` is empty |
| API documented | `docs/api/openapi.yaml` `getLiveIngest`, `streamLiveIngest`, schemas `LiveIngest`, `LiveIngestWindow`; `docs/api/CHANGELOG.md` 0.10.0 | `./mvnw -pl qopt-api verify -Dit.test=OpenApiContractIT -Dsurefire.failIfNoSpecifiedTests=false`; `cd qopt-web && npm run api:check && npx vitest run src/mocks/contract.test.ts` |
| Access control on the stream | `LiveIngestController` (`@Allowed(VIEW)`), `SecurityConfig` | `LiveIngestApiIT.theStreamNeedsASignIn`, `ProjectAndUserRoleMatrixIT`; `curl -i http://localhost:8088/api/v1/projects/1/live/stream` → `401` |
| No SQL, values, keys on the wire | `LiveIngest` schema (counts and times only) | `LiveIngestApiIT.aStoredBatchReachesTheOpenStream`; `curl -N` the stream with a token and read it |
| Stream down is visible | `LiveIngestCard` banner I-16/I-17 (`docs/ux/ux-specification.md`) | With the page open: `docker compose stop qopt-api` → the card shows "Live data is unavailable." and "Not live"; `docker compose start qopt-api` → back to "Live" without reload. Unit test: `LiveIngestCard.test.tsx` |
| Proxy does not buffer | `docker-compose.yml`, `deploy/compose.prod.yml` router `qopt-api-live` | `curl -N` through port 8088 prints the first `snapshot` at once (section 8) |
| Latency measured | `scripts/testing/realtime/`, `docs/realtime/results/` | `scripts/testing/realtime/measure.sh` (section 6) |
| Not real-time parts stated | section 1 of this file | - |

## 8. Manual check (5 minutes)
1. Start the stack: `docker compose up -d` (first time: `docs/run-locally.md`), sign in at `http://localhost:8088`
   as the first administrator, register a project (Projects > Register project) and copy its key and project ID.
2. Open **Project settings > Connection** of the project. The **Live ingest** card shows "Live".
3. Send one batch with the key (the body is a valid `EventBatch`; no real data):

```bash
curl -sS -X POST http://localhost:8088/api/v1/ingest/batches -H "Authorization: Bearer $QOPT_KEY" -H 'Content-Type: application/json' --data '{"protocolVersion":1,"appName":"demo","collectorVersion":"0.1.0","sentAtEpochMillis":0,"droppedEvents":0,"statements":[{"requestId":"r1","endpoint":"GET /owners","startedAtEpochMillis":0,"durationNanos":1000000,"sql":"select o.id from owners o where o.id=?","params":[],"location":null,"batchSize":1,"success":true}]}'
```

4. Within about a second "Statements received" grows by 1, "Last batch" shows the time and "Last minute" counts it;
   the Status card switches to "First queries received" without waiting for its 5-second poll.
5. Cut the API: `docker compose stop qopt-api`. The card shows "Live data is unavailable. Reconnecting
   automatically." and the chip "Not live". `docker compose start qopt-api`: the card returns to "Live" by itself.
6. Read the raw stream with a script token (`QOPT_SCRIPTS_ACCOUNT_EMAIL` set, ADR 0037):

```bash
curl -N -H "Authorization: Bearer $TOKEN" http://localhost:8088/api/v1/projects/$PROJECT_ID/live/stream
```
