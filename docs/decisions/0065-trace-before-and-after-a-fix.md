# ADR 0065: Trace before and after a fix (method T)

- Status: accepted (owner's go in the project thread, 2026-12-21: "давай" to the order S, then T, then W)
- Date: 2026-12-21

## Context
Replay (R, ADR 0005, 0035) checks a SELECT on a database copy. Several checks are about how often the application
runs a statement, not how fast one run is: C03 repeated query, C04 chatty request, C05 write one by one, C06
sequence per row, C17/A01. Their fix shows up only in the next trace of the real application. Until now the platform
showed only OPEN or NOT_DETECTED, which also happens when the endpoint simply was not called.

## Options
| Criterion | A. Status only (as before) | B. Store a measure per problem and run | C. Recompute from `statement_event` on read |
|---|---|---|---|
| Shows the size of the change | no | yes | yes |
| Survives statement retention | yes | yes | no (old events are deleted) |
| Cost per analysis | 0 | one `INSERT ... SELECT` | 0 (but every page view scans events) |
| "Endpoint not called" vs "fixed" | not told apart | told apart (no "after" row) | told apart |

## Decision
B. After each analysis the worker writes `problem_trace_measure` (V29) for every problem of the project whose
endpoint had requests in the window: requests, executions of the problem's statement (a JDBC batch counts once), all
statements of the endpoint, largest batch.

```mermaid
flowchart LR
    A1[analysis 1: problem found] --> M1[measure: before]
    F[fix deployed] --> A2[analysis N: endpoint called again]
    A2 --> M2[measure: after]
    M1 & M2 --> D[ProblemDetail.trace: FEWER / SAME / MORE]
```

| Field | Rule |
|---|---|
| before | measure of the first run that detected the problem |
| after | newest measure of a later run; absent until the endpoint is called again |
| change | executions per request after / before: < 0.9 FEWER, > 1.1 MORE, else SAME |

## Consequences
| | |
|---|---|
| Easier | C03-C06, C17, A01 get a measured result after the fix; the thesis can report before/after counts (KPI3) |
| Cost | one row per problem with an endpoint per analysis; problem detail reads one more statement |
| Risk | a different load mix changes per-request counts; 10 % tolerance and the request count are shown so a reader can judge |
| Not covered | time per request (R covers time); writes on a copy (W, next ADR) |
