# ADR 0012: The verification job is a scheduled worker inside the platform

- Status: accepted; amended by ADR 0017 (the worker becomes the service qopt-worker) and ADR 0018 (Kafka events trigger jobs; polling stays as a fallback sweep)
- Date: 2026-11-24
- Deciders: coding role, for issue #119 (asynchronous workflow test); owner reviews in the pull request

## Context
Verifications are queued by "Start verification" (SCR-07) as `verification_run` rows with status QUEUED (V9). The
replay engine (`qopt-replay`, ADR 0005) and the verdict (`qopt-verdict`, ADR 0006) existed, and
`VerificationRepository` could claim a job (`FOR UPDATE SKIP LOCKED`) and store a result, but nothing executed the
queue (PLAN.md step 9, "platform verification job ... open"). A replay takes seconds to minutes and starts a
container, so it cannot run inside the HTTP request.

## Options
| Criterion | A. Scheduled worker in the platform | B. Separate worker process | C. Message broker |
|---|---|---|---|
| New infrastructure | None (the database is the queue) | A second deployable | A broker (RabbitMQ, Kafka) |
| Two workers never take one job | Yes, `SKIP LOCKED` | Yes, `SKIP LOCKED` | Yes, broker semantics |
| Work in this release | Small | Medium | Large |
| Docker on the platform host | Needed | Needed on the worker host only | Needed on the worker host only |

## Decision
Option A. `VerificationWorker` polls every `qopt.verification.worker.poll-interval` (default 5 s), claims the oldest
QUEUED job, loads its `ReplaySpec` (suggestion kind, index DDL, recorded statement with the parameter shapes of its
latest execution, copy file, runs and seeds of the request), runs the replay outside any database transaction and
stores runs and verdict (DONE through the V10 trigger), or ends the job as REFUSED (cannot be replayed: other kinds
than CREATE_INDEX, no recorded execution, no copy folder or file) or FAILED (error during the run), with a reason of
at most 500 characters. `qopt.verification.worker.enabled=false` switches it off (the test configuration does, except
in `VerificationWorkflowIT`).

## Consequences
- The platform host needs a reachable Docker daemon for verifications; without one, jobs end as FAILED with the
  Testcontainers message.
- N+1 suggestions are refused until their mapping to an `NPlusOneChange` exists (parent statement, key column, batch
  form); this stays in PLAN.md step 9.
- A job stuck in RUNNING after a crash of the platform is not reclaimed automatically (no lease or heartbeat); solved by
  ADR 0103.
- Moving the worker to its own process later (option B) needs no schema change: it uses the same repository calls.

## Amendment 2026-11-28: which parameter shapes are replayed (defect E2E-3)
The manual end-to-end test on Spring PetClinic (2026-11-27) showed that the parameter shapes of the *latest* execution decide what a verification measures. One atypical last request then decides: an empty search (`%`, a match-all pattern), a NULL, or a leading wildcard (refused). The shapes now come from the combination that the most recorded executions of the statement had, the newest on a tie (`ReplaySpecs`, one grouped query over `statement_event.params`). The evidence records under `shapes` how many executions had these shapes and how many were recorded, so a result built on a minority shape is visible. Still open: a statement whose executions are split between several shape groups is measured with the dominant group only, and the workload period chosen in the request is not stored with the job, so all recorded executions count.
