# ADR 0098: Several services in one project, work of thread pools, measured held connections, foreign keys

- Status: accepted (owner's request to fix the findings, 2026-12-27)
- Date: 2026-12-27
- Amends: ADR 0064 (one mapping report per project), ADR 0086 (background runs), ADR 0087 (held connections),
  ADR 0090 (figures of a version), ADR 0091 (fix plan)

## Context
The system test of 2026-12-27 (DEF-55 to DEF-64, [defect log](../testing/qa/06-defect-log.md)) used an application of
several services with jobs, thread pools and Temporal. Some findings depended on the order of the starts, some work had
no name, and two kinds of fixes could not be verified.

## Options for SQL that a job gives to a thread pool
| Criterion | A. Add it to the run of the job | B. One run per task under the job's name | C. As before, `OTHER` |
|---|---|---|---|
| Time | tasks overlap, their sum exceeds the job's duration | each run has its own | none |
| N+1 inside a task | mixed with other tasks | visible | visible |
| Checks for jobs | yes | yes | no |

## Decision
**Option B:** `JOB X [pool]`.

| Subject | Decision |
|---|---|
| Pool tasks | Spring beans `ThreadPoolTaskExecutor` and `SimpleAsyncTaskExecutor`; only tasks submitted by background work |
| Temporal | qopt adds its interceptor through the options customizer, which starters from 1.22 on support; an application's customizer runs first and keeps its interceptors. A worker without the interceptor gives a warning |
| Services of a project | the newest mapping report of each `app_name`, checked with that service's statements; the finding names the service if there are several (V44) |
| Open Session in View | counts HTTP endpoints only. It is named as the cause of a held connection when the longest wait was outside a transaction (`idleInTransaction`, V46) and the service has it on; both findings are then one group |
| Row locks | a replay leaves out `FOR UPDATE` and similar clauses and says so; only executions with a value shape for every placeholder are offered |
| Rows loaded by id in a loop | `FIND_ALL_BY_ID`: one `findAllById(ids)` instead of an advice for a collection |
| Fix of a held connection | the fix plan compares runs before and after (V45): the median must be 20 % shorter, or, if most runs were short, long holds half as frequent. The comparison of versions shows the time too, also over MCP (`compare_versions`) |
| Foreign key without index | new check C21 `FK_WITHOUT_INDEX`, only if the application looks up rows by the key or deletes parent rows |

## Consequences
- Deploy the platform before the new collector: an older ingest rejects the field `idleInTransaction`.
- Work given to an executor that is not a Spring bean, to a `TaskScheduler` or to `CompletableFuture`'s common pool
  keeps the name `OTHER`; so do tasks submitted by an HTTP request.
- Without the new collector the general advice for a held connection stays.
- A replay without the lock clause does not measure waiting for locks.
- C21 finds a missing index in an empty test database, where no scan is slow; it offers no measured gain itself.
- Experiment 1 repeated (sixth run): C21 reports 3 foreign keys, all true and all known from the full scan; precision 0.872
  (0.867 without C21), recall 44/44.
