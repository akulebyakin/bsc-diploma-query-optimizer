# Literature and sources

Status: `opened` = primary page opened on 2026-10-26 and facts taken from it; `not opened` = cited by well-known data, must be checked; `UNVERIFIED` fields need completion before submission. Citation style: IEEE (confirm with supervisor). Numbers follow the order of first citation in the BA document.

| # | Source | Type | Status | Missing / to check | Used for |
|---|---|---|---|---|---|
| 1 | T.-H. Chen et al., Detecting performance anti-patterns for applications developed using ORM, ICSE 2014 | paper | opened | pages, DOI | Anti-patterns; up to 98% / 35% average response time gain |
| 2 | T.-H. Chen et al., Finding and evaluating the performance impact of redundant data access ... ORM frameworks, IEEE TSE | paper | opened | volume, issue, pages, year, DOI | 87% transactions with redundant access; 17% average improvement |
| 3 | J. Yang et al., How not to structure your database-backed web applications, ICSE 2018, pp. 800-810, doi 10.1145/3180155.3180194 | paper | opened | - | 12 Rails apps, 9 anti-patterns, median speedup 2x (other stack) |
| 4 | Kossmann et al., An experimental evaluation of index selection algorithms, PVLDB vol. 13, 2020 | paper | opened | full authors, issue, pages | Two core challenges of index selection |
| 5 | V. Leis et al., How good are query optimizers, really?, PVLDB 9(3), 204-215, 2015 | paper | opened | - | Cardinality estimation errors |
| 6 | X. Wang et al., Evaluating LLM-driven index tuning on Microsoft SQL Server, arXiv:2603.09181, Mar. 2026 | preprint | opened | peer-review status | LLM index recommendations vary strongly |
| 7 | IIBA, BABOK Guide v3, 2015 | book | not opened | check | Elicitation techniques |
| 8 | ISO/IEC/IEEE 29148:2018 | standard | not opened | check | Requirement quality |
| 9 | PostgreSQL docs, pg_stat_statements | docs | not opened (page blocked) | open, title, access date | Statement statistics, no code context |
| 10 | A. Kane, Introducing Dexter (ankane.org); Dexter repo | blog/tool | opened (blog) | repo license | Hypothetical indexes, planner cost |
| 11 | V. Mihalcea, How to detect the Hibernate N+1 query problem during testing, 2014 | blog | opened | - | Test-time detection by statement count |
| 12 | Digma, N+1 query problem and how to detect it | vendor page | opened | pricing tiers | Trace-based N+1 detection |
| 13 | pganalyze, Index Advisor (balanced approach) | vendor blog | opened | pricing | What-if planner estimate; benchmark advised |
| 14 | A. Georges et al., Statistically rigorous Java performance evaluation, OOPSLA 2007 | paper | opened | pages, DOI | Confidence intervals; JVM benchmarks (principle transferred) |
| 15 | Z. Li et al., LLM-R2, PVLDB vol. 18 no. 1 | paper | opened | year, pages, DOI | LLM-chosen rewrite rules |
| 16 | Oracle, Real Application Testing (SQL Performance Analyzer, Database Replay) | vendor blog | opened | - | Replay-based comparison is established practice (Oracle) |
| 17 | GDPR, Regulation (EU) 2016/679 | law | not opened (blocked) | verify article numbers (6(1)(a), 6(1)(f), data minimization, protection by design) | Legal section |
| 18 | W3C, WCAG 2.1 | standard | not opened | check | NFR7 |
| 19 | J. Brooke, SUS, 1996, pp. 189-194 | book chapter | not opened | check | NFR7, KPI4 |
| 20 | Datadog, Database Monitoring recommendations | vendor blog | opened | pricing | Analog |
| 21 | Hypersistence Optimizer (V. Mihalcea) | product page | opened | trial availability | Analog ($99 to $2,999 per year) |

## Search backlog (before any novelty claim)
- Replay-based verification of index/ORM recommendations in Java/PostgreSQL (Google Scholar, arXiv, ACM DL, IEEE Xplore).
- Automated ORM anti-pattern repair with performance validation.
- Benchmarks/datasets of real ORM performance defects (instead of only injected ones).
- Statistical methodology for database benchmark comparison (noise, warm-up).

Rule: never invent citations; mark anything uncertain `UNVERIFIED`.
