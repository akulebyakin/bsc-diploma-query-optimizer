# ADR 0030: An Error in one worker job ends that job, not the worker

- Status: accepted (coding role, 2026-11-25); owner reviews in the pull request
- Date: 2026-11-25
- Deciders: coding role, for the defect found by the B12 system test (LOG.md, B12 entry)
- Amends ADR 0018 (error handling of the worker's listeners) and ADR 0012 (final status of a verification).

## Context
ADR 0018 gives the worker's Kafka listeners a `DefaultErrorHandler`: bounded retries, then the dead-letter topic. That
handler sees exceptions only. When a `java.lang.Error` leaves a listener method, Spring Kafka logs it and stops the
listener container for good (shown without a broker by `ListenerContainerErrorTest.anErrorThatReachesTheContainerStopsIt`).
The B12 system test hit this: the worker image lacked the Testcontainers jars, the first analysis died with
`NoClassDefFoundError`, and the `ingest.batch-received` container stopped, so no later batch started an analysis until
the worker was restarted. `VerificationWorker` caught `Exception` only, so the same error during a replay would have
left the job RUNNING. Other errors of this kind are plausible on odd input, for example `StackOverflowError` in a
recursive step on a deeply nested statement.

Some errors do mean that the JVM cannot be trusted any more. Going on with the next job after an `OutOfMemoryError`
can corrupt state or fail in unrelated places.

## Options
| Criterion | A. Leave as is | B. Contain every Error | C. Contain non-fatal Errors, let fatal ones through |
|---|---|---|---|
| One bad record stops later jobs | Yes | No | No |
| Job left RUNNING after an Error | Yes | No | No (best-effort FAILED, then rethrown) |
| Worker goes on after OutOfMemoryError | No (container stops) | Yes (unsafe) | No |
| Code | None | Small | Small |

## Decision
Option C.
- **Rule** (`io.github.akulebyakin.qopt.worker.FatalErrors`): fatal are all `VirtualMachineError`s except
  `StackOverflowError`, that is `OutOfMemoryError`, `InternalError` and `UnknownError`. Every other `Error`
  (`NoClassDefFoundError` and other `LinkageError`s, `AssertionError`, `StackOverflowError`) is contained.
  `StackOverflowError` is treated as recoverable because the stack is unwound when it reaches the job's handler.
- **Verification**: `VerificationWorker` ends the job as FAILED with the reason `<ErrorClass>: <message>` (at most 500
  characters, as for exceptions) and goes on with the queue. For a fatal error it also tries to end the job as FAILED,
  so that it does not stay RUNNING, and then throws the error on.
- **Listeners**: each handler of `WorkerListeners` catches a contained error, logs it at ERROR with the record's
  topic, partition, offset and key, counts it in `qopt_worker_listener_errors_total{listener}` and throws a
  `ListenerErrorException`. The error handler treats that exception as not retryable (a retry would fail the same
  way) and publishes the record unchanged to `<topic>.DLT`; the container goes on with the next record. Fatal errors are
  rethrown unchanged.
- **Fatal errors in production**: the image starts the JVM with `-XX:+ExitOnOutOfMemoryError`
  (`docker/java-service.Dockerfile`), so an out-of-memory error ends the process and the container restart policy
  starts a new worker. An `InternalError` or `UnknownError` stops the listener container (Spring Kafka logs it at
  ERROR); the fallback sweep of ADR 0018 still runs queued verifications.

## Consequences
- One failing analysis or verification no longer blocks later batch-triggered analyses or verifications.
- The new counter is registered at start-up with value 0 per listener (B14 convention); no alert rule uses it yet.
- A listener container stopped by a fatal error other than out-of-memory is not visible in the health endpoint; a
  health indicator for the listener containers is possible future work.
- Tests: `FatalErrorsTest`, `VerificationWorkerTest`, `MessagingUnitTest`, `ListenerContainerErrorTest` (a real
  listener container on a mock consumer) and `ListenerErrorIT` (Testcontainers Kafka).
