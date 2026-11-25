# ADR 0020: Java 25 and virtual threads for the services; libraries stay on Java 17

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Amends ADR 0008 (platform on Java 21).

## Context
The platform runs on Java 21. The owner asked for virtual threads. On Java 21 a virtual thread that blocks inside a
`synchronized` block pins its carrier thread; JDK 24 removed most of this pinning (JEP 491). Java 25 is a long-term
support release and is supported by Spring Boot 4 (to be confirmed against the Spring Boot system requirements page
when the toolchain is changed). The collector libraries run inside users' applications and must keep Java 17.

## Options
| Criterion | A. Services on Java 25, libraries on 17 | B. Everything on 21 | C. Everything on 25 |
|---|---|---|---|
| Virtual threads without `synchronized` pinning | Yes | No | Yes |
| Users on Java 17 can use the starter | Yes | Yes | No |
| Build complexity | Release level per module | One level | One level |

## Decision
Option A.
- `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate`, `qopt-service-commons`: `maven.compiler.release=25`,
  images on a Java 25 runtime.
- `qopt-protocol`, `qopt-collector-core`, both starters, `qopt-verdict`, `qopt-replay`: release 17. An enforcer rule
  (bytecode level check) fails the build if one of them needs a newer runtime. The Boot 3 starter's test application
  also runs on JDK 17 in CI.
- `spring.threads.virtual.enabled=true` in `qopt-api` and `qopt-ingest` (request handling, `@Async`, scheduled tasks).
- The connection pool size stays explicit: virtual threads do not add database capacity.
- The replay measurement in `qopt-worker` runs on one dedicated platform thread, never on a virtual thread, so that
  scheduling does not add noise to measured times (ADR 0005).
- Whether the PostgreSQL JDBC driver still pins on Java 25 is checked in its release notes during implementation and
  recorded; no claim before that.
- Effect is measured, not assumed: the existing k6 load test runs with virtual threads off and on, both results
  saved under `docs/testing/load/`.

## Consequences
- CI needs JDK 25 for the build and JDK 17 for the library compatibility check.
- Developers need JDK 25 locally (README).
- If the measured effect is nil, the setting stays (it is harmless) and the result is reported as it is.
