# Future work (outside the current scope)

| Idea | Why not now | Where it connects |
|---|---|---|
| Composite and covering index recommendations | MVP recommends single-column indexes; search space and verification cost grow | sql-optimization.md, US3.1 |
| Recommend dropping unused indexes | Needs usage statistics over time and write workload replay | US4.4 |
| Recommend replacing ORM access with JdbcTemplate / jOOQ | Different class of change, not an ORM-level fix | orm-vs-sql.md, ADR 0003 |
| Bytecode instrumentation collector | Rejected for the thesis (ADR 0004) | ADR 0004 |
| Support Spring Boot 4 / Hibernate 7 | MVP targets 3.x (ADR 0004) | ADR 0004 |
| HTTP-level replay against the patched application | Higher fidelity, much higher effort (ADR 0005 option C) | ADR 0005 |
| Replay of write statements | MVP replays SELECT only | ADR 0005, US4.4 |
| Cross-service distributed tracing | Different problem class | ADR 0003 |
| Pre-screen index candidates with hypothetical indexes (HypoPG) before replay | Extra extension in the snapshot container; planner-cost filter can discard useful indexes; idea UNVERIFIED | sql-optimization.md, ADR 0005 |
