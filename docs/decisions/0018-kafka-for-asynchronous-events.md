# ADR 0018: Kafka for asynchronous events; the database stays the source of truth

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Amends ADR 0012 (database polling as the only trigger of the verification worker).

## Context
With three services (ADR 0017) the API must tell the worker that a verification was requested, ingest must tell the
worker that new data arrived, and the worker must tell the API that results exist. The maximum level of the criterion
asks for asynchronous communication through RabbitMQ or Kafka. ADR 0012 uses the database as the queue
(`verification_run` with `FOR UPDATE SKIP LOCKED`). The owner prefers Kafka.

## Options
| Criterion | A. Kafka | B. RabbitMQ | C. Database polling only (ADR 0012) |
|---|---|---|---|
| Meets the criterion | Yes | Yes | No |
| Model | Retained log, consumer groups | Queue, message removed when acknowledged | Table rows |
| Ingest events | Good fit; can be read again | Fit | - |
| Job queue | Works: one partition per worker, retry and dead-letter topics | Natural fit | Works |
| Memory (estimate) | About 0.6-1 GB (single KRaft broker) | About 0.15 GB | None |

## Decision
Option A, Apache Kafka in KRaft mode, one broker, Spring for Apache Kafka.
- Topics (names as constants in `qopt-service-commons`): `qopt.ingest.batch-received`, `qopt.analysis.requested`,
  `qopt.analysis.completed`, `qopt.verification.requested`, `qopt.verification.completed`,
  `qopt.project.key-rotated`; key = project ID (order per project); dead-letter topics `<topic>.DLT`.
- Events are Java records with `eventId`, `schemaVersion` and `occurredAt`, serialised as JSON with an explicit target
  type per listener (no type headers from the producer).
- **The database is the source of truth.** A service commits its rows first and publishes after commit
  (`@TransactionalEventListener(phase = AFTER_COMMIT)`). Consumers are idempotent: the worker claims a verification
  with the existing `UPDATE … WHERE status = 'QUEUED' … SKIP LOCKED`, so a duplicate does nothing.
- Lost messages: the worker keeps a sweep (the ADR 0012 poller with a longer interval, proposal 60 s) that picks up
  QUEUED jobs older than the interval. A lost event delays a job; it never loses it.
- Producer: idempotence on, `acks=all`. Consumer for verifications: `max.poll.records=1` and a poll interval longer
  than the longest allowed replay. Errors: `DefaultErrorHandler` with bounded retries, then the dead-letter topic;
  the job itself ends FAILED in the database with a reason.
- Automatic analysis: on `batch-received` the worker runs an analysis when the latest batch of the project is newer
  than its latest analysis and the last analysis started at least `qopt.analysis.min-interval` ago (proposal 5 min).
  No new table: both times are read from `ingest_batch` and `analysis_run` through existing indexes.
- Trace context travels in Kafka headers (ADR 0023).

## Consequences
- A transactional outbox is not used; the cost is a possible delay up to the sweep interval when a publish fails,
  measured by `qopt_events_publish_failures_total` and alerted on.
- Kafka uses noticeably more memory than RabbitMQ; the broker heap is limited (proposal 512 MB).
- The retained ingest log allows re-running analysis from events later (not used in the MVP).
- Integration tests need Testcontainers Kafka.
