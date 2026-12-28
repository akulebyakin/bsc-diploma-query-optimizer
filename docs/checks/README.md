# Check catalog

Level: **Thesis and System.** Mechanism: [ADR 0050](../decisions/0050-check-catalog-and-generic-evidence.md);
defense walk-through: [defense-scenario.md](defense-scenario.md). Batch 1 (C03-C09) is implemented, advice only.

Two detectors (US2.1 N+1, US2.2 full scan) cover two defect classes; this catalogue lists further checks the platform
can run **on data it already collects**, those needing a collector change, and what is out of scope. A check is
proposed only when its rule is a test on the data below and it names a source.

## 1. What a check can read

| Source | Contents | Where |
|---|---|---|
| Trace (T) | per statement: normalized SQL (no values), fingerprint, value shapes (type, null, length bucket, leading/trailing `%`), duration, code location, request id, endpoint, transaction within the request, JDBC batch size, success | `statement_event` (`qopt-protocol` `StatementEvent`) |
| Plan (P) | generic plan of every SELECT fingerprint on the analysis copy: `EXPLAIN (GENERIC_PLAN)`, for PostgreSQL 12 to 15 a prepared statement (ADR 0105) | `AnalysisService.detectFullScans` |
| Catalog (C) | tables, estimated rows, columns, indexes, foreign keys of the analysis copy | `AnalysisDatabase.Session` |
| Replay (R) | measured before/after times of SELECT statements on a snapshot copy, ADR 0005/0035 | `qopt-replay`, `qopt-worker` verification |
| Mapping (M) | JPA mapping sent once after start: entities, tables, id generator, `allocationSize`, fetch, `mappedBy`, key column, batch sizes, Open Session in View, six Hibernate settings (ADR 0064) | `mapping_report` |
| Connection and rows (H) | time a request keeps a connection and the part of it in SQL; rows read, and for jobs and activities how many of them the previous run read too (ADR 0087) | `request_event`, `statement_event` |

Not available: bind values, values of rows, pool waits, columns used, calls to other services
("collector change", section 4).

## 2. Catalog

Verif. = can a replay measure the fix? **yes** (SELECT before/after, existing gate), **neutral** (replay can only show
that reads do not get worse), **no** (detection only; the effect is a count of removed statements, not a time).

