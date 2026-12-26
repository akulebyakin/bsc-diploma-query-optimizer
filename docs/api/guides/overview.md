# Overview: how the API fits into the platform

This page explains the system around the API: who calls it, which service answers which path, what happens to a
request on its way through the service, and the contracts between the services. The design behind it is in
[`docs/backend/architecture.md`](../../backend/architecture.md) and ADRs 0017 to 0023.

## 1. What the platform does
A Spring application runs with the platform's collector. The collector records every SQL statement (without values)
and sends it to the platform. The platform detects inefficient statements (N+1 queries, full table scans), suggests
fixes, and verifies a fix by replaying the recorded load on a copy of the application's database, before and after
the change, with a statistical verdict. People decide about the fixes; the platform does not change the application.

## 2. System context
```mermaid
flowchart LR
  subgraph People
    DEV[Developer / tech lead / DBA / administrator<br/>browser]
    SCR[Experiment script]
  end
  APP[Monitored Spring application<br/>with the qopt collector]
  KC[Keycloak<br/>realm qopt]
  subgraph Platform[Query Optimizer Platform]
    WEB[qopt-web<br/>single page application]
    API[qopt-api<br/>web API /api/v1]
    ING[qopt-ingest<br/>ingest API]
    WRK[qopt-worker<br/>analysis and replay]
  end
  DEV -- HTTPS, session cookie --> WEB
  WEB -- same origin, /api/v1 --> API
  SCR -- HTTPS, bearer token --> API
  DEV -- sign-in --> KC
  SCR -- client credentials --> KC
  API -- OIDC, Admin API --> KC
  APP -- HTTPS, project key<br/>/api/v1/ingest/batches --> ING
  API -. events .- WRK
  ING -. events .- WRK
```

| Caller | Talks to | Credential | Documented in |
|---|---|---|---|
| People in a browser | `qopt-web`, then `qopt-api` on the same origin | `SESSION` cookie after Keycloak sign-in | [`openapi.yaml`](../openapi.yaml), [Authentication](authentication.md) |
| Experiment scripts | `qopt-api` | Bearer token of `qopt-scripts` | the same |
| The collector in the monitored application | `qopt-ingest` | Project access key | [`reference/ingest.openapi.yaml`](../reference/ingest.openapi.yaml) |
| The services among themselves | Kafka topics | internal network only | section 5 |

## 3. Components and dependencies
```mermaid
flowchart TB
  T[Traefik reverse proxy<br/>TLS, one host]
  T -- "/" --> WEB[qopt-web<br/>nginx]
  T -- "/api/v1/ingest/**" --> ING[qopt-ingest]
  T -- "/api/**, /oauth2/**, /login/**, /logout" --> API[qopt-api]
  API --> PG[(PostgreSQL<br/>platform database)]
  ING --> PG
  WRK[qopt-worker] --> PG
  API --> R[(Redis<br/>sessions, caches)]
  ING --> R
  API <--> K{{Kafka}}
  ING --> K
  WRK <--> K
  WRK -- Docker socket --> RC[Replay containers<br/>PostgreSQL with the database copy]
  WRK -- reads --> SF[/Database copies<br/>uploads and server folder/]
  API -- reads headers --> SF
  API --> KC[Keycloak]
  MIG[qopt-migrate<br/>Flyway job, runs first] --> PG
```

| Service | Owns | Reads / writes | Database role |
|---|---|---|---|
| `qopt-api` | the 40 operations of the web API | projects, problems, suggestions, verifications, users (JPA); sessions and caches in Redis | `qopt_api` |
| `qopt-ingest` | `POST /api/v1/ingest/batches` | statement batches (JDBC); key cache in Redis | `qopt_ingest` |
| `qopt-worker` | no HTTP API | analysis runs, problems, suggestions, verification runs and measurements | `qopt_worker` |
| `qopt-migrate` | no HTTP API | the schema (Flyway), then exits | `app_admin` |

