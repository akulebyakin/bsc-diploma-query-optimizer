# CONTEXT (read this first)

Last updated: 2026-11-25. Keep this file to one page. Details live in `docs/`.

## Project
- **Author:** Andrei Kulebiakin, 5th year, Informatics, European Humanities University (EHU). Individual project.
- **Supervisor:** Prof. Yurii V. Mishcheriakov (Юрій Валентинович Міщеряков), Candidate of Technical Sciences, Kharkiv National University of Radio Electronics. The application gives only the Cyrillic form; confirm the English spelling.
- **Level:** Bachelor project (diploma project application; EHU rules). University requirements: `docs/university/`.
- **Title:** Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications.
- **Language of all deliverables:** English. Working chat with the owner: Russian.

## One-paragraph idea
Spring/Hibernate applications often suffer from inefficient SQL (N+1, full table scans, missing indexes). Existing tools either detect without measuring (application level) or recommend from planner cost estimates (index advisors). The platform collects executed SQL with code location through an in-process collector (Spring Boot starter wrapping the JDBC `DataSource`), detects problems, generates recommendations (index, ORM change, query rewrite, LLM-assisted) and **verifies each recommendation by replaying the workload on an isolated PostgreSQL copy** with repeated runs and a confidence interval. Only changes with a measured positive effect are recommended.

## Research question
Does a verification-based approach (replay on a DB copy with a statistical verdict) improve detection accuracy, speedup and the share of harmful recommendations compared with manual selection of the slowest queries, static recommendations and LLM recommendations without verification?

## Problems -> goals -> KPIs
| Problem | Goal | KPI (target = proposal, to be tested) |
|---|---|---|
| PR1 SQL cannot be traced quickly to Java code | BG1 | KPI4 time to locate code: at least 50% shorter than manual |
| PR2 N+1 invisible in review and on small data | BG2 | KPI1 detection recall >= 0.90, precision >= 0.80, F1 above B1 |
| PR3 recommendations are not checked on real execution | BG3 | KPI2 median speedup >= 2x; KPI3 harmful share <= 5% |
| PR4 effect measured ad hoc, no repeated runs | BG4 | KPI2, KPI3 |

## Stack and scope (decided)
Target apps: Java 17+, Spring Boot 3.x or 4.x, Hibernate 6 or 7, PostgreSQL. Platform: Java 25 (step B2), Spring Boot 4, PostgreSQL metadata DB, Docker Compose. Collector = data source proxy with a framework-neutral core and one starter per Boot line (ADR 0004, ADR 0008). Replay = focused trace replay, SELECT-only in the MVP, snapshot restored into a fresh container per job (ADR 0005). Verdict = Welch interval on log times, ratio of geometric means, neutral margin [0.95, 1.05] (ADR 0006). Platform (rebuilt for the back-end criterion, `docs/backend/`): three Spring Boot 4 services on Java 25 (`qopt-api` with JPA, `qopt-ingest`, `qopt-worker`) and a Flyway migration job on one PostgreSQL database with a role per service (the single application `qopt-platform` and its role `qopt_app` were removed in step B11), Kafka events, Keycloak sign-in through a backend for frontend, Redis, Prometheus/Grafana/Loki, deployed by CI to a Hetzner VM with Coolify (ADR 0016-0025; amends ADR 0007, supersedes ADR 0009). Libraries (protocol, collector, starters, verdict, replay) stay on Java 17. User interface = React single page application `qopt-web` against `docs/api/openapi.yaml`; `qopt-api` implements all 27 operations with no difference to the contract, the SPA moves from the mock API to it in step B12 (ADR 0011, 0021). Out of scope: other languages/DBs, cross-service tracing, locking problems, automatic application of changes. See `docs/decisions/`.

## Baselines
B1 manual top-10 by total time; B2 static recommendations (ORM rules, planner-cost index advice); B3 LLM recommendations without verification; P proposed approach (same candidate generators + verification gate).

## Deadlines
| Date | What |
|---|---|
| 2026-10-30 (inclusive) | BA block (Introduction, Ch.1, Ch.2) as one DOCX `BA_Kulebiakin_Andrei.docx`, 15-20 pages, English, to Katsiaryna.Shylina@esdc.lt and Elena.Nekrash@esdc.lt. E-mail subject: `Diplom [BA] Kulebiakin Andrei` |
| 2026-11-09..17 | Online defense (date from the supervisor's message, not in the documents): English talk 5-7 min, 8 slides + title slide |
| not set | Implementation, experiments, final thesis (theoretical part 20-30 sheets, upload to talpykla.elaba.lt with signed declaration) |

## Current stage
BA block: a filled example exists (Google Doc, see `docs/thesis/README.md`); the student must replace yellow placeholders with own data (interviews, survey, tool trial). Next: slides and talk, interview guide. MVP (vertical slice on Spring PetClinic, PLAN.md Phase 2a): ADR 0004-0008, PetClinic spike (`bench/petclinic/README.md`) and Maven skeleton done; implementation runs in parallel tracks (PLAN.md) while the owner prepares the defense.

## Where things are
- Rules for any agent: `AGENTS.md`
- Plan and tasks: `PLAN.md` and the GitHub Project (https://github.com/users/akulebyakin/projects/5)
- Session journal: `LOG.md`
- Decisions (ADR): `docs/decisions/`
- Requirements, backlog, NFR, risks: `docs/requirements/`
- Sources and their verification status: `docs/literature.md`
- Thesis text: `docs/thesis/`
- Diagrams and mockups: `docs/diagrams/`
- Platform database (design, data dictionary, roles, reference DDL): `docs/database/`
- Front-end (`qopt-web`, criterion map, Lighthouse): `docs/frontend/`; API contract (draft): `docs/api/openapi.yaml`
- Back-end architecture, criterion map and implementation plan: `docs/backend/`