| Id | Problem type | Rule (signal) | Data | Fix offered | Verif. | Status | Sources |
|---|---|---|---|---|---|---|---|
| C01 | `N_PLUS_ONE` | one fingerprint with a placeholder repeated >= 10 times in a request after a parent statement | T, C | `@BatchSize`, `JOIN FETCH`/entity graph, SQL `IN (...)` after-variant; no `@BatchSize` for a one-to-one without the key; for separate transactions one query before the loop (ADR 0105) | yes | **exists** (US2.1) | [1], [L11] |
| C02 | `FULL_SCAN` | generic plan has a Seq Scan on a table above the row threshold; the index comes from the filter, else from the join condition (ADR 0085) | P, C | `CREATE INDEX` (btree, `text_pattern_ops`) | yes | **exists** (US2.2) | [3] 5.2.2, [5] |
| C03 | `REPEATED_QUERY` | a SELECT without placeholders runs >= 2 times in one request (the repeats are identical by construction) | T | reuse the result (local variable, request-scoped or second-level cache) | no | **implemented** (batch 1) | [2] "per-transaction cache", [3] 5.1.2 |
| C04 | `CHATTY_REQUEST` | median statements per request of an endpoint >= 20 (setting) | T | triage: lists the top repeated fingerprints of the endpoint; points to C01/C03/C05 | no | **implemented** (batch 1) | [1] "one-by-one processing", [3] 5.1.3 |
| C05 | `WRITE_ONE_BY_ONE` | one INSERT/UPDATE/DELETE fingerprint >= 10 times in a request, every execution with JDBC batch size 1 | T | `hibernate.jdbc.batch_size`, `hibernate.order_inserts/updates`; bulk `UPDATE ... WHERE` for update loops; batch size only for entities (ADR 0105) | yes for INSERT (W) | **implemented** (batch 1, W: ADR 0066) | [4], [3] Table 7 "each.update => update_all" |
| C06 | `SEQUENCE_PER_ROW` | a `nextval(...)` SELECT >= 10 times in a request | T | pooled optimizer: `allocationSize` = sequence `INCREMENT BY` (Hibernate default 50) | no | **implemented** (batch 1) | [9], [10] |
| C07 | `PAGE_COUNT_SCAN` | a `count(...)` SELECT whose plan scans a large table sequentially, in an endpoint that also runs a paged (`LIMIT`/`FETCH`/`OFFSET`) SELECT on the same table | P, C, T | return `Slice` instead of `Page`; keyset pagination; index if the filter allows it | yes (count with/without index) | **implemented** (batch 1) | [11], [12], [3] 5.3.1 |
| C08 | `UNBOUNDED_RESULT` | a SELECT without `LIMIT`/`FETCH` that returned >= 1000 rows (setting); the plan estimate when the rows were not counted, unless the whole filter depends on a constant (`? = ?`) | P | pagination, projection (DTO), `JOIN FETCH` + pagination split into two queries | yes (paged after-variant) | **implemented** (batch 1) | [1] "excessive data", [3] 5.3.1, [13] |
| C09 | `DUPLICATE_INDEX` | two indexes of one table with the same columns, operator classes, expressions and predicate | C | `DROP INDEX` of the duplicate | neutral | **implemented** (batch 1) | [6], [7] "index overuse" |
| C10 | `IDENTITY_BLOCKS_BATCHING` | C05 on an INSERT into a table whose entity has an IDENTITY id | T, M | `GenerationType.SEQUENCE` with pooled optimizer | no | **implemented** as fact `cause` of C05 (ADR 0064) | [4], [14], [17] |
| C11 | `TOP_N_SORT` | plan `Limit -> Sort -> Seq Scan` on a large table | P, C | index on the `ORDER BY` columns (Indexes and ORDER BY) | yes | batch 2 | [6] 11.4, [11] |
| C12 | `PATTERN_MATCH` | C02 where the filter is `LIKE`/`ILIKE` with a leading `%` (value shape) and no btree can help | P, T | `pg_trgm` GIN index (extension needed on the snapshot) | yes | batch 2 (today C02 records "no suggestion" with this reason) | [8], [7] "pattern matching" |
| C13 | `NON_SARGABLE_FILTER` | Seq Scan filter applies a function or cast to the column (`lower(col)`, `(col)::text`) | P, C | expression index, or fix the Java type that causes the cast | yes | batch 2 (today C02 records "no suggestion" and names the cast) | [6] 11.7 |
| C14 | `CARTESIAN_FETCH` | one SELECT joins >= 2 child tables of the same parent (one-to-many by foreign key) | T, C, P | split into 2-3 queries (`JOIN FETCH` one collection, batch-fetch the other) | yes (QUERY_REWRITE) | batch 2 | [13], [1] "excessive data" |
| C15 | `IN_MEMORY_PAGINATION` | endpoint with a `count(...)` on an entity's table and a SELECT with the same table and filter, joined with a mapped collection, without `LIMIT` and not for a list of ids (Hibernate HHH90003004) | T, M | two-query pagination (ids page, then fetch); `fail_on_pagination_over_collection_fetch=true` | yes | **implemented** (ADR 0064), advice only | [13], [19] |
| C16 | `ROWS_NOT_USED` | rows read per statement much larger than rows on the page | needs row count | projection, pagination | yes | collector change | [2] "select all", [1] |
| C17 | `OPEN_SESSION_IN_VIEW` | `OpenEntityManagerInViewInterceptor` registered (Spring Boot default) and the app reads data | M, T | `spring.jpa.open-in-view=false`, fetch in the service | no | **implemented** (ADR 0064) | [15], [18] |
| A01 | `EAGER_FETCH` | an EAGER association (explicit, or the JPA default of `@ManyToOne`/`@OneToOne`) that caused extra queries in the trace: a read right after the owner, from the same place in the code (ADR 0085), by the key of the association (ADR 0105) | M, T | `FetchType.LAZY`, then `JOIN FETCH`/`@EntityGraph`/`@BatchSize` where needed; for a one-to-one without the key, where LAZY has no effect, a fetch in the query, bytecode enhancement or the key on the other side | no | **implemented** (ADR 0064) | [16], [17] |
| C18 | `TRANSACTION_PER_STATEMENT` | many short transactions in one request (autocommit) | needs transaction events | `@Transactional` around the unit of work | no | collector change | UNVERIFIED (no primary source opened yet) |
| C19 | `HELD_CONNECTION` | a request or run keeps a connection >= 1 s (setting) with less than 20 % of it in SQL, in >= 3 requests | H, T | move the call out of the transaction | no | **implemented** (ADR 0087) | [20] |
| C20 | `ROWS_READ_AGAIN` | a job or activity reads >= 100 rows (setting), >= 90 % of them read by its previous run, and writes nothing, in >= 3 runs and at least half of them | H, T | exclude or postpone rows that keep failing; cache reference data | no | **implemented** (ADR 0087) | [21] |
| C21 | `FK_WITHOUT_INDEX` | no usable index starts with the columns of a foreign key, and a statement looks up rows by them or deletes parent rows | C, T | `CREATE INDEX` | no; the full scan with the same index: yes | **implemented** (ADR 0098) | [22] |

