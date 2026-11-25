# ADR 0016: JPA in the API service, Spring JDBC for bulk ingest and analysis

- Status: accepted (owner, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner; architecture role
- Amends ADR 0007 ("metadata in PostgreSQL via Spring JDBC").

## Context
The university back-end criterion requires a database accessed through an ORM (Hibernate/JPA) at minimum. ADR 0007
chose Spring JDBC for everything; the platform has 12 JDBC data-access classes, all tested (94.1% line coverage,
`docs/testing/strategy.md`). The schema is owned by Flyway, documented in `docs/database/` and checked against the
documentation by `SchemaMatchesDocumentationIT`. Some rules live in the database (triggers for `updated_at`, status
transitions, status history, audit, subtype checks).

Two kinds of data access exist:
- record-at-a-time work behind the web API (projects, users, decisions, verification requests, detail views);
- bulk and set-based work: ingest batches of up to 5000 statements, and analysis queries that aggregate the workload.

## Options
| Criterion | A. JPA in the API service, JDBC in ingest and worker | B. JPA everywhere | C. JDBC everywhere (ADR 0007) |
|---|---|---|---|
| Meets the ORM criterion | Yes | Yes | No |
| Risk to working, tested code | Low: ingest and analysis unchanged | High: rewrite of bulk insert and analysis | None |
| Bulk insert performance | JDBC batch | Hibernate batching disabled with identity keys | JDBC batch |
| Set-based analysis SQL | Native SQL, readable | Native queries inside JPA, no gain | Native SQL |
| Explanation to a reviewer | "Each tool where it fits" | Uniform | Fails the criterion |

## Decision
Option A.
- `qopt-api` uses Spring Data JPA with Hibernate. `spring.jpa.hibernate.ddl-auto=validate`: Flyway owns the schema,
  Hibernate only checks it at start-up.
- `qopt-ingest` and `qopt-worker` keep Spring JDBC for batch inserts and set-based analysis.
- Mapping rules:
  - `@ManyToOne(fetch = LAZY)` on every to-one association; no `@OneToMany` collections except role codes; detail
    reads declare their fetch plan with `@EntityGraph` or `JOIN FETCH`; `spring.jpa.open-in-view=false`;
    `hibernate.default_batch_fetch_size=50` as a safety net.
  - Recommendation kinds use `@Inheritance(strategy = JOINED)` with discriminator column `kind`, which is the existing
    table structure (parent table plus one table per kind keyed by the parent ID).
  - Reference codes are Java enums stored as strings; the foreign keys to the reference tables stay; a test compares
    every enum with its table.
  - Composite foreign keys `(id, project_id)` are mapped by `id`, with `project_id` as a read-only column; the
    database still enforces the composite key.
  - Tables written by triggers (`recommendation_status_history`, `audit_log`) and the UI views are mapped
    `@Immutable`.
  - JSONB columns use Hibernate's built-in `@JdbcTypeCode(SqlTypes.JSON)`; no extra library.
- The current user for the audit triggers is set by a `JpaTransactionManager` subclass with
  `set_config('qopt.current_user_id', …, true)` at the start of each transaction.
- Every endpoint has a statement-count test (same number of statements for 1 and for 50 rows).

## Consequences
- The ORM criterion is met where it gives value; the bulk paths keep their measured behaviour.
- Two data-access styles exist; the boundary is the service, so a reader sees one style per module.
- JPA brings the N+1 risk into a thesis about N+1. It is designed out (lazy fetching, no collections, views for lists)
  and tested (statement counts); the platform checking itself with its own collector is a point for the thesis.
- Identity keys disable Hibernate insert batching; acceptable for the API's low write volume.
