# Real-time analytics: live ingest telemetry

Material for the EHU criterion "Real-time analytics".

**Claim.** When a monitored application sends a batch of executed SQL statements, the project's Live page
shows the current request rate and the new response times per endpoint (mean and p95) without a reload.

**See it in one minute.** Sign in at https://qopt.kulebiakin.com, choose the project `petclinic-live`, click the
connection state under its name. The Live page changes every 5 to 10 seconds. The data come from a running Spring
PetClinic: real requests, real SQL, measured durations ([section 7](#7-live-demonstration-in-production)).

| Status on 2026-12-27 | |
|---|---|
| Code | on `main`, deployed at `https://qopt.kulebiakin.com` |
| Checked in production | signed in: stream `200`, figures, chart and table change without a reload, fed by a real application (section 7); without a sign-in: `401` |
| Change over time | Live page: average response, its database share and **p95** per step of the chosen period; all endpoints or one |
| Latency | local stack: median 25 ms, p95 69 ms; under load median 39 ms ([section 5](#5-latency)). Production, to the browser: median 135 ms, p95 1.2 s |
| Two `qopt-api` replicas | measured under load and with a restart of one: no event lost ([section 5](#5-latency)) |
| Decision record | [ADR 0047](../decisions/0047-live-ingest-telemetry-over-server-sent-events.md), accepted; page and response times: [ADR 0076](../decisions/0076-response-times-per-endpoint-on-the-live-page.md) |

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
| Frontend: updates without reload | `qopt-web/src/pages/live/`, `entities/project/api/{live,analytics}.ts` | section 7; `npx vitest run src/pages/live src/entities/project` |
| Frontend: message when the connection is lost | `LivePage` (banner I-16/I-17 of `docs/ux/ux-specification.md`) | section 6, step 5; screenshots 3 and 4 |
| Layers, technology choice, scaling, security | section 4; ADR 0047 compares the options | read |
| Windowed aggregates | `LiveWindow` (Redis sorted set, 1 and 5 min) | `LiveWindowTest`; rows "Last minute", "Last 5 minutes" |
| Execution time and p95 per endpoint | `LiveIngestReads.endpointLatency`, `LiveIngest.slowestEndpoints` (statement time); `EndpointAnalyticsService` (response time, Live page) | `LiveIngestApiIT.theSnapshotRanksEndpointsByTheP95OfTheirStatementTime` (1 to 20 ms: mean 10.5, p95 19.05); `EndpointAnalyticsIT` |
| Change over time | `EndpointAnalyticsService.series`, `pages/live/ResponseChart` | Live page; `EndpointAnalyticsIT` |
| Low latency, several clients, two replicas | `LiveFanOut` (Redis publish/subscribe) | `scripts/testing/realtime/measure.sh`, 20 parallel streams, `--scale qopt-api=2` (section 5) |
| Fault tolerance: reconnect, errors | `useLiveIngest`: backoff 1 s to 30 s with jitter, a silent stream counts as lost, fallback poll every 5 s; `LiveStreams.close`: a stopping replica ends its streams | section 6, step 5; `live.test.ts`, `LiveStreamsTest`; restart under load (section 5) |
| Authentication and authorization | `@Allowed(VIEW)` on both operations, `SecurityConfig` | `LiveIngestApiIT.theStreamNeedsASignIn`, `anUnknownProjectHasNoStream`, `ProjectAndUserRoleMatrixIT` |
| Masking of sensitive data | collector `SqlNormalizer`; the payload has counts, times and route templates only | `LiveIngestApiIT.aStoredBatchReachesTheOpenStream` checks the stream body |
| Proxy does not buffer | Traefik router `qopt-api-live` with `flushinterval: -1` | the first `snapshot` arrives at once |
| Latency measured | `scripts/testing/realtime/`, [`results/`](results/) | section 5 |

## 2. What is live and what is not
**Live**, per project, on the Live page:
- requests per second over the last minute and the time of the last batch;
- response times per endpoint for 5 minutes to all time, read again at most every 5 s when batches arrive (ADR 0076);
- the chart: average, database share and p95 of the response time in 24 steps of the period.

**In the live payload** (`LiveIngest`) as well:
- cumulative statements, batches and endpoints; time of the last batch;
- batches, statements and statements per second in sliding windows of 1 and 5 minutes;
- per endpoint over the last 5 minutes: statements, distinct requests, mean and p95 of the execution time of one
  SQL statement; the five endpoints with the highest p95.

The time in `slowestEndpoints` is the duration of a statement as the collector measured it in the application, not the response time of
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
p95 per endpoint. All three are delivered, for every endpoint, with a choice of period and a chart over time.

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
    sse -->|"snapshot / batch / reconnect"| ui["SPA: Live page"]
    ui -.->|"stream down:<br/>GET /live every 5 s"| sse
```

- **Source:** the in-process collector of the monitored application. Literals become `?`; bind values are never
  sent, only their shape.
- **Trigger:** every batch that `qopt-ingest` accepts (HTTP 202) and commits; the event is published after the
  commit (ADR 0018).
- **Kafka event:** `IngestBatchReceived {eventId, schemaVersion, occurredAt, projectId, batchId}`, key = project ID.
- **Live payload** (`LiveIngest`, contract 0.12.0): body of `GET /api/v1/projects/{id}/live` and `data` of every
  stream event. Illustrative values:

```json
{"projectId": 3, "generatedAt": "2026-12-03T12:00:00.120Z", "totalStatements": 1840, "totalBatches": 19,
 "endpoints": 6, "lastReceivedAt": "2026-12-03T11:59:59.950Z", "lastBatchId": 19,
 "lastMinute": {"seconds": 60, "batches": 1, "statements": 40, "statementsPerSecond": 0.67},
 "lastFiveMinutes": {"seconds": 300, "batches": 3, "statements": 120, "statementsPerSecond": 0.4},
 "slowestEndpoints": [
   {"name": "GET /owners", "statements": 100, "requests": 20, "meanDurationMs": 4.2, "p95DurationMs": 19.05}],
 "requestsPerSecond": 3.2}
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
| Presentation | `qopt-web` `useLiveIngest`, `useEndpointAnalytics`, `LivePage` | `EventSource`; backoff and fallback poll while the stream is down |

**Scaling** (run with two replicas, section 5). Kafka keeps the order per project; one consumer per partition is active
in the group `qopt-api-live`. Every replica subscribes to the Redis channel, so a snapshot published once reaches
the streams on all replicas. A stream holds no thread.

| Security | Rule |
|---|---|
| Authentication | session cookie or bearer token; else `401` before a stream opens |
| Authorization | roles of the Connection page; unknown project `404`; stream ends after 15 min and is re-authorized |
| Masking | no SQL, parameters, keys or personal data; endpoints are route templates (`GET /owners/{id}`) |

| Limitation | |
|---|---|
| Cost | every event and 15 s refresh repeats the reads (not cached). The time per endpoint grows with the statements of the last 5 minutes |
| Throughput | the topic has one partition, so one replica computes the snapshots; the second one serves its streams and takes over |
| Streams | no limit per user |
| Failed event | logged, not retried; the next `snapshot` (≤ 15 s) corrects a missed `batch` |

## 5. Latency
**Target:** 1 to 5 s from an accepted batch to the browser. The collector already holds statements for up to 5 s, so
a shorter platform delay does not change what the user sees.

**Method** (`scripts/testing/realtime/measure.sh`): local Docker Compose stack, real batches over HTTP, several SSE
streams on one project. Measured: the time from the `202` of the ingest service to the first `batch` event that includes
the batch, on one clock. Browser rendering is not included.

**One batch of 7 statements per second**

| Run | Result |
|---|---|
| 2026-12-03, one replica, 5 streams | n = 250, median 26.2 ms, p95 39.7 ms, max 45.0 ms; none missing |
| 2026-12-27, **two replicas**, 6 streams, 3 on each | n = 300, median **25.5 ms**, p95 **68.7 ms**, max 137.3 ms; none missing |
| Production, 2026-12-08, server side only (committed batch → published to Redis) | 14 events: the first two after the start of `qopt-api` 0.67 s together, the other 12 on average 48 ms |
| **Production, 2026-12-27, stored batch → browser** over the public TLS route | n = 150, median **135 ms**, p95 **1.2 s**, max 2.2 s; one planned reconnect of the stream |

The production run ([`browser-delay.json`](results/2026-12-27-production/browser-delay.json)) used
[`browser-delay.js`](../../scripts/testing/realtime/browser-delay.js) in Chrome on a laptop, with the batches of `petclinic-live`.
Two clocks are involved: the server's clock was read 17 times, the error of the offset is at most 50 ms.
9 of the 150 events took longer than 1 s. Most of it arose after the snapshot was computed (p95 of that part 1.1 s);
whether in the network, the proxy or the busy browser was not investigated. All events are within the target.

**Load** (2026-12-27): 10 batches = 350 statements per second, 20 streams, a project with 1,000,000 stored statements.

| Run ([`results/2026-12-27-load/`](results/2026-12-27-load/)) | n | median | p95 | max | missing |
|---|---|---|---|---|---|
| One replica, before the fix | 9,000 | 306 ms | 1,019 ms | 1,273 ms | 0 |
| **One replica** | 9,000 | **39 ms** | **64 ms** | 170 ms | 0 |
| **Two replicas** | 9,000 | **39 ms** | **85 ms** | 134 ms | 0 |
| Two replicas, one stopped for 20 s and started again, before the fix | 12,000 | 48 ms | 25.3 s | 31.3 s | 0 |
| **Two replicas, one stopped for 20 s and started again** | 12,000 | **56 ms** | **1.7 s** | 8.2 s | 0 |

| Found by these runs | Fixed |
|---|---|
| Every event counted all statements the project had ever sent | the sum of the batch sizes is read instead |
| A stopping replica held its streams open and silent for 30 s | it ends them at once (`LiveStreams.close`) |
| A stream opened to a replica that was just gone waited 30 s for the proxy | the page gives up after 5 s without a first event, 35 s without any later one, and tries again |

In the last run the stopped replica was also the one that computes the snapshots: the other one took over within 2.8 s,
the longest delay of 15 streams. The other 5 were opened again at the wrong moment and waited 8.2 s. In the run before the
fix the stopped replica only served streams.

**Limits.** One machine with 4 vCPU for the platform, the sender and the clients; one project; bursts of 45 to 60 s.
The production run has one browser on one network and about one batch every 7 s. **Not measured:** many projects.

## 6. How to reproduce
Local stack; needs JDK 25, Docker and Node.js 20.19+ (`docs/run-locally.md`). About 5 minutes.

1. `docker compose up -d`; sign in at `http://localhost:8088`; register a project; copy its key and ID.
2. Click the connection state under the project's name: the Live page says "No requests yet".
3. Send one batch (no real data):

```bash
curl -sS -X POST http://localhost:8088/api/v1/ingest/batches -H "Authorization: Bearer $QOPT_KEY" -H 'Content-Type: application/json' --data '{"protocolVersion":1,"appName":"demo","collectorVersion":"0.1.0","sentAtEpochMillis":0,"droppedEvents":0,"statements":[{"requestId":"r1","endpoint":"GET /owners","startedAtEpochMillis":0,"durationNanos":1000000,"sql":"select o.id from owners o where o.id=?","params":[],"location":null,"batchSize":1,"success":true}]}'
```

4. Within a few seconds the page lists `GET /owners` with its database time (this batch has no `requests`).
5. `docker compose stop qopt-api`: the page shows "Live data is unavailable. Reconnecting automatically."
   `docker compose start qopt-api`: the message goes away by itself.
6. Raw stream with a script token (ADR 0037):
   `curl -N -H "Authorization: Bearer $TOKEN" http://localhost:8088/api/v1/projects/$PROJECT_ID/live/stream`
7. Measurement: `scripts/testing/realtime/measure.sh` (writes a new folder under `results/`). Two replicas under load:

```bash
docker compose up -d --scale qopt-api=2
HISTORY=1000000 RATE=10 REQUESTS_PER_BATCH=5 CLIENTS=20 DURATION_S=60 RESTART_ONE=1 scripts/testing/realtime/measure.sh
```

Screenshots of steps 2 to 5, local stack, 2026-12-03, with the Live ingest card that the Live page replaced:

| | |
|---|---|
| ![Live ingest card before the first batch](results/2026-12-03-ui-check/1-live-before.png) | ![Live ingest card after one batch](results/2026-12-03-ui-check/2-live-after-batch.png) |
| 1. Before the first batch. | 2. After one batch, without a reload. |
| ![Live ingest card while the API is stopped](results/2026-12-03-ui-check/3-unavailable.png) | ![Live ingest card after the API started again](results/2026-12-03-ui-check/4-live-again.png) |
| 3. `qopt-api` stopped: "Not live" and the banner. | 4. `qopt-api` started: "Live" again without a reload. |

## 7. Live demonstration in production
Since 2026-12-27 a **real monitored application** feeds the project `petclinic-live`.

| Item | |
|---|---|
| Application | Spring PetClinic of [`petclinic-qopt-demo`](https://github.com/akulebyakin/petclinic-qopt-demo) with the collector on its own PostgreSQL; until 2026-12-28 the unchanged PetClinic |
| Load | a small client opens its pages, on average one every 3 s; the application executes the SQL, the collector measures it |
| Honest limits | the visitor is a script, the durations are not; since 2026-12-28 PetClinic contains an example of each problem type on purpose |
| Runs | its own Coolify application (`deployment.md` 11.9) |

| | |
|---|---|
| ![Live page of petclinic-live on a computer](results/2026-12-27-production/live-desktop.jpg) | ![Live page at phone width](results/2026-12-27-production/live-phone-local.png) |
| Production, 2026-12-27: rate, chart with p95, endpoints. | The same version and application at phone width, on a local copy. |

**What it showed on 2026-12-27.** `GET /owners` had a p95 of about 12 s with 2% of it in the database. The cause is in PetClinic, not in the
measurement: a search without a name renders a link to each of 20,002 pages of owners. Repeated on a local copy: 4 to 11 s with
20,003 links, against 0.1 s for a search by two letters.

**Before that** (2026-12-08 to 2026-12-27) a generator posted synthetic batches with random durations to the project
`live-demo` ([`scripts/demo/live-traffic.py`](../../scripts/demo/live-traffic.py)). It is stopped and removed from the
server; the project keeps its history.

**Checked 2026-12-08** (demo account, project `live-demo`): snapshot and stream `200`; without reload, within 26 s the card went from 12
statements / 3 batches to 23 / 6; `GET /owners` mean/p95 11.7/26.7 → 9.2/23.4 ms; an idle project shows "Live" and
"No statements from an endpoint in the last 5 minutes."

| | |
|---|---|
| ![Live ingest card of live-demo in production](results/2026-12-08-production/1-card.jpg) | ![Table of the slowest endpoints in production](results/2026-12-08-production/2-endpoints.jpg) |
| 5. Production: counts, windows and the first endpoint. | 6. The table; in the narrow column each endpoint is a block. |

| Defect seen | State |
|---|---|
| Long endpoint name cut at the card edge (screenshot 6) | fixed, PR 281 |
| "Last batch" shows a time without a date | open |
| Connection page tab titled "Problems" | open |
| "Status" box above the card keeps the counts of page-open time | open |