Out of scope (CONTEXT.md): locking and deadlocks, other databases, cross-service traces, applying a fix without a
person. Schema-design anti-patterns of SQLCheck ([7], e.g. "God table", "Multi-valued attribute") are not runtime checks
and are left to code review.

### Why these and not others
| Group | Reason |
|---|---|
| C03-C06 | trace only, no analysis copy, deterministic: a unit test is a list of statements and the expected finding |
| C07-C09 | reuse the plan and catalogue access of C02 |
| C05, C06, C09, C10 | **configuration defects** (Hibernate setting, sequence increment, schema script on every start) found without reading source code |
| C21 | reads the schema only, so it works on an empty copy, where C02 is silent |
| C08, C14, C15 | the fix *adds* statements ("one query is worse than three"): statement count and time disagree, the strongest case for the verification gate |

## 2a. How a fix is verified
Every check has a way to confirm its fix; R, S, T and W (INSERTs) are built.

| Code | Method | Status |
|---|---|---|
| R | replay of SELECT before/after on the snapshot copy | built (ADR 0005, 0035) |
| S | restart with the fix: new mapping report, next analysis no longer finds it | built (ADR 0064) |
| T | trace before/after: executions and statements per request, largest JDBC batch | built (ADR 0065) |
| W | replay of writes in a rolled-back transaction on the copy (amends ADR 0032) | built for single-row INSERTs (ADR 0066) |

| Check | Method | What is measured |
|---|---|---|
| C01, C02, C07, C08, C11-C15 | R | time |
| C03, C04 | T | repeats, statements per request |
| C05, C10 | T, W, S | batch size > 1; N single INSERTs vs one batch |
| C06 | T, W, S | `nextval` calls |
| C09 | W | write time, index size |
| C16 | R | after the collector change |
| C17, A01 | S, T | finding gone; statements on the table |
| C18 | W, T | N commits vs one |
| C19 | T | held time before/after in the fix plan (ADR 0098) |
| C20 | T | finding gone |
| C21 | S | finding gone; time through C02 (R) |

Mapping checks report a defect only when the trace shows statements it affects (unlike Hypersistence Optimizer [16],
which reports every mapping); the cost is that a defect no request reaches stays hidden.

## 3. Card of each batch-1 check

Thresholds are settings `qopt.analysis.*`.

