# ADR 0086: Background work is collected as runs

- Status: accepted
- Date: 2026-12-26
- Amended by: ADR 0098

## Context
The collector knew one kind of work: an HTTP request. SQL of a scheduled job, a message listener, an `@Async` method
or a workflow activity had no request id and no endpoint. Checks that work per request skipped it, and its
suggestions could not be verified (DEF-49, [#393](https://github.com/akulebyakin/bsc-diploma-query-optimizer/issues/393)).

## Options
| Question | Chosen | Rejected |
|---|---|---|
| What is a unit of work | a **run**: one execution of a job, listener, async method or activity attempt; it fills the fields of a request | a second event type: every query, check and page would need both |
| How the kind is sent | first word of the name (`JOB InvoiceJob.send`); the database computes `endpoint.kind` | a new protocol field: older platforms refuse it |
| Who names Spring work | a bean post-processor that puts one interceptor around annotated methods | a hook per framework (task scheduler, container factories): replaces the application's own settings |
| Temporal | module `qopt-temporal`, a worker interceptor added to the existing ones | Temporal in the starters: a dependency most applications do not need |
| Work nobody names | `OTHER Class.method`, one run per use of a connection | dropping it: the gap would stay invisible |
| Size of a result | rows the application really read (`rowsRead`) | plan estimate only: wrong for skewed data; stays as the fallback |

## Decision
| Kind | Name of a run | Found by |
|---|---|---|
| `ACTIVITY` | `<workflow type>/<activity type>`, each attempt is a run | `qopt-temporal` |
| `JOB` | `Class.method` | `@Scheduled` |
| `KAFKA`, `RABBIT`, `JMS` | `Class.method` | listener annotations |
| `ASYNC` | `Class.method` | `@Async` |
| `OTHER` | first application method on the stack | fallback, no duration |

- **Collector.** Work inside a request or another run belongs to that one. A failure of the collector never reaches the
  work. A class that a proxy could break is left alone, and its work stays under `OTHER`. No argument, message or
  workflow id is sent.
- **Rare work.** An analysis looks at the usual window; work that ran less often is analysed over a longer one, so a
  nightly job is not missed.
- **Verification.** The workload is every recorded execution of the statement, in requests and runs. The result
  estimates the time saved per request or run.
- **Live page.** Filter by kind; total database time; "New" for work first seen in the last 7 days; a mark when the
  database time per run of the last 24 hours is at least twice that of the 7 days before; the share of named queries.
- Storage: migration V38.

## Consequences
- Update the platform before the applications: an older ingest answers 400 to `rowsRead`.
- An older collector still works; its background SQL has no name.
- Jobs registered in code, Quartz, Spring Batch and the application's own threads are reported under `OTHER`. They can
  be named with `BackgroundRuns.start`.
- Checks for a connection held during a remote call and for a job that reads the same rows again: ADR 0087.
