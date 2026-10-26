# bsc-diploma-query-optimizer

Diploma project (EHU, Informatics): **Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications**.

A Java agent collects SQL from Spring/Hibernate applications, the platform detects inefficient queries (N+1, full scans, missing indexes), generates recommendations and verifies each one by replaying the workload on an isolated PostgreSQL copy with repeated runs and a confidence interval.

## Start here
- `CONTEXT.md` - one-page summary of the project and current state
- `AGENTS.md` - rules for any agent or contributor
- `PLAN.md` - roadmap; GitHub Project: https://github.com/users/akulebyakin/projects/5
- `LOG.md` - session journal
- `docs/` - decisions, requirements, literature, thesis, diagrams, experiments

## Layout
```
docs/decisions/      architecture and scope decisions (ADR)
docs/requirements/   backlog, KPI and NFR, risks
docs/thesis/         thesis documents and notes
docs/diagrams/       AS-IS, TO-BE, context, sequence, mockups (+ sources)
docs/experiments/    experiment plans and results
src/  tests/         implementation (not started)
```

## Status
Planning stage; BA block in preparation (due 2026-10-30). Implementation has not started. Installation and reproduction instructions will be added with the first code.
