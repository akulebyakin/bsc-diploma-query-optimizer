# ADR 0004: Collection through a data source proxy packaged as a Spring Boot starter

- Status: accepted; amended by ADR 0008 (module layout, Boot 4 starter in MVP scope)
- Date: 2026-10-28
- Deciders: owner
- Resolves the open question "agent technique" of ADR 0002 (alternative A stays valid; nothing is superseded).
- Refines the BA-block wording of US1.1; BA text unchanged.

## Context
ADR 0002 places the collector inside the target application. The technique was left open: bytecode instrumentation (a `-javaagent`) or a proxy around the JDBC `DataSource`. The collector must capture each executed statement, its duration, the HTTP endpoint and the first application frame of the call stack (US1.2), mask bind values before data leave the process (US1.4, NFR4), allow sampling (US1.3) and never break the application (NFR6, risk R4).

## Options
| Criterion | A. Bytecode instrumentation (Java agent) | B. Data source proxy (Spring Boot starter) |
|---|---|---|
| Change to target application | Start-up parameter only | One dependency and configuration properties; no source change |
| Statements, timings, call stack | Yes | Yes (proxy sees every JDBC call on the wrapped `DataSource`) |
| Bind values available for masking in-process | Yes | Yes (listener receives parameters separately from SQL) |
| HTTP endpoint and request id | Needs instrumentation of servlet stack | Servlet filter registered by auto-configuration |
| Compatibility risk (R4) | High: JVM, framework and library versions, class loading | Low: standard JDBC and Spring Boot extension points |
| Mature libraries | Byte Buddy, OpenTelemetry agent (large) | datasource-proxy (MIT), p6spy (Apache-2.0) |
| Effort for one developer | High | Low to medium |
| Statements outside the wrapped `DataSource` | Visible | Not visible (limitation) |

## Decision
Option B. The collector is a Spring Boot starter (`qopt-starter`) that wraps the application `DataSource` with a proxy (datasource-proxy library) and registers a request filter. It is enabled by adding the dependency and the properties `qopt.enabled`, `qopt.token`, `qopt.collector-url` and `qopt.app-packages`. B gives everything the research question needs (statements, timings, code location, request grouping) with fewer compatibility risks. Bytecode instrumentation is rejected for the thesis and listed as future work.

Design constraints that follow from requirements:
- **Fail-open (NFR6):** every exception inside the starter is caught and counted; the event queue is bounded and drops on overflow; sending runs on a background thread. A fault-injection test (collector down, network cut) is mandatory.
- **Masking (US1.4, NFR4):** bind values are never sent, logged or stored. The starter sends only a value shape per parameter (JDBC type, null flag, length bucket, leading/trailing `%`). Inline literals in SQL text are replaced with `?` before sending. An automated test checks that no raw value reaches the platform.
- **Sampling hook (US1.3, Should):** a `Sampler` interface decides per request (not per statement, so that N+1 detection sees whole requests). The MVP default samples every request.

## Consequences
- US1.1 acceptance criterion changes from "start-up parameter" to "dependency plus configuration properties, no source change" (updated in `docs/requirements/backlog.md`).
- Only statements issued through the wrapped Spring-managed `DataSource` are collected. Applications that create connections elsewhere are out of scope.
- The starter targets Java 17 and Spring Boot 3.x with Hibernate 6.x; other frameworks need their own integration. Spring Boot 4 / Hibernate 7 is out of MVP scope and listed as a limitation and future work (decided 2026-10-28; the current PetClinic `main` already uses Boot 4.1, so the MVP uses the last Boot 3.x commit, see `bench/petclinic/README.md`).
- Overhead (NFR1) must still be measured; a proxy is not free.
- Future work: bytecode instrumentation for applications that cannot take a dependency.
