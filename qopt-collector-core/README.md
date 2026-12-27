# qopt-collector-core

Framework-neutral collector used by both starters (ADR 0004, ADR 0008). Plain Java 17; the only runtime dependency is datasource-proxy (MIT). Both starters contain it (ADR 0095). No Spring, no Jackson.

## What it does
| Part | Class | Notes |
|---|---|---|
| Listener | `StatementListener` | One `StatementEvent` per executed statement: prepared statements through `CollectedPreparedStatement`, all others as a datasource-proxy listener; `CollectedConnection` wraps the connection (ADR 0094). A `PreparedStatement` batch is one event with `batchSize` = parameter sets; a `Statement` batch is one event per SQL string with the time split evenly. |
| SQL normalization | `SqlNormalizer` | Inline string and numeric literals become `?`, except row counts after `LIMIT`/`OFFSET`/`FETCH` and the `1` of `EXISTS (SELECT 1` (ADR 0071). Handles doubled quotes, `E'..'` backslash escapes, `B/X/N/U&` prefixes, dollar quoting, quoted identifiers, `$1` parameters. Comments are removed (they may carry values). A `\'` inside a plain string has two readings (escape under `standard_conforming_strings=off` or MySQL, closing quote otherwise). The text is lexed in both: when only the standard reading terminates every literal, it is used, so Hibernate's `like ? escape '\' fetch first ? rows only` becomes `like ? escape ? fetch first ? rows only` (one `?` per JDBC parameter plus one for the escape literal). Otherwise everything from the opening quote to the end of the statement is masked (fail closed). |
| Parameter shapes | `ParamShapes` | JDBC type (from the setter, `setNull` type or `setObject` target type; otherwise the Java class name), null flag, `LengthBucket`, leading/trailing `%`. The value is read only to compute the shape and is never stored (US1.4, NFR4). |
| Code location | `CodeLocator` | First stack frame in `appPackages`; skips the collector itself, CGLIB (`$$`), JDK proxies, Hibernate and ByteBuddy proxies. In a request or run `KnownLocations` remembers the place and walks the stack again once in 16, at most once a second, later once in ten seconds (ADR 0094). |
| Request context | `RequestContext` | Thread-local request id (128-bit random hex), endpoint `METHOD /route/{pattern}`, sampling decision. Before a route is matched the endpoint is `METHOD [unmatched]`. Methods other than the nine standard HTTP methods are reported as `OTHER`. Outside a request both are null. |
| Request times | `RequestContext`, `RequestEvent` | One event per finished request: total time, time in JDBC calls on the request thread, number of statements (ADR 0076). Also for requests without SQL. `source` of the batch is `TESTS` when a test framework started the collector. |
| Sampling | `Sampler`, `CollectorConfig.requestSampleRate` | Decides per request, before the first statement; a request left out gets connections without a proxy (`CollectedDataSource`, ADR 0094). Default: every request. |
| Queue | `EventQueue` | Bounded, non-blocking; overflow drops and counts. |
| Sender | `BatchSender`, `HttpBatchTransport` | Daemon thread; a batch is sent at `batchSize` or when its first event has waited `flushInterval`. `java.net.http`, connect and request timeouts, `Authorization: Bearer <token>`, no retries. |
| JSON | `JsonWriter` | Hand-written, RFC 8259 escaping, format of `qopt-protocol/README.md`. |
| Mapping report | `MappingScanner` | ADR 0064. Reads entities, tables, id generators, fetch and batch sizes from the JPA metamodel and Hibernate's runtime model (reflection, Hibernate 6 and 7), plus the six settings of `MappingReport.SETTINGS`. Sent once by `Collector.reportMapping` on its own daemon thread. |
| Facade | `Collector` | `start(config)`, `wrap(dataSource)` (never twice), `stats()`, `close()` (one final flush, at most 2 s). |
| Configuration | `CollectorConfig` | Rejects a URL with user information (credentials belong in the token and would reach logs); `toString` leaves out the token. A warning is logged once if the token would travel over plain http to a non-loopback host (NFR5). |

## `droppedEvents`
Each batch reports the events dropped since the previous successful batch: queue overflow plus events of batches that failed to send (connection error, timeout, non-2xx). Requests skipped by the `Sampler` are not counted. `Collector.stats()` keeps the totals separately.

## Fail-open (NFR6)
Listener, request context and sender catch every exception except `VirtualMachineError`, count it and log only the exception class (never messages or values). `wrap` returns the original data source on failure. The application thread never waits for the network: it only offers to the bounded queue.

## Known limitations
- Statements on threads other than the request thread (async, thread pools) are collected as outside a request.
- Only statements issued through a wrapped `DataSource` are visible (ADR 0004).
- The normalizer is a lexer, not a parser; `IN (?, ?, ?)` lists are not collapsed.
- The normalized form changes with the length of `IN (...)` lists; grouping is left to detection.
- `close()` waits at most 2 s for the final flush; on Java 17 the `HttpClient` has no `close()` and is left to the garbage collector.
- Overhead (NFR1): p95 +3.5%, CPU +4.2% on ordinary pages of PetClinic; limit 15% and goal 5% for p95 met, goal 3% for CPU not met ([report](../docs/experiments/collector-overhead/README.md)).

## Tests
`./mvnw -pl qopt-collector-core test` runs the unit tests without Docker: normalization, shapes, masking (marker values never in the produced JSON), code location, JSON escaping, queue overflow, and fault injection (URL unreachable, HTTP 500, server that never answers, exceptions in listener and sender).
