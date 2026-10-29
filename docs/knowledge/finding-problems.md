# Finding problems (current practice)

### Statement statistics in PostgreSQL
- Claim: the `pg_stat_statements` extension aggregates statements by structure; sorting by total execution time gives the "top-10 heaviest queries". In PostgreSQL 13 and newer the column is `total_exec_time` (older versions: `total_time`). The extension must be preloaded (`shared_preload_libraries`).
- Status: UNVERIFIED (ref. [9] in literature.md was not opened; open the page for the version used, PostgreSQL 18 in the spike)
- Source: [9]
- Use in thesis: AS-IS step 2 (Chapter 1.1); baseline B1 (manual top-10 by total time, ADR 0003)

### Slow query log
- Claim: `log_min_duration_statement = <ms>` makes the database write every statement slower than the threshold to the log. It shows slow statements, but not the code that issued them and not repeated cheap statements (N+1).
- Status: UNVERIFIED (open the PostgreSQL documentation page for this setting)
- Source: to be added
- Use in thesis: one sentence in AS-IS step 2 (Chapter 1.1); the limitation supports pain point P1

### Distributed tracing (Jaeger, OpenTelemetry)
- Claim: traces show the sequence of calls of one request and make duplicated database calls visible. Trace-based N+1 detection exists in a commercial tool [12]. Tracing across services is out of scope here (ADR 0003).
- Status: UNVERIFIED for OpenTelemetry/Jaeger (no source opened); [12] is opened for the Digma claim
- Source: [12]; add an OpenTelemetry source before mentioning it
- Use in thesis: AS-IS step 2/3 and analog Digma (Chapter 1.1, 1.3)

### Execution plan for a suspect statement
- Claim: `EXPLAIN (ANALYZE, BUFFERS)` runs the statement and shows the real plan, timings and buffer usage. `ANALYZE` executes the statement, so on write statements it changes data unless wrapped in a transaction that is rolled back.
- Status: UNVERIFIED (open the PostgreSQL EXPLAIN page)
- Source: to be added
- Use in thesis: AS-IS step 4 (Chapter 1.1); the platform runs EXPLAIN on the snapshot copy only (ADR 0005)
