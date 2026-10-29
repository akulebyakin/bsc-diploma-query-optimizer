# SQL optimization techniques

### Sequential scan is not always a defect
- Claim: a `Seq Scan` is the right plan for small tables or low selectivity. In the PetClinic spike, an empty search (`LIKE '%'`) stays a sequential scan with and without the index. Rule "remove every Seq Scan" is therefore unsafe; this is a reason for verification by replay.
- Status: verified (own observation, single `EXPLAIN` checks, see `bench/petclinic/README.md`; not a KPI result)
- Source: own spike, 2026-10-28
- Use in thesis: motivation for the verification gate (Chapter 1, 2.4); limitation of B2 (static recommendations)

### Prefix LIKE and the default btree
- Claim: under a non-C collation (`en_US.utf8`) a default btree index cannot serve `LIKE 'prefix%'`; an index with `text_pattern_ops` can.
- Status: verified for the pinned spike setup (own observation); general rule UNVERIFIED against the PostgreSQL index documentation
- Source: own spike, 2026-10-28
- Use in thesis: recommender rule for US3.1 (`text_pattern_ops` for prefix LIKE)

### Composite indexes
- Claim: for `WHERE A = x AND B = y` a composite index `(A, B)` can replace two single-column indexes; column order matters (typically equality columns first).
- Status: UNVERIFIED
- Source: to be added (PostgreSQL docs, multicolumn indexes)
- Use in thesis: future work. The MVP recommends single-column indexes (and `text_pattern_ops` for prefix search)

### Covering indexes (INCLUDE) and index-only scans
- Claim: `INCLUDE` columns let the database answer a query from the index alone (`Index Only Scan`); this depends on the visibility map being up to date.
- Status: UNVERIFIED
- Source: to be added
- Use in thesis: future work

### Index write overhead and unused indexes
- Claim: every index slows `INSERT`/`UPDATE`/`DELETE` and takes disk space; indexes that are never used can be found from index usage statistics (`pg_stat_user_indexes`, scan counter).
- Status: UNVERIFIED (the write-overhead claim is made for the same reason in P5 of the BA text citing [10], [13]; check what these pages actually say)
- Source: [10], [13] (check), PostgreSQL docs
- Use in thesis: pain point P5; US4.4 (Should) measures write overhead; "recommend dropping unused indexes" is future work

### Hypothetical indexes as a cheap pre-screen
- Claim: the HypoPG extension creates hypothetical indexes that the planner considers in plain `EXPLAIN` (without `ANALYZE`) without building them; a candidate index the planner would not use could be dropped before the full replay verification, which saves replay time.
- Status: UNVERIFIED (idea; HypoPG behaviour not checked, and a planner-cost filter can discard an index that would help, which is the weakness the verification gate addresses)
- Source: to be added (see `learning-resources.md`, P2: J. Rouhaud's article and the HypoPG repository)
- Use in thesis: future work or an optional pre-filter before ADR 0005 replay; if used, measure how many verified improvements the filter would have discarded
