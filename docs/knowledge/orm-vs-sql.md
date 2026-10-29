# ORM versus hand-written SQL

Everything here is a candidate hypothesis. The platform's ORM recommendations stay inside the ORM (fetch join, entity graph, batch fetching; US3.2). Recommending to replace the ORM layer is outside the scope (ADR 0003).

### Replacing Hibernate for selected code paths
- Claim: bulk operations, complex analytics (window functions, many joins, JSONB), latency-critical endpoints and hidden N+1 are places where teams replace Hibernate with `JdbcTemplate` or jOOQ.
- Status: opinion (secondary text, no source)
- Source: to be found (look for measured comparisons, not blog opinions)
- Use in thesis: future work (a recommendation type "rewrite this access path in SQL"); can be verified by the same replay gate

### "Hibernate creates too many objects" / dirty checking cost
- Claim: dirty checking and object mapping cost CPU, memory and garbage collection.
- Status: opinion. Do NOT put in the thesis without a measurement or a primary source; the platform measures database time and round trips, not hydration (limitation in ADR 0005)
- Source: none
- Use in thesis: not used

### Mixing JPA and SQL in one service
- Claim: both can be used inside one Spring service and one transaction, JPA for simple CRUD and SQL for heavy reads.
- Status: UNVERIFIED (Spring documentation)
- Source: to be added
- Use in thesis: context for query rewrite recommendations (US3.3, Should)
