# ADR 0113: Outcomes of requests and runs, off by default

- Status: accepted (requested by the owner on 2026-12-29: cheap signals first, kept only if the overhead stays acceptable)
- Date: 2026-12-29

## Context
The Live page (ADR 0112) should also show failed requests, messages and jobs, the queue wait and retries of Temporal
activities, and the Kafka lag. The collector does not send them. CPU is already above its goal (+4.2%, goal 3%).

## Options
| Signal | Chosen | Rejected |
|---|---|---|
| Failed HTTP request | status of the response, read once at the end | exception class or message: may hold data |
| Failed message, job, activity, `@Async` | an exception left the method | hooks into the error handlers of each framework |
| Temporal wait and attempt | already in `ActivityInfo` of the attempt | queries to the Temporal server |
| Kafka lag | `records-lag` of the consumers in the process, read by the sender thread at most every 10 s | asking the broker for end offsets: a call over the network |
| Queries that run right now | not built | a second event per statement would double the cost per statement |

## Decision
- One switch, `qopt.run-outcomes`, **off by default**. With it a request or run gets `outcome` (`failed`, `httpStatus`,
  `attempt`, `waitedNanos`) and some batches get `queues` (`group`, `topic`, `messages`).
- An older platform rejects fields it does not know, so without the switch nothing new is sent, and the platform is
  updated first.
- Names of topics and groups leave the application; no exception, message, key or offset does.
- Whether it is switched on by default is decided by the outcomes series of the
  [overhead experiment](../experiments/collector-overhead/PROTOCOL.md), whose rule is fixed before the runs.

## Consequences
- An exception that the method or a framework inside it handles is not counted, nor a failed future of `@Async`.
- The lag covers the partitions of this instance as of the last fetch: a listener that hangs reports an old number.
- The platform accepts the fields but does not store or show them until the measurement is done.
