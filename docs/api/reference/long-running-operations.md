# Long-running operations

Two operations start work that takes longer than an HTTP request: an **analysis** of the collected statements and a
**verification** (replay) of a suggestion. Both are asynchronous: the API stores or publishes the request, answers at
once, and the worker (`qopt-worker`) does the work. The client polls a status resource. There are no callbacks or
webhooks.

## 1. Verification
`POST /suggestions/{suggestionId}/verifications` answers `201` with a verification in status `QUEUED`. The worker
claims queued jobs one at a time, restores the database copy in a container, replays the workload before and after
the change, and stores the measurements and the verdict.

```mermaid
stateDiagram-v2
  [*] --> QUEUED: POST /suggestions/{id}/verifications (201)
  QUEUED --> CANCELLED: PATCH /verifications/{id} {"status":"CANCELLED"}
  QUEUED --> RUNNING: worker claims the job
  RUNNING --> DONE: verdict stored
  RUNNING --> REFUSED: the job cannot be replayed (e.g. no after-variant, no database copy folder)
  RUNNING --> FAILED: error during the replay (e.g. the dump cannot be restored)
  DONE --> [*]
  REFUSED --> [*]
  FAILED --> [*]
  CANCELLED --> [*]
```

How the job reaches the worker: the API inserts the row, commits, then publishes `VerificationRequested` on Kafka;
the worker runs the job when the event arrives. Every 5 seconds the worker also sweeps the table for queued jobs, so a
lost event only delays the job. The database row is the source of truth; the event only says "look now" (ADR 0018).

**Polling.** `GET /verifications/{verificationId}` reads the database on every call; the web interface polls every 5
seconds and so should a script. Stop when the status is final (`DONE`, `FAILED`, `REFUSED`, `CANCELLED`).

| Field while polling | QUEUED | RUNNING | DONE | FAILED / REFUSED | CANCELLED |
|---|---|---|---|---|---|
| `queuePosition` | 1 = next, counted over all projects | null | null | null | null |
| `startedAt` | null | set | set | set if it started | null |
| `finishedAt` | null | null | set | set | null |
| `verdict` | null | null | set | null | null |
| `failureReason` | null | null | null | set | null |
| `step` | null | 1 to 4 | 4 | null | null |

Steps: 1 copy, 2 preparation of both variants, 3 measured runs, 4 verdict. In step 3 `run` counts the runs of both
variants, 1 to 2 x `repetitions`, and is updated at most once a second. `secondsLeft` is reserved and always null.
A job whose worker stopped is ended as `FAILED` within about a minute after a worker runs again (ADR 0103).

**Result.** For `DONE`, `GET /verifications/{verificationId}/result` returns the verdict and the evidence; for any
other status it answers 404.

**One at a time per suggestion.** While a verification of a suggestion is queued or running, starting another gives
409 `VERIFICATION_RUNNING` with `runningVerificationId`, so a client that lost the first response can find it.

**Cancel.** Only a queued job can be cancelled; the change is a compare-and-set, so a job the worker claimed in the
meantime gives 409 `VERIFICATION_NOT_CANCELLABLE`. A running replay cannot be stopped through the API.

**How long.** It depends on the size of the database copy and the number of repetitions; no duration is promised. The
result records the conditions of the run (limits, seeds, image digest).

## 2. Analysis
The worker analyses a project automatically when the collector sends new data (event `IngestBatchReceived` from
`qopt-ingest`), at most once per `qopt.analysis.min-interval` per project: a batch triggers a run when it arrived after
the start of the latest run and that run started at least the minimum interval ago (ADR 0018).
A script can ask for a run now with `POST /projects/{projectId}/analyses`, which answers `202` with `requestedAt` and
publishes `AnalysisRequested`. Nothing is stored by the request itself, so there is no analysis id to poll; poll the
latest run instead:

```bash
REQUESTED=$(curl -s -X POST "$QOPT/projects/1/analyses" -H "Authorization: Bearer $TOKEN" | jq -r .requestedAt)
until [[ "$(curl -s "$QOPT/projects/1/analyses/latest" -H "Authorization: Bearer $TOKEN" \
          | jq -r '.startedAt // empty')" > "$REQUESTED" ]]; do sleep 5; done
```

`GET /projects/{projectId}/analyses/latest` is cached for at most 5 minutes and the cache is cleared when a run
completes (event `AnalysisCompleted`), so a new run is visible as soon as it is stored. Before the first run it
answers 404 ([example](../examples/getLatestAnalysis/404-no-run-yet.json)).

If Kafka is unavailable, the request is still answered 202 and the failure is logged and counted; the next batch from
the collector triggers an automatic analysis once the minimum interval has passed.

## 3. Sequence of a verification
```mermaid
sequenceDiagram
  autonumber
  participant C as Client
  participant A as qopt-api
  participant DB as Platform database
  participant K as Kafka
  participant W as qopt-worker
  participant R as Replay container (PostgreSQL)
  C->>A: POST /suggestions/2/verifications
  A->>DB: insert verification_run (QUEUED), unique index refuses a second active job
  A-->>C: 201 {"id": 6, "status": "QUEUED", "queuePosition": 1}
  A->>K: VerificationRequested (after commit)
  K->>W: VerificationRequested
  W->>DB: claim the job (QUEUED to RUNNING, SKIP LOCKED)
  W->>R: restore the dump, apply the change for "after"
  loop warm-up and measured runs, interleaved in random order
    W->>R: replay the recorded statements (before / after)
  end
  W->>DB: measurements, verdict, job DONE, suggestion UNVERIFIED to VERIFIED
  W->>K: VerificationCompleted
  K->>A: VerificationCompleted (clears the cached workload counts)
  loop every 5 s until a final status
    C->>A: GET /verifications/6
    A->>DB: read
    A-->>C: 200 {"status": "RUNNING"} ... {"status": "DONE", "verdict": "IMPROVES"}
  end
  C->>A: GET /verifications/6/result
  A-->>C: 200 verdict, statistics, measurements, conditions
```