| Check | Rule details | Evidence | False positives, notes | Fix |
|---|---|---|---|---|
| C03 REPEATED_QUERY | SELECT fingerprint with **no** placeholder ≥ 2 times in a request (textually identical); skipped if a write to a table it names happens between repeats | repeats per request (max, median), affected requests | deliberate re-read after another session's write (rare); parameterised repeats below the N+1 threshold go to C04 | reuse the result |
| C04 CHATTY_REQUEST | per endpoint, median statements per request ≥ `chatty-threshold` (20) | median, max, distinct fingerprints, top 5 repeated | triage, not a fix; names the endpoint's other problems; catches PetClinic's `pets` N+1 (5 repeats) that C01 misses | see C01/C03/C05 |
| C05 WRITE_ONE_BY_ONE | one INSERT/UPDATE/DELETE fingerprint ≥ `n-plus-one-threshold` in a request, every one with batch size 1 | repeats, affected requests, table | INSERT without the key of an identity table cannot batch at all (C10); not verifiable by replay (ADR 0032) | entities: `session.setJdbcBatchSize(30)` for one place, else `hibernate.jdbc.batch_size=30`, `order_inserts`, `order_updates` [4]; bulk `UPDATE ... WHERE`; separate transactions: may be on purpose |
| C06 SEQUENCE_PER_ROW | `select nextval(?)` (any Hibernate spelling) ≥ `n-plus-one-threshold` in a request | sequence calls per request | - | pooled optimizer, `allocationSize` = `INCREMENT BY` [9], [10] |
| C07 PAGE_COUNT_SCAN | `count(...)` SELECT with a Seq Scan above `full-scan-row-threshold`, endpoint also runs a paged SELECT on that table | table, estimated rows, paged statement | C02 may report the same statement; both kept (different fixes) | `Slice`, keyset pagination [12], or an index (C02) |
| C08 UNBOUNDED_RESULT | SELECT without `LIMIT`/`FETCH`, most rows read ≥ `large-result-rows` (1000); without counted rows the plan root estimate (ADR 0086), not used for a constant filter (ADR 0085) | rows read, or estimate (generic plan, so "estimated") | joins a child collection → C15 | pagination, projection |
| C09 DUPLICATE_INDEX | two valid indexes with equal `indkey`, `indclass`, `indcollation`, `indexprs`, `indpred` (non-unique one is the duplicate) | table, both names and definitions | attached to the costliest statement writing the table, else reading it (a problem needs a fingerprint); replay shows only "neutral" for reads | `DROP INDEX`; when it is named after another table that lacks it, create it there (ADR 0085) |
| C19 HELD_CONNECTION | use of a connection ≥ `checks.held-connection` (1s), SQL, commit and rollback < 20 % of it, ≥ 3 requests; one problem per endpoint | time held and longest wait (median), share in SQL, affected requests, places, whether rows were locked (`FOR UPDATE`) | outside a transaction with Open Session in View on, that setting is named as the cause (ADR 0098); otherwise the reason of the wait is not recorded: a remote call, a lock in the application, heavy computing; not seen for `OTHER` work and for a connection given back on another thread | read, commit, call, write in a second transaction; with locked rows: lock and check them again |
| C20 ROWS_READ_AGAIN | `JOB` and `ACTIVITY` only; rows read per run ≥ `checks.repeated-rows` (100), ≥ 90 % read by the previous run with equal values, no write except to `shedlock` | rows per run, repeated share, runs | reference data read in every run is reported too, with the advice to cache it; streams, arrays and large objects are not compared; each instance of the application compares its own runs | status or next attempt time in `WHERE` |
| C21 FK_WITHOUT_INDEX | valid btree or hash index with the key's columns first (any order), also partial `IS NOT NULL`; statement with a filter on the columns, or a join that looks up the child rows | constraint, executions that filter, executions that delete parent rows | a small table that never grows; a key that is only joined towards its parent is not reported | `CREATE INDEX` |

**C19 in a test environment.** There the other service answers in milliseconds, so nothing reaches 1 s. Add a delay to
its test double, or lower the limit of the worker: `QOPT_ANALYSIS_CHECKS_HELD_CONNECTION=200ms` (at least 100 ms).

## 4. Checks that need a collector change
`StatementEvent` (protocol version) would gain: a "view phase" flag set by the request filter after the handler returned. This is a protocol
change (ADR 0004, ADR 0029) and is not part of batch 1 or 2. C17 no longer needs the view flag: the mapping report
(ADR 0064) tells whether Open Session in View is on.

## 5. How a check is added (checklist)
1. **Card** in this file: rule, thresholds, evidence, false positives, fix, verifiability, at least one source opened
   and listed in `docs/literature.md` (status `opened`), or the card says `UNVERIFIED`.
2. **Code** in `qopt-worker/src/main/java/io/github/akulebyakin/qopt/worker/analysis/checks/`: a class implementing
   one of `RequestCheck` (trace of one request), `PlanCheck` (generic plan of one SELECT fingerprint),
   `CatalogCheck` (index catalog of the analysis copy) or `MappingCheck` (JPA mapping report, ADR 0064), returning `CheckFinding`s (ADR 0050), registered in `Checks`.
   Thresholds go to `CheckProperties` (`qopt.analysis.checks.*`). A check that throws is logged and dropped for the
   rest of the run; the other checks and the run go on.
3. **Reference data**: the problem type code in `qopt-migrate/src/main/resources/db/migration/R__reference_data.sql`,
   `docs/database/sql/10_reference_data.sql` and `ProblemType` (`qopt-service-commons`); `ReferenceDataIT` keeps them
   equal. The OpenAPI enum `ProblemType` and its description in `docs/api/openapi.yaml`.
4. **Evidence**: no new table. A finding stores its facts as named values in `problem_fact` (ADR 0050); the last two
   facts are always `advice` (what to change) and `no_suggestion_reason`. The API returns them as `facts`, the SPA
   shows them as a list with the advice above the query, the assistant reads them through `get_problem`.
