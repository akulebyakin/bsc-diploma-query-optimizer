# Check catalog

Status: proposal of 2026-12-16 (coding role, owner's request in the project thread); batch 1 (C03-C09) is implemented
in the same pull request, advice only (no suggestion rows yet). Decision on the mechanism:
[ADR 0050](../decisions/0050-check-catalog-and-generic-evidence.md). Defense walk-through:
[defense-scenario.md](defense-scenario.md).

Level: **Thesis and System.** The platform has two detectors (US2.1 N+1, US2.2 full scan). For the thesis this is
narrow: Exp.1 (KPI1) measures recall on injected defects, and two detectors cover two defect classes only. This
catalog lists which further checks the platform can run **with the data it already collects**, which need a small
change of the collector, and which are out of scope. Each check names its source. A check is only proposed when its
rule can be stated as a test on the data below; "looks slow" is not a check.

## 1. What a check can read

| Source | Contents | Where |
|---|---|---|
| Trace (T) | per statement: normalized SQL (no values), fingerprint, value shapes (type, null, length bucket, leading/trailing `%`), duration, code location, request id, endpoint, JDBC batch size, success | `statement_event` (`qopt-protocol` `StatementEvent`) |
| Plan (P) | `EXPLAIN (GENERIC_PLAN, FORMAT JSON)` of every SELECT fingerprint on the analysis copy | `AnalysisService.detectFullScans` |
| Catalog (C) | tables, estimated rows, columns, indexes, foreign keys of the analysis copy | `AnalysisDatabase.Session` |
| Replay (R) | measured before/after times of SELECT statements on a snapshot copy, ADR 0005/0035 | `qopt-replay`, `qopt-worker` verification |
| Mapping (M) | JPA mapping sent once after start: entities, tables, id generator, `allocationSize`, fetch, batch sizes, Open Session in View, six Hibernate settings (ADR 0057) | `mapping_report` |

Not available: bind values, rows returned per statement, transaction boundaries, connection-pool waits, which
columns the application uses. Checks that need them are marked "collector change" (section 4).

## 2. Catalog

Verif. = can a replay measure the fix? **yes** (SELECT before/after, existing gate), **neutral** (replay can only show
that reads do not get worse), **no** (detection only; the effect is a count of removed statements, not a time).

| Id | Problem type | Rule (signal) | Data | Fix offered | Verif. | Status | Sources |
|---|---|---|---|---|---|---|---|
| C01 | `N_PLUS_ONE` | one fingerprint with a placeholder repeated >= 10 times in a request after a parent statement | T, C | `@BatchSize`, `JOIN FETCH`/entity graph, SQL `IN (...)` after-variant | yes | **exists** (US2.1) | [1], [L11] |
| C02 | `FULL_SCAN` | generic plan has a Seq Scan on a table above the row threshold | P, C | `CREATE INDEX` (btree, `text_pattern_ops`) | yes | **exists** (US2.2) | [3] 5.2.2, [5] |
| C03 | `REPEATED_QUERY` | a SELECT without placeholders runs >= 2 times in one request (the repeats are identical by construction) | T | reuse the result (local variable, request-scoped or second-level cache) | no | **implemented** (batch 1) | [2] "per-transaction cache", [3] 5.1.2 |
| C04 | `CHATTY_REQUEST` | median statements per request of an endpoint >= 20 (setting) | T | triage: lists the top repeated fingerprints of the endpoint; points to C01/C03/C05 | no | **implemented** (batch 1) | [1] "one-by-one processing", [3] 5.1.3 |
| C05 | `WRITE_ONE_BY_ONE` | one INSERT/UPDATE/DELETE fingerprint >= 10 times in a request, every execution with JDBC batch size 1 | T | `hibernate.jdbc.batch_size`, `hibernate.order_inserts/updates`; bulk `UPDATE ... WHERE` for update loops | no | **implemented** (batch 1) | [4], [3] Table 7 "each.update => update_all" |
| C06 | `SEQUENCE_PER_ROW` | a `nextval(...)` SELECT >= 10 times in a request | T | pooled optimizer: `allocationSize` = sequence `INCREMENT BY` (Hibernate default 50) | no | **implemented** (batch 1) | [9], [10] |
| C07 | `PAGE_COUNT_SCAN` | a `count(...)` SELECT whose plan scans a large table sequentially, in an endpoint that also runs a paged (`LIMIT`/`FETCH`/`OFFSET`) SELECT on the same table | P, C, T | return `Slice` instead of `Page`; keyset pagination; index if the filter allows it | yes (count with/without index) | **implemented** (batch 1) | [11], [12], [3] 5.3.1 |
| C08 | `UNBOUNDED_RESULT` | a SELECT without `LIMIT`/`FETCH` whose generic plan estimates >= 1000 result rows (setting) | P | pagination, projection (DTO), `JOIN FETCH` + pagination split into two queries | yes (paged after-variant) | **implemented** (batch 1) | [1] "excessive data", [3] 5.3.1, [13] |
| C09 | `DUPLICATE_INDEX` | two indexes of one table with the same columns, operator classes, expressions and predicate | C | `DROP INDEX` of the duplicate | neutral | **implemented** (batch 1) | [6], [7] "index overuse" |
| C10 | `IDENTITY_BLOCKS_BATCHING` | C05 on an INSERT into a table whose entity has an IDENTITY id | T, M | `GenerationType.SEQUENCE` with pooled optimizer | no | **implemented** as fact `cause` of C05 (ADR 0057) | [4], [14], [17] |
| C11 | `TOP_N_SORT` | plan `Limit -> Sort -> Seq Scan` on a large table | P, C | index on the `ORDER BY` columns (Indexes and ORDER BY) | yes | batch 2 | [6] 11.4, [11] |
| C12 | `PATTERN_MATCH` | C02 where the filter is `LIKE`/`ILIKE` with a leading `%` (value shape) and no btree can help | P, T | `pg_trgm` GIN index (extension needed on the snapshot) | yes | batch 2 (today C02 records "no suggestion" with this reason) | [8], [7] "pattern matching" |
| C13 | `NON_SARGABLE_FILTER` | Seq Scan filter applies a function or cast to the column (`lower(col)`, `(col)::text`) | P, C | expression index, or fix the Java type that causes the cast | yes | batch 2 | [6] 11.7 |
| C14 | `CARTESIAN_FETCH` | one SELECT joins >= 2 child tables of the same parent (one-to-many by foreign key) | T, C, P | split into 2-3 queries (`JOIN FETCH` one collection, batch-fetch the other) | yes (QUERY_REWRITE) | batch 2 | [13], [1] "excessive data" |
| C15 | `IN_MEMORY_PAGINATION` | endpoint with a `count(...)` on an entity's table and a SELECT joining it with a mapped collection without `LIMIT` (Hibernate HHH90003004) | T, M | two-query pagination (ids page, then fetch); `fail_on_pagination_over_collection_fetch=true` | yes | **implemented** (ADR 0057), advice only | [13], [19] |
| C16 | `ROWS_NOT_USED` | rows read per statement much larger than rows on the page | needs row count | projection, pagination | yes | collector change | [2] "select all", [1] |
| C17 | `OPEN_SESSION_IN_VIEW` | `OpenEntityManagerInViewInterceptor` registered (Spring Boot default) and the app reads data | M, T | `spring.jpa.open-in-view=false`, fetch in the service | no | **implemented** (ADR 0057) | [15], [18] |
| A01 | `EAGER_FETCH` | an EAGER association (explicit, or the JPA default of `@ManyToOne`/`@OneToOne`) whose table the trace reads | M, T | `FetchType.LAZY`, then `JOIN FETCH`/`@EntityGraph`/`@BatchSize` where needed | no | **implemented** (ADR 0057) | [16], [17] |
| C18 | `TRANSACTION_PER_STATEMENT` | many short transactions in one request (autocommit) | needs transaction events | `@Transactional` around the unit of work | no | collector change | UNVERIFIED (no primary source opened yet) |

Out of scope (CONTEXT.md): locking and deadlocks, other databases, cross-service traces, automatic application of a
fix. Schema-design anti-patterns of SQLCheck ([7], e.g. "God table", "Multi-valued attribute") are not runtime checks
and are left to code review.

### Why these and not others
- C03-C06 use the trace alone, need no analysis copy, and are deterministic: their unit tests are a list of
  statements and the expected finding.
- C07-C09 reuse the plan and catalog access that C02 already has.
- C05, C06, C09, C10 are **configuration defects** (a Hibernate setting, a sequence increment, a schema script that
  runs on every start). The thesis can show that a trace-based platform finds them without reading the source code.
- C08, C14, C15 are the "one query is worse than three" direction: the fix *adds* statements. They are the strongest
  argument for the verification gate, because statement count and time point in different directions.

## 2a. How a fix is verified
Every check has a way to confirm its fix; R and S are built.

| Code | Method | Status |
|---|---|---|
| R | replay of SELECT before/after on the snapshot copy | built (ADR 0005, 0035) |
| S | restart with the fix: new mapping report, next analysis no longer finds it | built (ADR 0057) |
| T | second trace before/after: statements per request, JDBC batch size | planned |
| W | replay of writes in a rolled-back transaction on the copy (amends ADR 0032) | planned |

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

Mapping checks report a defect only when the trace shows statements it affects (unlike Hypersistence Optimizer [16],
which reports every mapping); the cost is that a defect no request reaches stays hidden.

## 3. Card of each batch-1 check

Each card: rule, thresholds (settings `qopt.analysis.*`), evidence stored, known false positives, fix text.

**C03 REPEATED_QUERY.** Rule: in one request, a SELECT fingerprint with **no** placeholder occurs `n >= 2` times.
Without placeholders the statements are textually identical, so the result can only differ if the request wrote to
the table in between; the check skips the fingerprint if an INSERT/UPDATE/DELETE on any table named in it occurs
between two repeats. Evidence: repeats per request (max, median), affected requests. A parameterised repeat below the
N+1 threshold is not reported here (values unknown); C04 lists it. False positive: a deliberate re-read after a
write by another session (rare inside one request).

**C04 CHATTY_REQUEST.** Rule: per endpoint, median statements per request `>= qopt.analysis.chatty-threshold`
(default 20). Evidence: median and max statements per request, distinct fingerprints, the five most repeated
fingerprints with their repeats per request. It is a triage problem (where to look), not a fix; its recommendation
names the other problems of the same endpoint. It catches PetClinic's `pets` N+1 (5 repeats), the known miss of C01.

**C05 WRITE_ONE_BY_ONE.** Rule: one INSERT, UPDATE or DELETE fingerprint `>= n-plus-one-threshold` times in a request
and every one of them with `batch_size = 1`. Evidence: repeats (max, median), affected requests, the table. Fix:
`spring.jpa.properties.hibernate.jdbc.batch_size=30`, `hibernate.order_inserts=true`, `hibernate.order_updates=true`
[4]; for an update loop, a bulk `UPDATE ... WHERE`. If the INSERT omits the key column of an identity table, batching
cannot work at all (C10, batch 2). Not verifiable by the replay (SELECT only, ADR 0032).

**C06 SEQUENCE_PER_ROW.** Rule: a fingerprint matching `select nextval(?)` (any spelling Hibernate emits for
PostgreSQL) `>= n-plus-one-threshold` times in a request. Evidence: sequence calls per request. Fix: pooled
optimizer with `allocationSize` equal to the sequence `INCREMENT BY` [9], [10].

**C07 PAGE_COUNT_SCAN.** Rule: a SELECT whose projection is `count(...)`, whose generic plan has a Seq Scan on a
table above `full-scan-row-threshold`, and whose endpoint also runs a SELECT with `LIMIT`, `FETCH FIRST` or `OFFSET`
on the same table. Evidence: table, estimated rows, the paged statement. Fix: `Slice` (no count query) [12], keyset
pagination [12], or an index when the filter allows one (C02). C02 may report the same count statement as a full
scan; both findings are kept, because they propose different fixes (an index for the filter, no count query at all).

**C08 UNBOUNDED_RESULT.** Rule: a SELECT without `LIMIT`/`FETCH` whose generic plan root estimates
`>= qopt.analysis.large-result-rows` (default 1000) rows. Generic plans estimate without the parameter values, so the
evidence says "estimated". Fix: pagination or projection; if the statement joins a child collection, see C15.

**C09 DUPLICATE_INDEX.** Rule: two valid indexes of one table with equal `indkey`, `indclass`, `indcollation`,
`indexprs`, `indpred` (and the non-unique one is the duplicate when one of them is unique). Evidence: table, both
index names and definitions. The problem is attached to the most expensive observed statement that writes the table,
else to the most expensive statement that reads it (a problem needs a fingerprint, V8). Fix: `DROP INDEX` of the
duplicate. Verification can only show "neutral" for reads; the gain is on writes and storage, stated as such.

## 4. Checks that need a collector change
`StatementEvent` (protocol version) would gain: rows read per SELECT (`ResultSet` row count, counted by the proxy),
a transaction id, and a "view phase" flag set by the request filter after the handler returned. This is a protocol
change (ADR 0004, ADR 0029) and is not part of batch 1 or 2. C17 no longer needs the view flag: the mapping report
(ADR 0057) tells whether Open Session in View is on.

## 5. How a check is added (checklist)
1. **Card** in this file: rule, thresholds, evidence, false positives, fix, verifiability, at least one source opened
   and listed in `docs/literature.md` (status `opened`), or the card says `UNVERIFIED`.
2. **Code** in `qopt-worker/src/main/java/io/github/akulebyakin/qopt/worker/analysis/checks/`: a class implementing
   one of `RequestCheck` (trace of one request), `PlanCheck` (generic plan of one SELECT fingerprint),
   `CatalogCheck` (index catalog of the analysis copy) or `MappingCheck` (JPA mapping report, ADR 0057), returning `CheckFinding`s (ADR 0050), registered in `Checks`.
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
6. **Labels and prompt**: the type's label in `qopt-web/src/entities/problem/model/labels.ts` (the filter lists every
   label), one line in the "Problem types" section of
   `qopt-api/src/main/resources/assistant/system-prompt.md`, quoted verbatim in `docs/ai-assistant/03-prompts.md`.

## 6. The AI assistant and the checks
- The detectors are rules, not the model. The assistant never decides that a problem exists (ADR 0027).
- For any problem type the assistant gets the card text of its check (rule, fix, source) and the stored facts through
  `get_problem`, so a new check needs no new tool, only its card line in the prompt library. The SPA asks the prepared
  question `EXPLAIN_CHECK` for every type except N+1 and full scan, which keep their own templates.
- For the "rewrite" checks (C07, C08, C14, C15) the assistant may propose a candidate SQL or ORM change; it becomes a
  suggestion only through the existing path of ADR 0027, and a verification decides.
- It explains why a configuration defect (C05, C06, C09) is not measured by the replay, using the card's
  "Verif." column, instead of inventing a speedup.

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

Blogs and vendor pages ([10], [12]-[17]) support the engineering claims only; the thesis cites [1]-[3], [7] for the
classification and the PostgreSQL and Hibernate documentation for the mechanisms.
