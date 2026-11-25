# qopt-worker

Worker service (ADR 0017, implementation plan step B5): analysis of the recorded workload (N+1 and full-scan detection,
recommendations) and replay verification of suggestions on isolated database copies (ADR 0005, 0006). Java 25,
Spring Boot 4 (ADR 0020). No public web endpoint: the embedded server serves only the management port (default
8081: `/actuator/health`, `/actuator/info`, `/actuator/prometheus`), which the reverse proxy does not route.

## How jobs arrive (ADR 0018)
| Topic | What the worker does |
|---|---|
| `qopt.verification.requested` | claims exactly that verification if it is still QUEUED (`FOR UPDATE SKIP LOCKED`), replays it, stores runs and verdict (DONE) or ends it REFUSED/FAILED, then publishes `qopt.verification.completed` |
| `qopt.analysis.requested` | runs an analysis of the project, publishes `qopt.analysis.completed` |
| `qopt.ingest.batch-received` | runs an analysis only if the latest batch is newer than the start of the latest analysis and that analysis started at least `qopt.analysis.min-interval` (5 min, proposal) ago; both times are read from `ingest_batch` and `analysis_run` |

- The database is the source of truth: every handler checks the rows first, so a duplicate or late record does nothing.
- Fallback sweep (the former `VerificationWorker` poller): every `QOPT_VERIFICATION_SWEEP_INTERVAL` (60 s, proposal)
  it claims QUEUED jobs older than `QOPT_VERIFICATION_SWEEP_MIN_AGE` (60 s). A lost event delays a job; it does not lose
  it. The sweep also runs while Kafka is down (`SweepWithoutKafkaIT`).
- Errors: a record whose handling throws is retried `qopt.worker.kafka.retries` times (2) and then published to
  `<topic>.DLT`; an unreadable record (bad JSON, unknown schema version) goes there at once. A verification that fails
  during its replay is not such an error: the job ends FAILED in the database.
- `Error`s (ADR 0030): Spring Kafka stops a listener container when an `Error` reaches it, so every listener contains
  the failure of one job. A verification that throws an `Error` (for example `NoClassDefFoundError`) ends FAILED with
  the reason; any other handler that throws one logs it, counts it in `qopt_worker_listener_errors_total{listener}` and
  sends the record to `<topic>.DLT` at once; the listener goes on with the next record. Errors that make the JVM
  unusable (`OutOfMemoryError`, `InternalError`, `UnknownError`; `FatalErrors`) are thrown on; the image's
  `-XX:+ExitOnOutOfMemoryError` ends the process on out-of-memory.
- `max.poll.records=1`; `max.poll.interval.ms` 60 min (proposal), longer than the restore bound (30 min) plus the runs.
- Publishing happens after the result is committed; a failed publish is counted in
  `qopt_events_publish_failures_total` and not retried.
- One verification and one analysis at a time per process. Replays run on one dedicated platform thread
  (`ReplayThread`, ADR 0020), never on a virtual, consumer or scheduler thread.

## Analysis copy (ADR 0005, amendment "wave 3")
Without `QOPT_ANALYSIS_JDBC_URL` the worker restores the project's latest registered snapshot from `QOPT_SNAPSHOT_DIR`
(mounted read-only) into a fresh PostgreSQL container with `qopt-replay`'s `SnapshotDatabase`, plans the captured
statements there with the copy's read-only role, records the snapshot in `analysis_run.snapshot_id` and removes the
container. Without a registered snapshot, a folder or the file, the run stores the N+1 findings and the full-scan step
is SKIPPED with the reason. `QOPT_ANALYSIS_JDBC_URL` overrides the restore for every project (tests).

The container limits come from `qopt.replay.container.*` (`QOPT_REPLAY_CPUS`, `QOPT_REPLAY_MEMORY`, 1 GB in
`qopt-worker.yml` for the production VM, `QOPT_REPLAY_SHARED_BUFFERS`, `QOPT_REPLAY_RESTORE_TIMEOUT`); the values used
are recorded with every verification result.

## Database account
The worker connects with `QOPT_DB_WORKER_USER` / `QOPT_DB_WORKER_PASSWORD`, by default its own role `qopt_worker`
(member of `svc_worker`, migration V14). The materialized view `mv_endpoint_daily_stats` is refreshed through the
`SECURITY DEFINER` function `refresh_endpoint_daily_stats()` (V15), which only `svc_worker` may call, so the worker
never holds the `app_admin` password (`maintenance/EndpointStatsRefresh`).

## Meters and logs (ADR 0023)
`qopt_analysis_duration_seconds{trigger}`, `qopt_verification_duration_seconds{status}`,
`qopt_verification_total{status,verdict}` (`verdict="NONE"` unless DONE), `qopt_verification_queue_depth`,
`qopt_events_publish_failures_total`. Logs are ECS JSON lines on the console (`logging.structured.format.console=ecs`).

## Configuration and run
The configuration file is `qopt-worker.yml`, not `application.yml` (a name kept from the time when `qopt-platform`, removed
in step B11, had the plain jar of this module on its classpath). Artifacts: the plain jar and the executable jar with
the classifier `exec`.

```bash
./mvnw -pl qopt-worker -am package -DskipTests
QOPT_DB_WORKER_PASSWORD=... QOPT_DB_ADMIN_PASSWORD=... QOPT_KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
  QOPT_SNAPSHOT_DIR=/srv/qopt/snapshots java -jar qopt-worker/target/qopt-worker-0.1.0-SNAPSHOT-exec.jar
```

The worker needs a reachable Docker daemon for restores and replays (the only service with the Docker socket).

## Tests
`./mvnw -pl qopt-worker -am verify` (Docker for `*IT`: PostgreSQL 18.0 and Kafka 4.1 containers, plus one PostgreSQL
container per restore). Workload rows are inserted with SQL fixtures (`testsupport/WorkloadFixtures`), never through the
ingest endpoint. Unit and property tests of the analysis logic, PIT targets as in `docs/testing/strategy.md` section 6;
`PetClinicAnalysisIT` (analysis end to end), `AnalysisCopyIT` (snapshot restore), `VerificationIT` (claims, stored
results), `VerificationWorkflowIT` (event → real replay → DONE → `verification.completed`), `WorkerEventsIT`
(duplicate events, automatic analysis at most once per interval, dead-letter topic, meters on the management port),
`WorkerObservabilityIT` (every meter of the dashboards and alerts before the first job, ECS log lines with the trace ID
of the event's `traceparent` header), `SweepWithoutKafkaIT` (Kafka down, the sweep runs the job).
