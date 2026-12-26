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

| Rule | Behaviour |
|---|---|
| Idempotence | the database is the source of truth: handlers check rows first, so a duplicate or late record does nothing |
| Fallback sweep | every `QOPT_VERIFICATION_SWEEP_INTERVAL` (60 s) claims QUEUED jobs older than `QOPT_VERIFICATION_SWEEP_MIN_AGE` (60 s); a lost event only delays; runs with Kafka down (`SweepWithoutKafkaIT`) |
| Failing record | retried `qopt.worker.kafka.retries` (2) times, then `<topic>.DLT`; unreadable → `.DLT` at once. A replay failure is not an error: the job ends FAILED |
| `Error`s (ADR 0030) | contained per job: a verification ends FAILED; other handlers log, count `qopt_worker_listener_errors_total{listener}`, send to `.DLT`, continue. `OutOfMemoryError`, `InternalError`, `UnknownError` are rethrown; `-XX:+ExitOnOutOfMemoryError` ends the process |
| Polling | `max.poll.records=1`; `max.poll.interval.ms` 60 min (> 30 min restore bound + runs) |
| Publishing | after commit; failure counted in `qopt_events_publish_failures_total`, not retried |
| Concurrency | one verification and one analysis per process; replays on one dedicated platform thread (`ReplayThread`, ADR 0020) |

## Analysis copy (ADR 0005, amendment "wave 3")
| Case | Behaviour |
|---|---|
| Default | restore the project's latest snapshot from `QOPT_SNAPSHOT_DIR` or, when uploaded, `QOPT_SNAPSHOT_UPLOAD_DIR` (read-only mounts) into a fresh container (`SnapshotDatabase`), plan the statements with the read-only role, record `analysis_run.snapshot_id`, remove the container |
| No snapshot, folder or file | N+1 findings stored; full-scan step SKIPPED with the reason |
| `QOPT_ANALYSIS_JDBC_URL` set | overrides the restore for every project (tests) |
| Container limits | `QOPT_REPLAY_CPUS`, `QOPT_REPLAY_MEMORY` (1 GB in production), `QOPT_REPLAY_SHARED_BUFFERS`, `QOPT_REPLAY_RESTORE_TIMEOUT`; recorded with every result |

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
Configuration file: `qopt-worker.yml` (not `application.yml`). Artifacts: plain jar and executable jar (classifier `exec`).
Needs the Docker daemon (the only service with the Docker socket).

```bash
./mvnw -pl qopt-worker -am package -DskipTests
QOPT_DB_WORKER_PASSWORD=... QOPT_DB_ADMIN_PASSWORD=... QOPT_KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
  QOPT_SNAPSHOT_DIR=/srv/qopt/snapshots java -jar qopt-worker/target/qopt-worker-0.1.0-SNAPSHOT-exec.jar
```

## Tests
`./mvnw -pl qopt-worker -am verify` (Docker: PostgreSQL 18.0, Kafka 4.1, one container per restore). Workload rows come
from SQL fixtures (`testsupport/WorkloadFixtures`); PIT targets: `docs/testing/strategy.md` section 6.

| IT | Covers |
|---|---|
| `PetClinicAnalysisIT` | analysis end to end |
| `AnalysisCopyIT` | snapshot restore |
| `VerificationIT` | claims, stored results |
| `VerificationWorkflowIT` | event → real replay → DONE → `verification.completed` |
| `WorkerEventsIT` | duplicates, automatic analysis at most once per interval, dead-letter topic, meters |
| `WorkerObservabilityIT` | every dashboard and alert meter before the first job; ECS lines with the event's trace ID |
| `SweepWithoutKafkaIT` | Kafka down, the sweep runs the job |