5. **Tests**: one positive and one negative unit test per rule (`RequestChecksTest`, `PlanAndCatalogChecksTest`); a
   ground-truth defect in a bench app for Exp.1 with the check id, so precision and recall can be counted per check.
6. **Catalogue**: the type's card in `qopt-service-commons/src/main/resources/qopt/problem-types.json` (name, group,
   description, example, rule with its threshold, fix, how the fix is checked). The page "Problem types" and the
   assistant read it (ADR 0084). Without it `ProblemTypeCatalogTest` fails and `qopt-api` does not start.
7. **Labels and prompt**: the type's label in `qopt-web/src/entities/problem/model/labels.ts` (the filter lists every
   label), one line in the "Problem types" section of
   `qopt-api/src/main/resources/assistant/system-prompt.md`, quoted verbatim in `docs/ai-assistant/03-prompts.md`.

## 6. The AI assistant and the checks
| Rule | |
|---|---|
| Detection | rules, not the model: the assistant never decides a problem exists (ADR 0027) |
| Context | card text of the check and stored facts via `get_problem`; a new check needs only its prompt line. The SPA asks `EXPLAIN_CHECK` for every type except N+1 and full scan |
| Rewrite checks (C07, C08, C14, C15) | may propose a candidate; it becomes a suggestion only through the ADR 0027 path, and a verification decides |
| Configuration defects (C05, C06, C09) | explains why the replay does not measure them (column "Verif."), no invented speedup |

## Sources
Numbers in brackets refer to the list below; `[L11]` is entry 11 of `docs/literature.md`. All were opened on
2026-12-16 unless noted.

1. T.-H. Chen, W. Shang, Z. M. Jiang, A. E. Hassan, M. Nasser, P. Flora, "Detecting performance anti-patterns for
   applications developed using object-relational mapping," ICSE 2014. https://ece.uwaterloo.ca/~wshang/pubs/peter_icse2014.pdf
   (anti-patterns "Excessive Data" and "One-by-One Processing"; Pet Clinic among the subjects). `docs/literature.md` #1.
2. T.-H. Chen et al., "Finding and evaluating the performance impact of redundant data access anti-patterns," IEEE
   TSE. https://ece.uwaterloo.ca/~wshang/pubs/peter_tse2016.pdf ("Update all", "Select all", "Excessive data",
   "Per-transaction cache"; volume, issue, pages not on the PDF). `docs/literature.md` #2.
3. J. Yang et al., "How not to structure your database-backed web applications: a study of performance bugs in the
   wild," ICSE 2018, doi 10.1145/3180155.3180194. https://hyperloop-rails.github.io/220-HowNotStructure.pdf
   (sections 5.1-5.3, Table 7). `docs/literature.md` #3.
