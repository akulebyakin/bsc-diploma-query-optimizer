# ADR 0003: Scope, baselines and evaluation design

- Status: accepted (targets are proposals until a pilot)
- Date: 2026-10-26

## Scope
In: Java 17+, Spring Boot 3.x, Hibernate 6.x (confirm), PostgreSQL; SQL collection with endpoint/class/method and masked parameters; detection of N+1, full scans, missing indexes; recommendations (index, ORM change, query rewrite, LLM assistant); replay verification in Docker; web UI, live metrics, reports, REST API (OpenAPI); Docker Compose, tests, experiments.

Out: other languages/frameworks/DBs; cross-service tracing; locking and pool problems; automatic patches or application of changes (US5.5 Won't); multi-tenant SaaS, billing, mobile; production-scale load generation.

## Baselines
- B1: manual selection of top-10 statements by total time.
- B2: static recommendations without verification (rule-based ORM patterns; planner-cost index advice, Dexter-like).
- B3: LLM-generated recommendations without verification.
- P: same candidate generators as B2/B3, plus verification gate. This isolates the effect of verification.

## Experiments
- Exp.1 (KPI1): detection vs B1 on >= 3 open-source apps with >= 30 injected defects as ground truth. Precision, recall, F1.
- Exp.2 (KPI2): speedup of accepted recommendations, >= 10 runs, 95% CI, vs B2/B3.
- Exp.3 (KPI3): share of recommended changes that degrade the workload by > 5% (CI above zero); independent replay with new runs so verification and evaluation differ; mixed read/write workload.
- Usability study (KPI4): >= 5 developers, paired task, median time, SUS >= 68.

## Consequences
External validity is limited (open-source apps, injected defects): state it in the thesis. Report failure cases and cases where P is not better.
