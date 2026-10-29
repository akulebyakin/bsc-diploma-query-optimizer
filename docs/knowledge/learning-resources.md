# Learning resources

Found by web search on 2026-10-29. Pages and videos were not opened or watched; quality, relevance and prices are unchecked. YouTube entries are search queries, not specific videos. Mark each item `watched` / `read` / `useful` / `skip` as you go.

Priority: P1 = before the BA submission (2026-10-30), P2 = before implementation (PLAN.md Phase 2a), P3 = before experiments and thesis writing.

## P1 - Hibernate, N+1, analog (BA 1.3, Appendix B.6)
| Resource | Type | Link | Status |
|---|---|---|---|
| Hypersistence Optimizer | YouTube search | https://www.youtube.com/results?search_query=Hypersistence+Optimizer | to do |
| Hibernate N+1 | YouTube search | https://www.youtube.com/results?search_query=Hibernate+N%2B1+query+problem | to do |
| Vlad Mihalcea, Hibernate performance | YouTube search | https://www.youtube.com/results?search_query=Vlad+Mihalcea+Hibernate+performance | to do |
| N+1 query problem with JPA and Hibernate | article | https://vladmihalcea.com/n-plus-1-query-problem/ | to do |
| Hypersistence Optimizer trial version (needed for the analog trial) | product page | https://hypersistence.teachable.com/p/hypersistence-optimizer-trial | to do |

## P1 - Reading execution plans
| Resource | Type | Link | Status |
|---|---|---|---|
| PostgreSQL EXPLAIN ANALYZE | YouTube search | https://www.youtube.com/results?search_query=PostgreSQL+EXPLAIN+ANALYZE+query+plans | to do |
| pg_stat_statements | YouTube search | https://www.youtube.com/results?search_query=pg_stat_statements+tutorial | to do |
| Understanding PostgreSQL query plans aka EXPLAIN (PGConf.EU 2016) | conference talk page | https://www.postgresql.eu/events/pgconfeu2016/schedule/session/1398-understanding-postgresql-query-plans-aka-explain/ | to do |

## P2 - Indexes and SQL performance (recommender, US3.1)
| Resource | Type | Link | Status |
|---|---|---|---|
| Use The Index, Luke (M. Winand; not PostgreSQL-specific, check against the version used) | online book | https://use-the-index-luke.com/ | to do |
| Markus Winand, indexing | YouTube search | https://www.youtube.com/results?search_query=Markus+Winand+indexing | to do |
| PostgreSQL High Performance Tuning Guide | Udemy | https://www.udemy.com/course/postgresql-high-performance-tuning-guide/ | to do |
| Hands-on High Performance SQL | Udemy | https://www.udemy.com/course/hands-on-high-performance-sql/ | to do |
| How about hypothetical indexes? (J. Rouhaud, 2015; check against the PostgreSQL version used) | article | https://rjuju.github.io/postgresql/2015/07/02/how-about-hypothetical-indexes.html | to do |
| HypoPG: PostgreSQL extension for hypothetical indexes (check license and supported versions) | repository | https://github.com/HypoPG/hypopg | to do |

## P2 - Testcontainers (replay, isolated containers)
| Resource | Type | Link | Status |
|---|---|---|---|
| Testcontainers: Integration Testing with Java and Spring Boot | Udemy | https://www.udemy.com/course/testcontainers-integration-testing-java-spring-boot/ | to do |
| Reuse containers with Testcontainers for fast integration tests | article | https://rieckpil.de/reuse-containers-with-testcontainers-for-fast-integration-tests/ | to do |
| TestContainers with Spring Boot and PostgreSQL | article | https://mastertheboss.com/spring-boot/testing/testcontainers-with-springboot-and-postgresql/ | to do |
| Testcontainers Spring Boot PostgreSQL | YouTube search | https://www.youtube.com/results?search_query=Testcontainers+Spring+Boot+PostgreSQL | to do |

## P3 - Methodology and experiments
| Resource | Type | Link | Status |
|---|---|---|---|
| Statistically rigorous benchmarking, confidence intervals | YouTube search | https://www.youtube.com/results?search_query=statistically+rigorous+benchmarking+confidence+intervals+performance | to do |
| Index selection algorithms, VLDB talks | YouTube search | https://www.youtube.com/results?search_query=index+selection+algorithms+VLDB+talk | to do |
| Georges et al., OOPSLA 2007 (reference [14]) and Kossmann et al., PVLDB 2020 (reference [4]) | papers | see `docs/literature.md` | read before writing the methodology |

## Optional, paid
| Resource | Type | Link | Note |
|---|---|---|---|
| High-Performance Java Persistence | book/course | https://store.vladmihalcea.com/p/high-performance-java-persistence | deep Hibernate material; articles and the Optimizer trial are enough for the BA block |
| High-Performance Spring Persistence | course | https://store.vladmihalcea.com/p/high-performance-spring-persistence | same |

## Primary documentation to open (closes `UNVERIFIED` statuses in the knowledge notes)
- PostgreSQL documentation for the version used (18.0 in the spike): `pg_stat_statements`, `log_min_duration_statement`, `EXPLAIN`, multicolumn and covering indexes, index statistics.
- Hibernate ORM documentation (fetching, batch fetching), Spring Boot reference, Testcontainers documentation.
- datasource-proxy and Spring PetClinic repositories (check licenses).
