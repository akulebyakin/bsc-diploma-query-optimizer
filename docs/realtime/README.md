# Real-time analytics: live ingest telemetry

Material for the EHU criterion "Real-time analytics".

**Claim.** When a monitored application sends a batch of executed SQL statements, the project's Connection page
shows the new counts, rates and the statement execution time per endpoint (mean and p95) without a reload.

**See it in one minute.** Sign in at https://qopt.kulebiakin.com, choose the project `live-demo`, open
**Project settings > Connection**. The card "Live ingest" changes about every 10 seconds. The batches of this
project are synthetic ([section 7](#7-live-demonstration-in-production)).

| Status on 2026-12-08 | |
|---|---|
| Code | on `main` (pull requests 262 and 276), deployed at `https://qopt.kulebiakin.com` |
| Checked in production | signed in: stream `200`, card and table change without a reload (section 7); without a sign-in: `401` |
| Latency | local stack: median 26 ms, p95 40 ms, n = 250 ([section 5](#5-latency)). Production: server side only, 14 events |
| Decision record | [ADR 0047](../decisions/0047-live-ingest-telemetry-over-server-sent-events.md), status **proposed** |
| Not done | delay to the browser in production; two `qopt-api` replicas; a chart over time; a monitored application with real statements in production |

## 1. Criterion map: where and how to verify
`live/` is `qopt-api/src/main/java/io/github/akulebyakin/qopt/api/live/`; the tests `LiveIngestApiIT` and
`LiveWindowTest` are in the same package under `src/test`. Run them with
`./mvnw -pl qopt-api verify -Dit.test=LiveIngestApiIT -Dtest=LiveWindowTest -Dsurefire.failIfNoSpecifiedTests=false`.

| Criterion item | Where implemented | How to check |
|---|---|---|
| Real event type in near real time | `qopt-ingest` publishes `qopt.ingest.batch-received` to Kafka after each stored batch | section 7 in production; section 6 locally |
| Event path, source, format documented | section 3 | read |
| Real-time data and target delay stated | sections 2 and 5 | read |
| Backend: real-time delivery | SSE, `live/web/LiveIngestController`, `LiveStreams` (operation `streamLiveIngest`) | `LiveIngestApiIT.aStoredBatchReachesTheOpenStream`; `curl -N` (section 6) |
| Backend: events processed as they arrive | `live/service/LiveIngestListener`, `LiveIngestService`, `LiveWindow` | `LiveIngestApiIT`, `LiveWindowTest` |
| Backend: endpoint with the current state | `GET /api/v1/projects/{id}/live` (`getLiveIngest`, `docs/api/openapi.yaml`) | `LiveIngestApiIT.theSnapshotCountsTheStoredBatches`, `OpenApiContractIT` |
| Backend: processing isolated | package `live/`; own consumer group `qopt-api-live` | `LiveIngestApiIT.theLiveListenerHasItsOwnConsumerGroup` |
| Frontend: updates without reload | `qopt-web/src/widgets/live-ingest/`, `entities/project/api/live.ts` | section 7; `npx vitest run src/widgets/live-ingest` |
| Frontend: message when the connection is lost | `LiveIngestCard` (banner I-16/I-17 of `docs/ux/ux-specification.md`) | section 6, step 5; screenshots 3 and 4 |
| Layers, technology choice, scaling, security | section 4; ADR 0047 compares the options | read |
| Windowed aggregates | `LiveWindow` (Redis sorted set, 1 and 5 min) | `LiveWindowTest`; rows "Last minute", "Last 5 minutes" |
| Execution time and p95 per endpoint | `LiveIngestReads.endpointLatency`, `LiveIngest.slowestEndpoints`; table of the card | `LiveIngestApiIT.theSnapshotRanksEndpointsByTheP95OfTheirStatementTime` (1 to 20 ms: mean 10.5, p95 19.05) |
| Low latency, several clients | `LiveFanOut` (Redis publish/subscribe) | `scripts/testing/realtime/measure.sh`, 5 parallel streams (section 5). Two replicas: **not tested** |
| Fault tolerance: reconnect, errors | `useLiveIngest`: backoff 1 s to 30 s with jitter, fallback poll every 5 s | section 6, step 5; `LiveIngestCard.test.tsx` |
| Authentication and authorization | `@Allowed(VIEW)` on both operations, `SecurityConfig` | `LiveIngestApiIT.theStreamNeedsASignIn`, `anUnknownProjectHasNoStream`, `ProjectAndUserRoleMatrixIT` |
| Masking of sensitive data | collector `SqlNormalizer`; the payload has counts, times and route templates only | `LiveIngestApiIT.aStoredBatchReachesTheOpenStream` checks the stream body |
| Proxy does not buffer | Traefik router `qopt-api-live` with `flushinterval: -1` | the first `snapshot` arrives at once |
| Latency measured | `scripts/testing/realtime/`, `results/2026-12-03T162437Z/` | section 5 |

## 2. What is live and what is not
**Live**, per project, on the Connection page:
- cumulative statements, batches and endpoints; time of the last batch;
- batches, statements and statements per second in sliding windows of 1 and 5 minutes;
- per endpoint over the last 5 minutes: statements, distinct requests, mean and p95 of the execution time of one
  SQL statement; the five endpoints with the highest p95.

The time is the duration of a statement as the collector measured it in the application, not the response time of
the HTTP request. The percentile is `percentile_cont(0.95)`, as in the daily statistics. Statements outside an HTTP
request have no endpoint and are not listed.

**Not live, and not claimed:**

| Part | Delay | Reason |
|---|---|---|
| Collector flush in the application | up to 5 s or 500 statements | statements are sent in batches |
| Analysis (problems, suggestions) | at most once per 5 min per project | reads the whole window of statements (ADR 0018, ADR 0036) |
| Verification of a suggestion | minutes | restores a database copy and repeats the workload (ADR 0005, ADR 0006) |
| Trend per endpoint and day | 15 min | materialized view refreshed by the worker |

**Relation to the diploma application.** The application and story US6.1 name live execution time, frequency and
p95 per endpoint. All three are delivered, with these limits: five endpoints, one fixed window of five minutes, no
chart of the values over time.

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

- **Source:** the in-process collector of the monitored application. Literals become `?`; bind values are never
  sent, only their shape.
- **Trigger:** every batch that `qopt-ingest` accepts (HTTP 202) and commits; the event is published after the
  commit (ADR 0018).
- **Kafka event:** `IngestBatchReceived {eventId, schemaVersion, occurredAt, projectId, batchId}`, key = project ID.
- **Live payload** (`LiveIngest`, contract 0.10.0): body of `GET /api/v1/projects/{id}/live` and `data` of every
  stream event. Illustrative values:

```json
{"projectId": 3, "generatedAt": "2026-12-03T12:00:00.120Z", "totalStatements": 1840, "totalBatches": 19,
 "endpoints": 6, "lastReceivedAt": "2026-12-03T11:59:59.950Z", "lastBatchId": 19,
 "lastMinute": {"seconds": 60, "batches": 1, "statements": 40, "statementsPerSecond": 0.67},
 "lastFiveMinutes": {"seconds": 300, "batches": 3, "statements": 120, "statementsPerSecond": 0.4},
 "slowestEndpoints": [
   {"name": "GET /owners", "statements": 100, "requests": 20, "meanDurationMs": 4.2, "p95DurationMs": 19.05}]}
```

| Stream event | When | `data` |
|---|---|---|
| `snapshot` | on open and every 15 s | `LiveIngest` |
| `batch` | a stored batch changed the figures | `LiveIngest`; `lastBatchId` is that batch |
| `reconnect` | after 15 min | `{}`; the client reconnects and is authorized again |

## 4. Architecture: layers, scaling, security
| Layer | Where | Technology and reason |
|---|---|---|
| Ingestion | `qopt-ingest` → Kafka | Kafka already carries the platform's events (ADR 0018); the live listener is one more consumer group, so the worker is not affected |
| Processing | `qopt-api` `live/service` | per event three reads (batch, totals, time per endpoint) and an update of the windows; idempotent per batch id |
| Storage | PostgreSQL (source of truth); Redis sorted set (derived window) | Redis is already in the stack (ADR 0022); a lost window is re-seeded from the database |
| Serving | `qopt-api` `live/web`; Redis publish/subscribe | SSE: one direction is enough, the session cookie works as for REST, the browser reconnects. Pub/sub so that any replica serves any stream |
| Presentation | `qopt-web` `useLiveIngest`, `LiveIngestCard` | `EventSource`; backoff and fallback poll while the stream is down |

**Scaling** (design; one replica was run). Kafka keeps the order per project; one consumer per partition is active
in the group `qopt-api-live`. Every replica subscribes to the Redis channel, so a snapshot published once reaches
the streams on all replicas. A stream holds no thread.

**Security.**
- Authentication: session cookie or bearer token; otherwise `401` before a stream opens.
- Authorization: the same roles as the Connection page; unknown project `404`. A stream ends after 15 min and is
  authorized again.
- Masking: no SQL text, parameters, keys or personal data in the payload. Endpoint names are route templates
  (`GET /owners/{id}`), never the requested URL.

**Limitations.**
- Five endpoints, one window of five minutes, no chart over time.
- Every event and every 15 s refresh of an open stream repeats the reads, the aggregate per endpoint included; not
  cached. The cost grows with the statements of five minutes and was **not measured** under load.
- No limit of open streams per user.
- A failed event is logged, not retried; a missed `batch` event is corrected by the next `snapshot` (≤ 15 s).

## 5. Latency
**Target:** 1 to 5 s from an accepted batch to the browser. The collector already holds statements for up to 5 s, so
a shorter platform delay does not change what the user sees.

**Method** (`scripts/testing/realtime/measure.sh`): local Docker Compose stack, 5 SSE streams on one project, 50
real batches of 7 statements, one per second. Measured: the time from the `202` of the ingest service to the
`batch` event of that batch, on one clock. Browser rendering is not included.

| Run | Result |
|---|---|
| Local, 2026-12-03, commit `faddd1b`, cloud Linux VM with 4 vCPU (`results/2026-12-03T162437Z/`) | **n = 250, median 26.2 ms, p95 39.7 ms**, max 45.0 ms; no event missing |
| Same run, ingest POST round trip, for scale | n = 50, median 25.4 ms, p95 36.3 ms |
| Production, 2026-12-08, server side only (committed batch → published to Redis) | 14 events: the first two after the start of `qopt-api` 0.67 s together, the other 12 on average 48 ms |

**Limits.** The local run predates the query per endpoint and was not repeated. One machine, one project, client
and server on localhost. The production figure has too few events for a percentile and covers a project with under
100 statements. **Not measured:** the delay to the browser through the production TLS route, more than one replica,
many projects, high batch rates.

## 6. How to reproduce
Local stack; needs JDK 25, Docker and Node.js 20.19+ (`docs/run-locally.md`). About 5 minutes.

1. `docker compose up -d`; sign in at `http://localhost:8088`; register a project; copy its key and ID.
2. Open **Project settings > Connection**. The card "Live ingest" shows "Live".
3. Send one batch (no real data):

```bash
curl -sS -X POST http://localhost:8088/api/v1/ingest/batches -H "Authorization: Bearer $QOPT_KEY" -H 'Content-Type: application/json' --data '{"protocolVersion":1,"appName":"demo","collectorVersion":"0.1.0","sentAtEpochMillis":0,"droppedEvents":0,"statements":[{"requestId":"r1","endpoint":"GET /owners","startedAtEpochMillis":0,"durationNanos":1000000,"sql":"select o.id from owners o where o.id=?","params":[],"location":null,"batchSize":1,"success":true}]}'
```

4. Within about a second "Statements received" grows by 1 and the table lists `GET /owners`.
5. `docker compose stop qopt-api`: the card shows "Live data is unavailable. Reconnecting automatically."
   `docker compose start qopt-api`: it returns to "Live" by itself.
6. Raw stream with a script token (ADR 0037):
   `curl -N -H "Authorization: Bearer $TOKEN" http://localhost:8088/api/v1/projects/$PROJECT_ID/live/stream`
7. Measurement: `scripts/testing/realtime/measure.sh` (writes a new folder under `results/`).

Screenshots of steps 2 to 5, local stack, 2026-12-03 (they predate the table per endpoint):

| | |
|---|---|
| ![Live ingest card before the first batch](results/2026-12-03-ui-check/1-live-before.png) | ![Live ingest card after one batch](results/2026-12-03-ui-check/2-live-after-batch.png) |
| 1. Before the first batch. | 2. After one batch, without a reload. |
| ![Live ingest card while the API is stopped](results/2026-12-03-ui-check/3-unavailable.png) | ![Live ingest card after the API started again](results/2026-12-03-ui-check/4-live-again.png) |
| 3. `qopt-api` stopped: "Not live" and the banner. | 4. `qopt-api` started: "Live" again without a reload. |

## 7. Live demonstration in production
Production has no monitored application, so a generator posts **synthetic** batches to the project `live-demo`
since 2026-12-08.

- **What the data is.** [`scripts/demo/live-traffic.py`](../../scripts/demo/live-traffic.py) posts one batch every
  10 s to the public ingest URL: 2 to 4 requests of the shape of Spring PetClinic. **Every duration is a random
  number**; no SQL is executed and nothing is measured. The figures say nothing about any application.
- **What it shows.** The path of section 3 in production: ingest through TLS, Kafka, the live listener, Redis, the
  stream and the card.
- **How it runs.** One container outside the Coolify resource (`docs/backend/deployment.md`, section 11.9). It is
  to be stopped after the review.

**Checked on 2026-12-08**, signed in as the demo account:
- snapshot and stream answer `200`;
- without a reload, within 26 s the card went from 12 statements in 3 batches to 23 in 6; mean and p95 of
  `GET /owners` changed from 11.7 / 26.7 ms to 9.2 / 23.4 ms;
- a project without recent batches shows "Live" and "No statements from an endpoint in the last 5 minutes."

| | |
|---|---|
| ![Live ingest card of live-demo in production](results/2026-12-08-production/1-card.jpg) | ![Table of the slowest endpoints in production](results/2026-12-08-production/2-endpoints.jpg) |
| 5. Production: counts, windows and the first endpoint. | 6. The table; in the narrow column each endpoint is a block. |

**Defects seen in this check.**
- A long endpoint name was cut at the edge of the card (screenshot 6). Fixed in pull request 281.
- "Last batch" shows a time without a date, also when the batch is days old. Not fixed.
- The browser tab of the Connection page is titled "Problems". Not fixed.
- The box "Status" above the card keeps the counts of the moment the page was opened. Not fixed.
