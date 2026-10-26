# ADR 0001: Topic and research question

- Status: accepted
- Date: 2026-10-26
- Deciders: owner

## Context
Topic chosen in the diploma application (15 Sep 2026): a web platform that detects inefficient database queries in Java (Spring/Hibernate, PostgreSQL) applications and verifies recommendations empirically.

## Decision
Thesis contribution = the **verification gate**: a recommendation (index, ORM change, query rewrite, LLM suggestion) is accepted only if replaying the workload on an isolated database copy shows a statistically significant positive effect. The platform is the vehicle for this experiment, not the contribution on its own.

Research question: does the verification-based approach improve detection accuracy, speedup and the share of harmful recommendations compared with B1 (manual top-10 by total time), B2 (static recommendations) and B3 (LLM recommendations without verification)?

## Consequences
- Experiments and metrics (KPI1-KPI3) are mandatory, not optional.
- Novelty is only "potential": in the sources reviewed, replay verification is described for Oracle, not for Spring/PostgreSQL. Needs a wider literature search before any novelty claim.
- A good application is not enough for a thesis: the evaluation is the core.
