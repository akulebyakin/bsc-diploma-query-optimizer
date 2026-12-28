# ADR 0100: Queries inside a run on the Live page

- Status: accepted (mockup approved by the owner on 2026-12-28)
- Date: 2026-12-28

## Context
The Live page shows how long an endpoint, listener, job or activity takes and how many queries it runs, but not which
ones. The owner wants to see them without more load on the monitored application.

## Decision
The details of an endpoint get a block "Queries". It reads only what the collector already sends (`request_event`,
`statement_event`): no change of the protocol, the collector or the database.

| View | Content |
|---|---|
| Typical (first) | one recorded run, the median by time of the newest 500 of the period: each query at its place on a time axis; the gaps are the application |
| Slowest | the same for the slowest run of the whole period |
| Average | per query over the newest 500 runs: time per run, executions, share of the runs that execute it |

| Detail | Choice |
|---|---|
| One row | the same query from the same place in the code; repeated ones as "×11" in one row |
| Order | order of execution |
| API | `getRunQueries`, read when an endpoint is opened, not with every new batch: the rows would move while they are read |
| Limits | 200 queries per list, those with the most time; bars closer than 1/400 of the run are drawn as one |
| Slowest run of 7 days or longer | the hourly totals name the hour, then only its runs are read |

## Alternatives
| Alternative | Why not |
|---|---|
| Average of all runs of the period | reads every statement of the period |
| Several typical runs, or a choice of any run | more controls for the same answer |
| Whole call chain, transactions, activities of one workflow | need more collection, so its overhead has to be measured first |
| Plans from the live database | load on that database; plans come from the copy (ADR 0005) |

## Consequences
- Starts are stored to a millisecond, durations exactly: queries shorter than that may look a little apart or overlap.
- Statements deleted by the retention are missing, so an old slowest run can be shown without queries.
- A run of an older collector has no length; its axis ends with its last query.

Mockup and built page: [`docs/ux/mockups/run-queries`](../ux/mockups/run-queries/README.md).
