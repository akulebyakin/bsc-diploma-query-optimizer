# Real-time analytics: live ingest telemetry

Material for the EHU criterion "Real-time analytics".

**Claim.** When a monitored application sends a batch of executed SQL statements, the project's Connection page
shows the new counts, rates and the statement execution time per endpoint (mean and p95) without a reload.

| Status on 2026-12-08 | |
|---|---|
| Code | merged to `main` with pull request #262 (2026-12-05); the repository is public |
| Decision record | [ADR 0047](../decisions/0047-live-ingest-telemetry-over-server-sent-events.md), status **proposed** (not yet accepted by the owner) |
| Deployment | `https://qopt.kulebiakin.com` since 2026-12-07 (`docs/backend/deployment.md`, section 11.8); the deployed commits contain #262. Without a sign-in `GET /api/v1/projects/1/live` and `/live/stream` answer `401` there (checked 2026-12-07). **Checked signed in on 2026-12-08** as the demo account: the stream answers `200`, the card shows "Live" and changes without a reload ([section 7](#7-live-demonstration-in-production)) |
| Latency | measured only on the local Docker Compose stack, 2026-12-03: median 26.2 ms, p95 39.7 ms, n = 250 ([section 5](#5-latency)). In production only the server-side part was read (2026-12-08, 14 events); the delay to the browser through the TLS route is **not measured** |
| Per endpoint | statements, requests, mean and p95 of the statement execution time over the last five minutes are live since 2026-12-07 (pull request 276; [section 2](#2-what-is-live-and-what-is-not)). Seen in production on 2026-12-08 with synthetic batches ([section 7](#7-live-demonstration-in-production)). The local latency run of section 5 predates this addition and was not repeated |

## 1. Criterion map: where and how to verify
Commands assume a running local stack ([section 6](#6-how-to-reproduce)). `live/` is
`qopt-api/src/main/java/io/github/akulebyakin/qopt/api/live/`; `LiveIngestApiIT` and `LiveWindowTest` are in the
same package under `src/test`.

| Criterion item | Where implemented | How to check |
|---|---|---|
| Real event type in near real time | `qopt-ingest` (`IngestService`, `BatchEventPublisher`); topic `qopt.ingest.batch-received` (`Topics.java`) | Send a batch (section 6), then `docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic qopt.ingest.batch-received --from-beginning --max-messages 1` |
| Event path, source, format documented | sections 3 and 4 of this file | - |
| Real-time data and target delay stated | sections 2 and 5 | - |
| Backend: real-time delivery (SSE) | `live/web/LiveIngestController`, `LiveStreams`; operation `streamLiveIngest` | `curl -N` on the stream (section 6, step 6); `LiveIngestApiIT.aStoredBatchReachesTheOpenStream` |
| Backend: events processed as they arrive | `live/service/LiveIngestListener`, `LiveIngestService`, `LiveWindow` | `./mvnw -pl qopt-api verify -Dit.test=LiveIngestApiIT -Dtest=LiveWindowTest -Dsurefire.failIfNoSpecifiedTests=false` |
| Backend: endpoint with the current state | `GET /api/v1/projects/{id}/live` (`getLiveIngest`, `docs/api/openapi.yaml`) | `LiveIngestApiIT.theSnapshotCountsTheStoredBatches`; `OpenApiContractIT` |
| Backend: processing isolated | package `live/` (`service`, `web`, `persistence`) of `qopt-api`; own consumer group `qopt-api-live` | `LiveIngestApiIT.theLiveListenerHasItsOwnConsumerGroup`; `kafka-consumer-groups.sh --bootstrap-server localhost:9092 --list` shows `qopt-worker` and `qopt-api-live` |
| Frontend: updates without reload | `qopt-web/src/widgets/live-ingest/`, `entities/project/api/live.ts`, `pages/settings/ConnectionPage.tsx` | Section 6, steps 2 to 4; screenshots 1 and 2; `cd qopt-web && npx vitest run src/widgets/live-ingest` |
| Frontend: message when the connection is lost | `LiveIngestCard` (banner I-16/I-17, `docs/ux/ux-specification.md`) | Section 6, step 5; screenshots 3 and 4; `LiveIngestCard.test.tsx` |
| Layers, technology choice, scaling, security described | section 4; ADR 0047 (options compared) | - |
| Windowed aggregates | `LiveWindow` (Redis sorted set, 1 and 5 min), `LiveSnapshot.WindowCounts` | `LiveWindowTest`; rows "Last minute" and "Last 5 minutes" of the card |
| Execution time and p95 per endpoint | `LiveIngestReads.endpointLatency` (one query over the batches of the last 5 min), `LiveIngest.slowestEndpoints`; table "Slowest endpoints, last 5 minutes" of the card | `LiveIngestApiIT.theSnapshotRanksEndpointsByTheP95OfTheirStatementTime` (20 statements of 1 to 20 ms: mean 10.5 ms, p95 19.05 ms), `aStoredBatchReachesTheOpenStream`; `LiveIngestCard.test.tsx` |
| Low latency, several clients | `LiveFanOut` (Redis publish/subscribe), `LiveConfig` | `scripts/testing/realtime/measure.sh`: 5 parallel streams on one replica (section 5). Two `qopt-api` replicas: **not tested** |
| Fault tolerance: reconnect, errors | `live.ts` (`useLiveIngest`): backoff 1 s to 30 s with ±20 % jitter, fallback poll every 5 s; server: a failed event is counted and logged, not retried | Section 6, step 5; `LiveIngestCard.test.tsx` |
| Authentication and authorization of the stream | `LiveIngestController` (`@Allowed(VIEW)`), `SecurityConfig` | `LiveIngestApiIT.theStreamNeedsASignIn`, `anUnknownProjectHasNoStream`, `ProjectAndUserRoleMatrixIT`; `curl -i http://localhost:8088/api/v1/projects/1/live/stream` → `401` |
| Masking of sensitive data in the stream | collector `SqlNormalizer`; schema `LiveIngest` (counts and times only) | `LiveIngestApiIT.aStoredBatchReachesTheOpenStream` checks the stream body |
| Proxy does not buffer | router `qopt-api-live` in `docker-compose.yml` and `deploy/compose.prod.yml` (`flushinterval: -1`) | `curl -N` through port 8088 prints the first `snapshot` at once |
| Latency measured | `scripts/testing/realtime/`, `docs/realtime/results/2026-12-03T162437Z/` | `scripts/testing/realtime/measure.sh` |

## 2. What is live and what is not
**Live** (per project, on the Connection page):
- cumulative statements, batches and endpoints; time of the last batch;
- batches, statements and statements per second in sliding windows of 1 and 5 minutes;
- per endpoint, over the batches received in the last 5 minutes: statements, distinct requests, mean and 95th
  percentile of the execution time of one SQL statement. The five endpoints with the highest p95 are listed.

The time is the duration of a statement as the collector measured it in the application (`duration_ns`), not the
response time of the HTTP request. The percentile is `percentile_cont(0.95)` over the statements of the endpoint,
the same definition as in `mv_endpoint_daily_stats`. Statements outside an HTTP request have no endpoint and are not
listed.

**Not live, and not claimed:**

| Part | Delay | Reason |
|---|---|---|
| Collector flush in the monitored application | up to 5 s (`qopt.flush-interval`) or 500 statements, before ingest | statements are sent in batches |
| Automatic analysis (problems, suggestions) | at most once per 5 min per project (`qopt.analysis.min-interval`) | reads the whole window of statements (ADR 0018, ADR 0036) |
| Verification of a suggestion | minutes | restores a database copy and repeats the workload (ADR 0005, ADR 0006) |
| `mv_endpoint_daily_stats` (trend per endpoint and day) | 15 min (`QOPT_ENDPOINT_STATS_REFRESH_INTERVAL`) | materialized view refreshed by the worker |
| Grafana dashboards | Prometheus scrape interval | operations of the platform, not the product interface |

**Relation to the diploma application.** The application (`docs/university/diploma-application.md`, row "Real-time
Analytics") and story US6.1 (`docs/requirements/backlog.md`, Should) name live *execution time, frequency and p95
per endpoint*. All three are delivered live since 2026-12-07, with these limits: the list has at most five
endpoints, the window is fixed at five minutes, and there is no chart of the values over time (the trend per day is
`mv_endpoint_daily_stats`, with the delay above).

## 3. Event path, source and formats
```mermaid
flowchart LR
    app["Monitored Spring application<br/>qopt collector: normalizes SQL,<br/>flush every 5 s or 500 statements"]
    app -->|"POST /api/v1/ingest/batches<br/>EventBatch JSON, project key"| ingest["qopt-ingest<br/>validate, store"]
    ingest -->|"commit"| pg[("PostgreSQL")]
    ingest -->|"after commit:<br/>IngestBatchReceived"| kafka[["Kafka<br/>qopt.ingest.batch-received"]]
    kafka -->|"group qopt-worker"| worker["qopt-worker<br/>analysis, not live"]
    kafka -->|"group qopt-api-live"| live["qopt-api<br/>LiveIngestListener"]
    pg -.->|"batch, totals,<br/>time per endpoint"| live
    live -->|"window 1 and 5 min"| redis[("Redis<br/>sorted set + pub/sub")]
    redis -->|"every replica"| sse["qopt-api LiveStreams<br/>SSE via Traefik"]
    sse -->|"snapshot / batch / reconnect"| ui["SPA: Live ingest card"]
    ui -.->|"stream down:<br/>GET /live every 5 s"| sse
```

- **Source:** the in-process collector of the monitored application (`qopt-spring-boot3-starter`,
  `qopt-spring-boot4-starter`). Literals become `?`; bind values are never sent, only their shape.
- **Trigger:** every batch that `qopt-ingest` accepts (HTTP 202) and commits; the event is published after the
  commit (ADR 0018).
- **Ingest request:** `POST /api/v1/ingest/batches`, `Authorization: Bearer <project key>`, body one JSON
  `EventBatch` (`qopt-protocol`; example in section 6).
- **Kafka event:** `IngestBatchReceived {eventId, schemaVersion, occurredAt, projectId, batchId}`, key = project ID.
- **Live payload** (`LiveIngest`, `docs/api/openapi.yaml`, contract 0.10.0): body of
  `GET /api/v1/projects/{id}/live` and `data` of every stream event. Illustrative values, not a measurement:

```json
{"projectId": 3, "generatedAt": "2026-12-03T12:00:00.120Z", "totalStatements": 1840, "totalBatches": 19,
 "endpoints": 6, "lastReceivedAt": "2026-12-03T11:59:59.950Z", "lastBatchId": 19,
 "lastMinute": {"seconds": 60, "batches": 1, "statements": 40, "statementsPerSecond": 0.67},
 "lastFiveMinutes": {"seconds": 300, "batches": 3, "statements": 120, "statementsPerSecond": 0.4},
 "slowestEndpoints": [
   {"name": "GET /owners", "statements": 100, "requests": 20, "meanDurationMs": 4.2, "p95DurationMs": 19.05},
   {"name": "GET /vets", "statements": 20, "requests": 20, "meanDurationMs": 0.4, "p95DurationMs": 0.85}]}
```

| Stream event | When | `data` |
|---|---|---|
| `snapshot` | on open and every 15 s | `LiveIngest` |
| `batch` | a stored batch changed the figures | `LiveIngest`; `lastBatchId` is that batch |
| `reconnect` | after 15 min | `{}`; the client reconnects and is authorized again |

### Screenshots
Taken on 2026-12-03 by a Playwright script on the local stack (`results/2026-12-03-ui-check/`), before the commit
"Use the singular for one statement", so they show "1 statements". They also predate the table "Slowest endpoints,
last 5 minutes" (2026-12-07), which is below the two window rows of the card; the table is on the production
screenshots of [section 7](#7-live-demonstration-in-production).

| | |
|---|---|
| ![Live ingest card before the first batch](results/2026-12-03-ui-check/1-live-before.png) | ![Live ingest card after one batch](results/2026-12-03-ui-check/2-live-after-batch.png) |
| 1. Before the first batch: chip "Live", all counts 0, "Last batch: none yet". | 2. After one posted batch, without a reload: 1 statement, 1 batch, 1 endpoint, last batch 16:26:27, both windows count it. |
| ![Live ingest card while the API is stopped](results/2026-12-03-ui-check/3-unavailable.png) | ![Live ingest card after the API started again](results/2026-12-03-ui-check/4-live-again.png) |
| 3. After `docker compose stop qopt-api`: chip "Not live" and "Live data is unavailable. Reconnecting automatically.", with the time of the last figures. | 4. After `docker compose start qopt-api`: "Live" again without a reload (about 26 s, mostly the start of `qopt-api`). |

## 4. Architecture: layers, scaling, security
| Layer | Where | Technology and reason |
|---|---|---|
| Ingestion | `qopt-ingest` → Kafka | Kafka already carries the platform's events (ADR 0018): retained log, consumer groups, order per project key. The live listener is one more group, so the worker is not affected |
| Processing | `qopt-api` `live/service` | Group `qopt-api-live`; per event three reads (batch, totals, statement time per endpoint over the last 5 min) and an update of the windows; idempotent per batch id |
| Storage | PostgreSQL (source of truth); Redis sorted set (derived window, expires after 6 min without batches) | Redis is already in the stack for sessions and caches (ADR 0022); a lost window is re-seeded from `ingest_batch` |
| Serving | `qopt-api` `live/web`; Redis publish/subscribe | SSE (`SseEmitter`): one direction is enough, the session cookie works as for REST, `EventSource` reconnects. Redis pub/sub so that any replica serves any stream (ADR 0047) |
| Presentation | `qopt-web` `useLiveIngest`, `LiveIngestCard` | `EventSource`; backoff and fallback poll while the stream is down |

ADR 0047 compares the options that were rejected.

**Scaling (design; one replica was run).**
- Processors: Kafka partitions (`QOPT_KAFKA_PARTITIONS`, default 1), order per project; in group `qopt-api-live`
  one consumer per partition is active. `qopt-worker` is a separate group and loses no records.
- Clients: every replica subscribes to `qopt:api:live:events:*`, so a snapshot published once reaches the streams
  on all replicas. A stream holds no thread; `qopt_live_streams` counts open streams.

**Security.**
- Authentication: the browser's `SESSION` cookie or a bearer token of the client `qopt-scripts`; otherwise `401`
  before a stream opens.
- Authorization: `@Allowed(VIEW)`, the same roles as `getConnection`; unknown project: `404`. A stream ends after
  15 min, so a removed role stops receiving at the latest then.
- Scope: channel and window per project ID.
- Masking: SQL is normalized in the collector; the live payload has no SQL text, parameters, keys, tokens or
  personal data. Endpoint names are route templates (`GET /owners/{id}`), never the requested URL.

**Limitations.**
- Per endpoint: five endpoints, one fixed window of five minutes, no chart over time (section 2).
- Each event, and each 15 s refresh of each open stream, re-counts `statement_event` and `endpoint` of the project
  and aggregates the statements of the last five minutes per endpoint (a sort for the percentile); not coalesced or
  cached. The cost grows with the statements received in five minutes and was **not measured**.
- No limit of open streams per user.
- Events published while no `qopt-api` runs are not replayed; the next snapshot shows their totals.
- A failed event is counted and logged, not retried. Redis pub/sub is at-most-once: a missed `batch` event is
  corrected by the next `snapshot` (≤ 15 s).

## 5. Latency
**Target:** 1 to 5 s from an accepted batch to the browser. Reason: the collector already holds statements for up to
5 s before it sends them, so a platform delay below that does not change what the user sees; the card is used while
an application is being connected, where a delay of seconds is acceptable.

**Method** (`scripts/testing/realtime/measure.sh`): on the local Docker Compose stack, through the local Traefik,
5 SSE streams are opened on one project and 50 real batches of 7 statements are posted, one per second. For every
batch and stream the script records the time from the `202` of the ingest service to the `batch` event with that
`lastBatchId`, on one monotonic clock. Browser rendering is not included.

**Results**, run of 2026-12-03 (`results/2026-12-03T162437Z/`: `summary.json`, `samples.csv` with all 250 samples,
`environment.txt`, `server-metrics.txt`):

| Item | Value |
|---|---|
| Commit | `faddd1b`; images `qopt-*:dev` built from the working tree just before it was committed, with the same code |
| Machine | cloud Linux VM, 4 vCPU Intel Xeon 2.1 GHz, 15.7 GiB, kernel 6.18, Docker 29.9.3; whole stack and the client on this machine |
| **202 → `batch` event, all streams** | **n = 250, median 26.2 ms, p95 39.7 ms**, min 18.1 ms, max 45.0 ms; 0 events missing |
| 202 → event, first stream only | n = 50, median 26.4 ms, p95 39.8 ms |
| Ingest POST round trip (for scale) | n = 50, median 25.4 ms, p95 36.3 ms |
| Server side: committed batch → published to Redis (`qopt_live_publish_delay_seconds`) | 53 events (50 + 3 of a smoke run before), mean 33 ms, max 308 ms (the first event after start) |

- **Interpretation.** On this machine the live path adds about 26 ms (median) and under 40 ms (p95), inside the
  target. What a user sees after an SQL call is dominated by the collector's flush (up to 5 s by default).
- **Browser check** (same stack): the card changed 82 ms after the `curl` that posted the batch was started.
- **Production, server side only** (2026-12-08, `qopt_live_publish_delay_seconds` of qopt-api, read on the server
  about two minutes after the synthetic batches of section 7 started): 14 events, sum 1.247 s, max 0.610 s. The first
  two events after the start of qopt-api took 0.670 s together; the other 12 took 48 ms on average. This is the time
  from a committed batch to the publication in Redis, with the per-endpoint query, on a project with under 100
  statements. Too few events for a percentile.
- **Limits.** The local run predates the per-endpoint query (2026-12-07), which adds one aggregate read per event; it
  was not repeated. One machine, one project, one batch per second, 5 streams, client and server on localhost (no network
  latency, no TLS). **Not measured:** the delay to the browser through the production TLS route (`https://qopt.kulebiakin.com`), more than one
  `qopt-api` replica, many projects, high batch rates, streams longer than a few minutes.

## 6. How to reproduce
Needs JDK 25, Docker and Node.js 20.19+ (`docs/run-locally.md`). About 5 minutes.

1. `docker compose up -d`; sign in at `http://localhost:8088` as the first administrator; register a project
   (Projects > Register project); copy its key and project ID.
2. Open **Project settings > Connection**. The **Live ingest** card shows "Live".
3. Send one batch (a valid `EventBatch`, no real data):

```bash
curl -sS -X POST http://localhost:8088/api/v1/ingest/batches -H "Authorization: Bearer $QOPT_KEY" -H 'Content-Type: application/json' --data '{"protocolVersion":1,"appName":"demo","collectorVersion":"0.1.0","sentAtEpochMillis":0,"droppedEvents":0,"statements":[{"requestId":"r1","endpoint":"GET /owners","startedAtEpochMillis":0,"durationNanos":1000000,"sql":"select o.id from owners o where o.id=?","params":[],"location":null,"batchSize":1,"success":true}]}'
```

4. Within about a second "Statements received" grows by 1, "Last batch" shows the time and "Last minute" counts it.
5. `docker compose stop qopt-api`: the card shows "Live data is unavailable. Reconnecting automatically." and "Not
   live". `docker compose start qopt-api`: the card returns to "Live" by itself.
6. Read the raw stream with a script token (`QOPT_SCRIPTS_ACCOUNT_EMAIL` set, ADR 0037):

```bash
curl -N -H "Authorization: Bearer $TOKEN" http://localhost:8088/api/v1/projects/$PROJECT_ID/live/stream
```

7. Repeat the measurement: `scripts/testing/realtime/measure.sh` (writes a new folder under `docs/realtime/results/`).

## 7. Live demonstration in production
Production has no monitored application, so the card of the projects with the synthetic test set
(`docs/database/test-data.md`) shows no recent batch. For the review a generator posts **synthetic** batches to the
project `live-demo` (id 4) since 2026-12-08, 08:37 UTC.

**How to see it.** Sign in at https://qopt.kulebiakin.com, choose the project `live-demo`, open
**Project settings > Connection**. The card "Live ingest" changes about every 10 seconds without a reload: the
counts, the two windows and the table "Slowest endpoints, last 5 minutes".

**What the data is.** [`scripts/demo/live-traffic.py`](../../scripts/demo/live-traffic.py) posts one batch every 10 s
to the public ingest URL. A batch holds 2 to 4 requests of the shape of Spring PetClinic (four endpoints, five SQL
statements). **Every duration is a random number** (log-normal around a fixed median per statement); no SQL is
executed and nothing is measured. The figures of this project say nothing about any application. What the
demonstration does show is the path of section 3 in production: ingest through TLS, Kafka, the live listener, Redis,
the stream and the card. The analysis also runs on this project; problems it reports there come from the synthetic
statements.

**How it runs.** One container `qopt-live-demo` on the production server, outside the Coolify resource, started by
[`scripts/demo/live-demo-server.sh`](../../scripts/demo/live-demo-server.sh) (`docs/backend/deployment.md`, section
11.9). It uses the platform only through `POST /api/v1/ingest/batches`; a deployment does not restart it, and while
the platform restarts it waits and tries again. About 36 000 statement rows per day.

**Checked on 2026-12-08** (signed in as the demo account, browser on the production URL):
- `GET /api/v1/projects/4/live` answers 200 with `slowestEndpoints`; `/live/stream` answers 200.
- Without a reload, between 08:38:06 and 08:38:32 UTC the card went from 12 statements in 3 batches and 3 endpoints
  to 23 statements in 6 batches and 4 endpoints; mean and p95 of `GET /owners` changed from 11.7 / 26.7 ms to
  9.2 / 23.4 ms.
- The card of `petclinic-demo` (no recent batch) shows "Live" and "No statements from an endpoint in the last 5
  minutes."

| | |
|---|---|
| ![Live ingest card of live-demo in production](results/2026-12-08-production/1-card.jpg) | ![Table of the slowest endpoints in production](results/2026-12-08-production/2-endpoints.jpg) |
| 5. Production, 2026-12-08: counts, windows and the first endpoint of the table. | 6. The table below the windows. The column is narrow, so each endpoint is shown as a block. |

**Defects seen in this check.**
- The name `POST /owners/{ownerId}/pets/{petId}/visits/new` was cut at the edge of the card (screenshot 6). Fixed in
  `LiveIngestCard.module.css` (the name wraps); the fix is in production only after the next deployment.
- "Last batch" shows a time without a date, also when the last batch is days old (`petclinic-demo`: "11:10:00" for a
  batch of the test set). Not fixed.
- The browser tab of the Connection page was titled "Problems". Not fixed.
- The box "Status" above the card keeps the counts of the moment the page was opened ("12 queries from 3 endpoints")
  while the card below counts on. Not fixed.

**Not done.** The delay from an accepted batch to the browser was not measured in production (section 5). A
monitored application with real statements is not connected in production.