4. Hibernate ORM User Guide, "Batching" (5.1). https://docs.hibernate.org/orm/5.1/userguide/html_single/chapters/batch/Batching.html
   ("Hibernate disables insert batching at the JDBC level transparently if you use an identity identifier
   generator"; `hibernate.jdbc.batch_size`, `hibernate.order_inserts`). A newer version of the page was not opened.
5. V. Leis et al., "How good are query optimizers, really?" PVLDB 9(3), 2015. `docs/literature.md` #5.
6. PostgreSQL 17 documentation, chapter 11 "Indexes" (https://www.postgresql.org/docs/17/indexes.html: "indexes
   also add overhead to the database system as a whole"), 11.4 Indexes and ORDER BY, 11.7 Indexes on Expressions,
   11.10 Operator Classes (https://www.postgresql.org/docs/17/indexes-opclass.html).
7. P. Dintyala, A. Narechania, J. Arulraj, "SQLCheck: Automated detection and diagnosis of SQL anti-patterns,"
   SIGMOD 2020, doi 10.1145/3318464.3389754. https://arxiv.org/abs/2004.10232 (Table 1: "Index Overuse",
   "Index Underuse", "Pattern Matching", "Column Wildcard Usage").
8. PostgreSQL documentation, F.35 pg_trgm. https://postgresql.org/docs/current/pgtrgm.html (trigram indexes serve
   `LIKE '%foo%'`, unlike btree).
9. Hibernate ORM 6.6 Javadoc, `SequenceStyleGenerator` (`increment_size`, default 50).
   https://docs.hibernate.org/orm/6.6/javadocs/org/hibernate/id/enhanced/SequenceStyleGenerator.html
10. V. Mihalcea, "Hibernate pooled and pooled-lo identifier generators" (blog). https://vladmihalcea.com/hibernate-hidden-gem-the-pooled-lo-optimizer
    (opened: Hibernate uses the pooled optimizer when `allocationSize` is greater than 1; the optimizers exist "to
    reduce the number of database roundtrips").
11. PostgreSQL documentation, 7.6 LIMIT and OFFSET. https://www.postgresql.org/docs/current/queries-limit.html
    ("The rows skipped by an OFFSET clause still have to be computed inside the server; therefore a large OFFSET might
    be inefficient").
12. T. Janssen, "Offset and keyset pagination with Spring Data JPA" (blog).
    https://thorben-janssen.com/offset-and-keyset-pagination-with-spring-data-jpa/ (a `Page` needs an additional count
    query, a `Slice` does not). A primary Spring Data reference page was not opened yet.
13. V. Mihalcea, "How to detect HHH000104 issues with hibernate.query.fail_on_pagination_over_collection_fetch"
    (blog). https://vladmihalcea.com/hibernate-query-fail-on-pagination-over-collection-fetch (collection fetch with
    pagination: SQL without LIMIT, pagination in memory).
14. V. Mihalcea, "PostgreSQL SERIAL or IDENTITY column and Hibernate IDENTITY generator" (blog).
    https://vladmihalcea.com/postgresql-serial-column-hibernate-identity/ (IDENTITY disables JDBC batch inserts).
15. Spring Boot issue 47547 on the default of `spring.jpa.open-in-view`. https://github.com/spring-projects/spring-boot/issues/47547
    (discussion, not documentation; a reference-manual page is still to be found).

16. V. Mihalcea, Hypersistence Optimizer User Guide. https://vladmihalcea.com/hypersistence-optimizer/docs/user-guide
    (opened 2026-12-21: mapping and configuration scanners at bootstrap, runtime scanner; event list, e.g.
    `EagerFetchingEvent`, `IdentityGeneratorEvent`, `JdbcBatchSizeEvent`, `QueryPaginationCollectionFetchingEvent`).
    A commercial product; the checks here are our own rules, not a copy of its events.
17. V. Mihalcea, "Tuning Spring Petclinic JPA and Hibernate configuration with Hypersistence Optimizer" (blog).
    https://vladmihalcea.com/spring-petclinic-hypersistence-optimizer/ (opened 2026-12-21: IDENTITY ids, EAGER
    associations, missing `hibernate.jdbc.batch_size`, pagination over a collection fetch on PetClinic).
18. Spring Boot source, `JpaBaseConfiguration` (v3.5.0). https://github.com/spring-projects/spring-boot/blob/v3.5.0/spring-boot-project/spring-boot-autoconfigure/src/main/java/org/springframework/boot/autoconfigure/orm/jpa/JpaBaseConfiguration.java
    (opened 2026-12-21: `OpenEntityManagerInViewInterceptor` registered when `spring.jpa.open-in-view` is missing or
    true, with the warning "database queries may be performed during view rendering").
19. Hibernate ORM source, `QueryLogging` (main). https://github.com/hibernate/hibernate-orm/blob/main/hibernate-core/src/main/java/org/hibernate/query/internal/QueryLogging.java
    (opened 2026-12-21: message 90003004 "firstResult/maxResults specified with collection fetch; applying in memory").
20. Baeldung, "Programmatic Transaction Management in Spring".
    https://www.baeldung.com/spring-programmatic-transaction-management (opened 2026-12-26: database work mixed with a
    slow external call keeps the borrowed connection, so the pool can run empty).
21. S. Maheshwary, "Transactional Outbox with RabbitMQ (Part 2): Handling Retries, Dead-Letter Queues, and
    Observability" (blog). https://dev.to/sagarmaheshwary/transactional-outbox-with-rabbitmq-part-2-handling-retries-dead-letter-queues-and-observability-4h19
    (opened 2026-12-26: a next attempt time in the table keeps failing rows out of the next polls).
22. PostgreSQL documentation, 5.5.5 Foreign Keys. https://www.postgresql.org/docs/current/ddl-constraints.html
    (opened 2026-12-27: "the declaration of a foreign key constraint does not automatically create an index on the
    referencing columns"; a `DELETE` of a referenced row scans the referencing table).

Blogs and vendor pages ([10], [12]-[17], [20], [21]) support the engineering claims only; the thesis cites [1]-[3], [7] for the
classification and the PostgreSQL and Hibernate documentation for the mechanisms.
