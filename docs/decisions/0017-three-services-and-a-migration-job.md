# ADR 0017: Three services and a migration job on one shared database

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Amends ADR 0007 (one deployable monolith) and ADR 0012 (the verification worker inside the platform; its option B
  "separate worker process" is now taken).

## Context
The maximum level of the back-end criterion asks for several independently deployable services, each with one clear
job. The platform is one Spring Boot application (`qopt-platform`) with clear internal parts: ingest, analysis,
verification, the web API and the retired server pages (ADR 0011). The runtime needs of these parts differ:
- ingest receives traffic from target applications and must not lose data when analysis is slow or fails;
- analysis and verification restore database copies and start PostgreSQL containers: they need the Docker socket and
  much memory for a short time (ADR 0005);
- the web API holds user sessions and the identity integration.

The database has a documented 3NF schema of 32 tables with cross-table foreign keys, roles and grants
(`docs/database/`). One VM with 8 GB of memory is available (ADR 0025).

## Options
| Criterion | A. api, ingest, worker + migration job; shared database | B. Four services (analysis separate from verification) | C. Database per service |
|---|---|---|---|
| Each service has one runtime profile | Yes | Yes | Yes |
| Memory | 3 JVMs | 4 JVMs (about 0.4 GB more, estimate) | 3 JVMs + more databases |
| Schema and its documentation | Unchanged | Unchanged | Split; foreign keys across services lost |
| Coupling | Through the schema (documented) | Same | Through events and copies of data |
| Work | Medium | Higher | Much higher |

## Decision
Option A.
- `qopt-api`: JSON API for the SPA and experiment scripts, sign-in (ADR 0019), JPA (ADR 0016).
- `qopt-ingest`: collector endpoint, project-key check, JDBC batch insert, publishes `ingest.batch-received`.
- `qopt-worker`: analysis and replay verification; consumes Kafka events (ADR 0018); the only container with the
  Docker socket. Analysis and verification share the need for restored database copies, so they share a service.
- `qopt-migrate`: runs Flyway as `app_admin` and exits; the services start after it succeeded. No running service
  holds the `app_admin` password.
- One PostgreSQL database. Each service connects with its own login role (`qopt_api`, `qopt_ingest`,
  `qopt_worker`), member of a group role (`svc_api`, `svc_ingest`, `svc_worker`) with grants limited to the tables it
  writes and reads (migration V14; roles in `docs/database/sql/01_roles.sql`, because `app_admin` cannot create
  roles). `DatabasePrivilegesIT` checks one decision per role.
- The materialized view refresh moves to a `SECURITY DEFINER` function owned by `app_admin` (V15), executable by
  `svc_worker`; `EndpointStatsRefresher` no longer opens a connection as `app_admin`.
- Shared code: `qopt-service-commons` with message records, error codes, reference enums and logging and tracing
  configuration only; no business logic.
- `qopt-platform` is removed; its code moves with `git mv` (history kept); the Thymeleaf pages are deleted and their
  end-to-end tests are rewritten against the API and the worker.

## Consequences
- Ingest stays available while the worker restarts or runs a long verification; the risky Docker socket is mounted
  into one container only.
- The services are coupled through the shared schema. A schema change is coordinated through `qopt-migrate` and the
  per-role grants; this is a known pattern ("shared database") and is stated as a limitation.
- Each service is built, versioned and deployed as its own image (ADR 0025).
- Three JVMs need explicit memory limits on the 8 GB VM.