Each service connects with its own database role and gets only the rights it needs
([`docs/database/security.md`](../../database/security.md)).

**Resources of the web API** and how they relate:

```mermaid
erDiagram
  PROJECT ||--o{ PROBLEM : "has (listProblems)"
  PROJECT ||--o{ SNAPSHOT : "has (listSnapshots)"
  PROJECT ||--o{ ENDPOINT : "has (listEndpoints)"
  PROJECT ||--o{ ANALYSIS : "has (analyses/latest)"
  PROBLEM ||--o{ SUGGESTION : "has (getProblem)"
  SUGGESTION ||--o{ VERIFICATION : "is verified by"
  SUGGESTION ||--o{ STATUS_CHANGE : "history (decide)"
  VERIFICATION ||--o| RESULT : "has when DONE"
  VERIFICATION }o--|| SNAPSHOT : "replays on"
  USER }o--o{ ROLE : "has"
```

## 4. Request lifecycle: validation, authorization and error mapping
What happens inside `qopt-api` between the request and the response, and where each error code comes from:

```mermaid
flowchart TB
  IN([HTTP request]) --> TR[Tracing filter<br/>trace id, X-Trace-Id header]
  TR --> CH{Authorization:<br/>Bearer header?}
  CH -- yes --> JWT[Resource server: signature, issuer, expiry,<br/>azp = qopt-scripts, account active]
  CH -- no --> SES[Session from Redis<br/>CSRF check on POST/PATCH]
  JWT -- refused --> E401[401 UNAUTHENTICATED<br/>or 403 ACCOUNT_DEACTIVATED]
  SES -- no session --> E401b[401 UNAUTHENTICATED]
  SES -- CSRF missing --> E403c[403 FORBIDDEN]
  JWT --> MS
  SES --> MS[Method security @Allowed<br/>roles from the database]
  MS -- role missing --> E403[403 FORBIDDEN]
  MS --> MVC[Spring MVC: route, Accept, Content-Type,<br/>JSON reading, type conversion]
  MVC -- unknown method / media type --> E4xx[405 / 406 / 415]
  MVC -- body not JSON --> E400[400 MALFORMED_REQUEST]
  MVC --> BV[Bean Validation of body,<br/>path and query parameters]
  BV -- invalid --> E422[422 VALIDATION_FAILED<br/>with fieldErrors]
  BV --> SVC[Service: business rules, transaction]
  SVC -- ApiException --> EB[404 NOT_FOUND, 409 conflicts,<br/>422 NO_SNAPSHOT, NO_WORKLOAD, ...]
  SVC --> DB[(Repositories:<br/>JPA, PostgreSQL)]
  SVC -- after commit --> EV{{Kafka event}}
  SVC --> OK([200 / 201 / 202 / 204 JSON])
  SVC -- unexpected exception --> E500[500 INTERNAL<br/>logged with the trace id]
  E401 & E401b & E403c & E403 & E4xx & E400 & E422 & EB & E500 --> PD[ApiExceptionHandler /<br/>ProblemSecurityHandlers:<br/>application/problem+json with code and reference]
```

- **Order matters for clients.** Authentication comes before authorization, which comes before validation: a guest
  gets 401 even for an invalid body, and a developer gets 403 for an administrator's operation before the body is
  checked. Business rules (404, 409, business 422) come last.
- **One error format.** Every branch ends in the same Problem Details body ([Errors](../reference/errors.md)).
- **Events after commit.** A state change is committed first and announced on Kafka afterwards; a failed publish is
  logged and counted, the request still succeeds, and the worker's 5-second sweep picks up queued work anyway.

## 5. Cross-service contracts
The platform has three kinds of contracts. Each has its own versioning ([Versioning](../reference/versioning.md),
section 5).

### 5.1 Web API (browser and scripts to `qopt-api`)
[`openapi.yaml`](../openapi.yaml), checked against the code (`OpenApiContractIT`), the real responses
(`ApiExamplesIT`) and the SPA mock (`qopt-web`).

