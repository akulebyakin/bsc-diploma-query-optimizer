# ADR 0112: Figures per query on the Live page

- Status: accepted (requested by the owner on 2026-12-29, who chose the look among [three](../ux/mockups/live-monitoring/README.md))
- Date: 2026-12-29

## Context
The Live page shows endpoints and their problems. The owner wants to watch the queries themselves: how many run, how
long they take, which ones fail, and what runs them: HTTP, Kafka, Temporal, jobs and everything else we support. The
collector already sends all of this; only totals per query are missing, so a long period would read every statement.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| Long periods | hourly totals per query, written with the batch (`query_hourly`) | reading `statement_event`: about ten times as many rows as requests; a materialized view: minutes old |
| Shape of a total | per hour, query, endpoint, place in the code, source and duration bucket, like `endpoint_hourly` (ADR 0076) | per query only: no Kafka or Temporal share; no buckets: no percentile |
| Kafka, RabbitMQ and JMS | told apart by the first word of the endpoint name | one kind "listener", as in the endpoint list |
| Look | single queries as moving dots, with one filter by type | shares in a ring; a lane per type; overview tiles, found overloaded |
| Application or tests | stored per batch (`ingest_batch.source`), since a statement outside a request has no other source | only statements of a request |

## Decision
- Storage (V53): `query_hourly`, written in the transaction of the batch. Statements stored before are added by the
  migration. `rebuild_query_hourly(project)` computes the totals again; IngestIT compares both.
- API: `getQueryStatistics`. The last hour reads statements, longer periods the totals. The filter by origin or endpoint
  narrows the list of queries only, so that a part can be compared with the whole.
- `latest` in the same answer: single executions of the last minute, or of the minute that ends with the last one. The 100
  slowest or failed and an even sample of the others, about 500 at most.
- The page: dots and figures, then Queries or Endpoints. The tile of the average response and the hint about the slowest
  endpoint are gone; the endpoint list keeps their figures.
- A query is linked to its open problems at the same endpoint, except those about a whole request (too many queries,
  held connection, open session) or an unneeded index.
- Nothing changes in the collector or the protocol, so **the monitored application has no extra work**.

## Consequences
- Each batch writes a second set of totals; two batches of one project wait for each other only at the end of storing.
- Read time of the three statements together, 100 busy queries (1,200 rows an hour, PostgreSQL 18 in a container):
  one day 0.1 s, one week 0.5 s, 90 days 4 s. If that gets too slow, daily totals are the next step.
- Figures follow the sampling of the collector, as those of the endpoints do.
- Batches stored by an old ingest service between the migration and its restart are missing in the totals.
- Not collected yet: running queries, HTTP status, Kafka lag, failed messages and jobs, waiting time and attempts of
  Temporal. Each needs work inside the application, so its overhead is measured first.
