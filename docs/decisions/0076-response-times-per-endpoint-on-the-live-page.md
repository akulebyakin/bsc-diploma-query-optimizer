# ADR 0076: Response times per endpoint on the Live page

- Status: accepted (mockup approved by the owner on 2026-12-25)
- Date: 2026-12-25

## Context
The owner wants to see which endpoints were slow while the application or its tests ran, how much of that was the
database, and what was found there, for any period up to all time. The collector sent only SQL statements: no response
time, nothing about requests without SQL, nothing about tests. The Live ingest card showed statement times of the last
5 minutes.

## Options
| Question | Chosen | Rejected |
|---|---|---|
| Response time | the collector measures each request and sends a `RequestEvent` | sum of the statement times: only the database part |
| "All time" | hourly totals per endpoint, source and duration bucket, written with the batch | reading every request: grows without limit; a materialized view: minutes old |
| Percentile over long periods | histogram, 8 buckets per doubling, interpolated between the bucket's real ends (under 9 % off) | an exact p95 per hour: hours cannot be added up |
| Tests or application | found on the call stack at start, or `qopt.source` | a second access key per environment |

## Decision
- Protocol: `EventBatch.requests` and `EventBatch.source`, both optional, so the version stays 1. A request event has
  the route pattern, start, duration, time in the database and number of statements. No URL, parameter, status or user:
  **no field carries a value of the application**.
- Collector: the request filter measures from the first filter to the end of the response, asynchronous ones included.
  Time in the database is the time of JDBC calls on the request thread.
- Storage (V34): `request_event` per request, `endpoint_hourly` with the totals, both in the transaction of the batch.
  Requests stored before keep their database time and have no response time.
- API: `getEndpointAnalytics`. Up to 24 hours it reads the requests, longer periods the hourly totals.
- Web: page **Live** (SCR-15), opened by the connection state in the project switcher and on Problems. It replaces the
  Live ingest card. Mockup and comparison: [`docs/ux/mockups/live-page`](../ux/mockups/live-page/README.md).

## Consequences
- Update the platform before the applications: an older ingest answers 400 to the new fields.
- An application with an older collector still works; the page then shows the database time only.
- Request volume follows the sampling of the collector (`Sampler`).
- One row per request has no retention rule yet; the hourly totals would survive one.

## Amendment 2026-12-27: p95 over time
Each step of the series also has `p95ResponseMs`, from the same duration buckets as the p95 of an endpoint (under 9 % off),
drawn as a dashed line. The approved mockup had the average only; an average hides a few slow requests.
