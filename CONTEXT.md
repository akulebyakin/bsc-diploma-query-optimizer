# CONTEXT (read this first)

Last updated: 2026-12-21. One page; details live in `docs/`.

## Project
| | |
|---|---|
| Author | Andrei Kulebiakin, 5th year, Informatics, European Humanities University (EHU); individual bachelor project |
| Supervisor | Prof. Yurii V. Mishcheriakov (Юрій Валентинович Міщеряков), Cand. Tech. Sc., Kharkiv National University of Radio Electronics (confirm the English spelling) |
| Title | Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications |
| Language | deliverables English; chat with the owner Russian |
| Rules and deadlines | `docs/university/` |

## Idea
Spring/Hibernate applications often run inefficient SQL (N+1, full scans, missing indexes). Existing tools detect
without measuring, or recommend from planner estimates. This platform collects executed SQL with its code location,
detects problems, suggests fixes and **verifies each fix by replaying the workload on an isolated PostgreSQL copy**
(repeated runs, confidence interval). Only fixes with a measured effect are recommended.

**Research question:** does replay verification with a statistical verdict improve detection accuracy, speedup and
the share of harmful recommendations compared with the baselines?

| Baseline | Meaning |
|---|---|
| B1 | manual top-10 queries by total time |
| B2 | static recommendations (ORM rules, planner-cost index advice) |
| B3 | LLM recommendations without verification |
| P | proposed: same generators + verification gate |

| Problem | KPI (target = proposal until measured) |
|---|---|
| PR1 SQL not traceable to Java code | KPI4 time to locate code ≥ 50 % shorter than manual |
| PR2 N+1 invisible in review | KPI1 recall ≥ 0.90, precision ≥ 0.80, F1 above B1 |
| PR3 recommendations not checked on real execution | KPI2 median speedup ≥ 2x; KPI3 harmful share ≤ 5 % |
| PR4 effect measured ad hoc | KPI2, KPI3 |

## Stack (decided, see `docs/decisions/`)
| Layer | Choice |
|---|---|
| Target apps | Java 17+, Spring Boot 3/4, Hibernate 6/7, PostgreSQL |
| Collector | `DataSource` proxy, framework-neutral core + one starter per Boot line (ADR 0004, 0008) |
| Replay | focused trace replay, SELECT only, snapshot restored into a fresh container per job (ADR 0005) |
| Verdict | Welch interval on log times, ratio of geometric means, neutral band [0.95, 1.05] (ADR 0006) |
| Platform | `qopt-api`, `qopt-ingest`, `qopt-worker` (Spring Boot 4, Java 25), Flyway job, one PostgreSQL with a role per service, Kafka, Redis, Keycloak BFF, Prometheus/Grafana/Loki (ADR 0016-0025) |
| UI | React SPA `qopt-web` against `docs/api/openapi.yaml` (ADR 0011, 0021) |
| Deployment | CI → Hetzner VM with Coolify, https://qopt.kulebiakin.com |
| Out of scope | other languages and databases, cross-service tracing, locking, applying a change without a person (pull requests: ADR 0092) |

## Current stage
Platform built and deployed; criterion materials delivered. Now: experiments 1-3, usability sessions and the final
thesis text (`PLAN.md`).

## Where things are
| What | Where |
|---|---|
| Agent rules | `AGENTS.md` |
| Plan, journal | `PLAN.md`, `LOG.md` |
| Decisions | `docs/decisions/` |
| Requirements, backlog, NFR, risks | `docs/requirements/` |
| Sources | `docs/literature.md` |
| Thesis | `docs/thesis/` |
| Everything else by criterion | root `README.md` |