### 5.2 Ingest API (collector to `qopt-ingest`)
[`reference/ingest.openapi.yaml`](../reference/ingest.openapi.yaml). The collector sends `POST /api/v1/ingest/batches`
with `Authorization: Bearer <project access key>` and an `EventBatch` (protocol version 1, Java records in
`qopt-protocol`). The service answers `202 {"batchId": ..., "statements": ...}` or a small error body
(`{"error": "..."}`, not Problem Details), stores the batch and publishes `IngestBatchReceived`. The collector never
retries in a way that blocks the application; a failed batch is dropped and counted in the next batch's
`droppedEvents`. This document is written from the code and not checked by a test (known gap,
[strategy](../strategy.md), section 9).

### 5.3 Events (Kafka, between the services)
Topics and events are defined once in `qopt-service-commons` (`Topics`, the records in `...commons.events`). The
record key is the project id, so the events of one project stay in order. The value is JSON whose field names are the
record component names; times are ISO 8601.

| Topic | Event | Producer | Consumer | Payload besides the envelope | Purpose |
|---|---|---|---|---|---|
| `qopt.ingest.batch-received` | `IngestBatchReceived` | qopt-ingest | qopt-worker | `batchId` | New data: automatic analysis, at most once per minimum interval |
| `qopt.analysis.requested` | `AnalysisRequested` | qopt-api (`startAnalysis`) | qopt-worker | - | Analysis on demand |
| `qopt.analysis.completed` | `AnalysisCompleted` | qopt-worker | qopt-api | `analysisRunId` | Clear the `latestAnalysis` cache |
| `qopt.verification.requested` | `VerificationRequested` | qopt-api (`startVerification`) | qopt-worker | `verificationId` | Run the queued job now |
| `qopt.verification.completed` | `VerificationCompleted` | qopt-worker | qopt-api | `verificationId`, `status` | Clear the cached workload counts of the suggestion |
| `qopt.project.key-rotated` | `ProjectKeyRotated` | qopt-api (`createAccessKey`) | qopt-ingest | - | Drop the cached digest of the old key |

Every event has the envelope `eventId` (UUID, unique per published event), `schemaVersion` (1), `occurredAt` (when the
producer committed) and `projectId`. For example, `VerificationRequested`:

```json
{
  "eventId": "8f0c5c1e-6d0b-4b55-9f3a-2f4b8f6a1c2d",
  "schemaVersion": 1,
  "occurredAt": "2026-11-27T09:13:23.070859Z",
  "projectId": 1,
  "verificationId": 6
}
```

(The values are illustrative; the field set is that of the record.)

Rules that keep the services independent:
- **The database is the source of truth.** An event says what changed; the consumer reads the rows. A lost event only
  delays work: the worker sweeps the verification queue every 5 seconds, caches expire after their time to live, and
  the next ingest batch triggers the next automatic analysis.
- **At-least-once delivery.** A consumer may see an event twice; handling is idempotent (a job is claimed only while
  it is QUEUED, a cache eviction can be repeated).
- **Bounded retries, then the dead-letter topic.** A record that fails after the retries goes to `<topic>.DLT`; an
  event with an unknown `schemaVersion` or an unreadable value goes there without retries.
- **Additive evolution.** New optional fields keep `schemaVersion` 1; a change that a reader of version 1 cannot handle
  raises it, and old readers refuse the new events instead of misreading them.

## 6. Where to go next
- First call: [Getting started](getting-started.md); the whole workflow: [Tutorial](tutorial-verify-a-suggestion.md).
- Sign-in and roles: [Authentication](authentication.md).
- Topics: [Errors](../reference/errors.md), [Pagination](../reference/pagination.md),
  [Long-running operations](../reference/long-running-operations.md),
  [Idempotency and concurrency](../reference/idempotency-and-concurrency.md),
  [Caching and rate limits](../reference/caching-and-rate-limits.md), [Versioning](../reference/versioning.md),
  [Changelog](../CHANGELOG.md).
