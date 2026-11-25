# ADR 0007: Platform stack - Spring Boot monolith with server-rendered UI

- Status: accepted; amended by ADR 0008 (module list, platform on Spring Boot 4); ADR 0009 replaces HTTP Basic with form sign-in for the web interface; amended by ADR 0016 (JPA in the API service) and ADR 0017 (three services instead of one monolith)
- Date: 2026-10-28
- Deciders: owner

## Context
The platform needs ingest, analysis, recommendation, verification and a small web UI (US5.1, US5.2). The contribution is the verification gate (ADR 0001), not the UI. One developer (R1).

## Options
| Criterion | A. Spring Boot monolith + Thymeleaf + htmx | B. Spring Boot REST API + React SPA | C. Python service for analysis/statistics + Java starter |
|---|---|---|---|
| Languages and builds | Java, one build | Java + TypeScript, two builds | Java + Python, two runtimes |
| Code size | Smallest | Large | Medium |
| Test stack | One (JUnit, Testcontainers) | Two | Two |
| UI quality | Plain but sufficient | Richer | Depends |
| Risk to research schedule | Low | High (time sink) | Medium |

## Decision
Option A. One deployable Spring Boot application (Java 21) with Thymeleaf pages and htmx for small interactions. Build with Maven (multi-module: `qopt-protocol`, `qopt-starter`, `qopt-platform`). Metadata in PostgreSQL via Spring JDBC and Flyway. The verifier starts PostgreSQL containers through Testcontainers used as a library. Statistics with Apache Commons Math.

Authentication in the MVP: one administrator configured through environment variables (HTTP Basic) for the UI and project registration; project tokens (random 32 bytes, stored as SHA-256 hash) for ingest (US7.1). Roles (US7.2) are Should.

All dependencies must have permissive licenses; the owner is asked before any copyleft dependency.

## Consequences
- The platform container needs access to the Docker socket to start verification containers. Acceptable for local and staging use; stated as a security limitation.
- A REST API with OpenAPI (ADR 0003 scope) is limited to ingest in the MVP.
- The UI is functional, not polished; usability (KPI4, NFR7) is evaluated later and may require changes.
