# ADR 0113: Outcomes of requests and runs, on by default except for listeners

- Status: accepted (requested by the owner on 2026-12-29: cheap signals first, kept only if the overhead stays acceptable)
- Date: 2026-12-29, defaults decided by the measurement on 2026-12-30

## Context
The Live page (ADR 0112) should also show failed requests, messages and jobs, the queue wait and retries of Temporal
activities, and the Kafka lag. The collector did not send them. CPU was already above its goal (+4.2%, goal 3%).

## Options
| Signal | Chosen | Rejected |
|---|---|---|
| Failed HTTP request | status of the response, read once at the end | exception class or message: may hold data |
| Failed message, job, activity, `@Async` | an exception left the method | hooks into the error handlers of each framework |
| Temporal wait and attempt | already in `ActivityInfo` of the attempt | queries to the Temporal server |
| Kafka lag | `records-lag` of the consumers in the process, read by the sender thread at most every 10 s | asking the broker for end offsets: a call over the network |
| Queries that run right now | not built | a second event per statement would double the cost per statement |

## Decision
- `qopt.run-outcomes`, **on by default**: a request, job, activity or `@Async` run gets `outcome` (`failed`,
  `httpStatus`, `attempt`, `waitedNanos`).
- `qopt.listener-outcomes`, **off by default**: the same for Kafka, RabbitMQ and JMS listeners, plus `queues` (`group`,
  `topic`, `messages`) with the Kafka lag. `qopt.run-outcomes=false` switches this off too.
- Names of topics and groups leave the application; no exception, message, key or offset does.
- V54 stores the outcomes per request, their hourly totals per endpoint, and the last lag per consumer group and topic.
- Live shows them for a chosen type, and failed requests in the list of endpoints. A reading of the lag older than
  3 minutes is not shown.

The rule was fixed before the runs ([protocol](../experiments/collector-overhead/PROTOCOL.md#outcomes-series)); change
against the collector without outcomes:

| Work | CPU | Limit | Default |
|---|---|---|---|
| HTTP, 10 blocks | -1.5% [-3.6; +0.5], p95 -1.5% [-3.6; +0.6] | +1 point | on |
| `@Async`, 16 blocks | -2.2% [-8.5; +4.5] | +5% | on |
| `@Scheduled`, 16 blocks | -3.7% [-12.1; +5.6] | +5% | on |
| Temporal, 8 blocks, no control | +3.7% [-8.1; +17.0] | +5% | on |
| Kafka with its lag, 16 blocks | **+6.4%** [-1.7; +15.2] | +5% | **off** |
| RabbitMQ, JMS | not measured | - | **off** |

## Consequences
- An older platform answers 400 to fields it does not know: **the platform is updated before the applications**.
- An exception that the method or a framework inside it handles is not counted, nor a failed future of `@Async`.
- The lag covers the partitions of one instance as of the last fetch: a listener that hangs reports an old number, and
  of several instances the last report counts.
- The intervals are wide: neither the cost for Kafka nor its absence elsewhere is proven; the rule judges the point
  estimate.
