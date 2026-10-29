# bsc-diploma-query-optimizer

Diploma project (EHU, Informatics): **Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications**.

An in-process collector (a Spring Boot starter wrapping the JDBC `DataSource`, ADR 0004) collects SQL from Spring/Hibernate applications, the platform detects inefficient queries (N+1, full scans, missing indexes), generates recommendations and verifies each one by replaying the workload on an isolated PostgreSQL copy with repeated runs and a confidence interval.

## Start here
- `CONTEXT.md` - one-page summary of the project and current state
- `AGENTS.md` - rules for any agent or contributor
- `PLAN.md` - roadmap; GitHub Project: https://github.com/users/akulebyakin/projects/5
- `LOG.md` - session journal
- `docs/university/` - official university requirements (BA block, defense, EHU writing rules) and the topic application; summary in `requirements-and-deadlines.md`
- `docs/` - decisions, requirements, literature, knowledge notes, thesis, diagrams, experiments

## Layout
```
docs/university/     university requirements, deadlines, topic application
docs/decisions/      architecture and scope decisions (ADR)
docs/requirements/   backlog, KPI and NFR, risks
docs/thesis/         thesis documents and notes
docs/diagrams/       AS-IS, TO-BE, context, sequence, mockups (+ sources)
docs/experiments/    experiment plans and results
src/  tests/         implementation (not started)
```

## Status
Planning stage; BA block in preparation (due 2026-10-30). Architecture decided (ADR 0001-0007); implementation starts after 2026-10-30. A spike on Spring PetClinic is described in `bench/petclinic/README.md`. Installation and reproduction instructions will be added with the first code.
