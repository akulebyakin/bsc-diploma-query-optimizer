# bsc-diploma-query-optimizer

[![ci](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/workflows/ci.yml)
![Java line coverage](docs/testing/badges/coverage-java.svg)
![SPA line coverage](docs/testing/badges/coverage-web.svg)

The coverage badges show the line coverage of the last recorded full run (`docs/testing/strategy.md` section 7);
refresh them with `python3 scripts/testing/coverage-summary.py --badges docs/testing/badges` after `./mvnw verify`
and `npm run test:coverage`. CI writes fresh ones into its artifacts on every run.

Diploma project (EHU, Informatics): **Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications**.

An in-process collector (a Spring Boot starter wrapping the JDBC `DataSource`, ADR 0004) collects SQL from Spring/Hibernate applications, the platform detects inefficient queries (N+1, full scans, missing indexes), generates recommendations and verifies each one by replaying the workload on an isolated PostgreSQL copy with repeated runs and a confidence interval.

## Start here
- `CONTEXT.md` - one-page summary of the project and current state
- **[`docs/run-locally.md`](docs/run-locally.md) - how to run the platform and the web interface locally, step by step**
- `AGENTS.md` - rules for any agent or contributor
- `PLAN.md` - roadmap; GitHub Project: https://github.com/users/akulebyakin/projects/5
- **`docs/ux/` - UX Design Specification (research and personas, scenarios, navigation scheme, screens with validation and error texts, visual style and components, usability test plan, accessibility checklist); start at [`docs/ux/README.md`](docs/ux/README.md)**
- `docs/testing/` - automated tests: one command per test type, strategy, coverage per module, real defects found, criterion map ([`docs/testing/README.md`](docs/testing/README.md))
- `LOG.md` - session journal
- `docs/university/` - official university requirements (BA block, defense, EHU writing rules) and the topic application; summary in `requirements-and-deadlines.md`
- `docs/` - decisions, requirements, literature, knowledge notes, thesis, diagrams, experiments
- **`docs/frontend/` - the React single page application `qopt-web`: how to run and test it, architecture, user flows, API usage, tech stack, Lighthouse results, and where each part of the Front-end criterion is implemented; start at [`docs/frontend/README.md`](docs/frontend/README.md)**
- **`docs/adaptive-ui/` - the adaptive interface: breakpoints shared by Figma and code, layouts and navigation per device class (watch, phone, tablet, desktop, 4K, ultrawide, foldable), device detection, display settings, tests on 11 emulated devices, and where each part of the Adaptive UI criterion is in Figma and in the code; start at [`docs/adaptive-ui/README.md`](docs/adaptive-ui/README.md)**
- `docs/api/openapi.yaml` - draft JSON API contract between `qopt-web` and the platform (ADR 0011)
- **`docs/database/` - database design (data dictionary, logical schema, DDL, roles, test data, indexes, views, triggers, masking); start at [`docs/database/README.md`](docs/database/README.md)**

## Layout
```
docs/university/     university requirements, deadlines, topic application
docs/decisions/      architecture and scope decisions (ADR)
docs/ux/             UX design specification, user flows, sitemap (+ sources)
docs/requirements/   backlog, KPI and NFR, risks
docs/thesis/         thesis documents and notes
docs/diagrams/       AS-IS, TO-BE, context, sequence, mockups (+ sources)
docs/experiments/    experiment plans and results
docs/database/       database design: dictionary, schema, DDL, roles, test data, checks
qopt-protocol/       event contract between collector and platform
qopt-collector-core/ framework-neutral collector (proxy, masking, queue, sender)
qopt-spring-boot3-starter/, qopt-spring-boot4-starter/  auto-configuration for target apps
qopt-verdict/        pure statistics and verdict (ADR 0006)
qopt-replay/         snapshot database, parameter synthesis, replay and measurement (ADR 0005)
qopt-service-commons/ reference codes, event records, topic names, error codes shared by the services (ADR 0017)
qopt-migrate/        Flyway migrations and the job that applies them as app_admin (ADR 0017)
qopt-api/            JSON API service: JPA, Problem Details, springdoc checked against docs/api/openapi.yaml (B6)
qopt-worker/         analysis and replay verification, Kafka listeners and fallback sweep (ADR 0017, 0018)
qopt-platform/       Spring Boot 4 platform: ingest, analysis, verification (split into services, docs/backend/)
qopt-web/            React single page application (TypeScript, Vite), mock API from docs/api/openapi.yaml
docs/frontend/       front-end documentation, Lighthouse reports
docs/api/            draft OpenAPI contract of the JSON API
bench/petclinic/     PetClinic spike and end-to-end scripts
```

## Build and run
Requirements: JDK 25 for the build (the enforcer rejects older JDKs), Docker (integration tests and the metadata
database). Module layout and versions: ADR 0008; Java levels: ADR 0020. The libraries that run inside target
applications (`qopt-protocol`, `qopt-collector-core`, both starters, `qopt-verdict`, `qopt-replay`) are compiled for
Java 17 (class-file major version 61); the service side (`qopt-service-commons`, `qopt-migrate`, `qopt-worker`, `qopt-platform`) for
Java 25. A Java 17 library fails the build when one of its dependencies needs a newer runtime (enforcer rule
`enforceBytecodeVersion`).

```bash
./mvnw test                 # compile + unit tests
./mvnw verify               # + integration tests (*IT, Testcontainers, needs Docker), coverage gate, static analysis
python3 scripts/checks/check-class-versions.py   # after a build: class-file level of every module
# the Java 17 libraries alone on a JDK 17 (CI job libraries-jdk17); JAVA_HOME points to the JDK 17
./mvnw -Dqopt.build.jdk='[17,)' -pl qopt-protocol,qopt-collector-core,qopt-spring-boot3-starter,qopt-spring-boot4-starter,qopt-verdict,qopt-replay -am verify
scripts/docker/generate-env.sh > .env          # random secrets for the local stack (.env is git-ignored)
docker compose up -d postgres                   # only the metadata PostgreSQL, on 127.0.0.1:55433
./mvnw -pl qopt-platform -am spring-boot:run   # platform on http://localhost:8080
```
Full stack in containers (PostgreSQL, migration job, Kafka, Redis, Keycloak, `qopt-api`, `qopt-ingest`, `qopt-worker`,
`qopt-web` behind a local Traefik on http://localhost:8088): `docker compose up -d --build`; smoke test with
generated secrets: `scripts/docker/stack-smoke.sh`. Details, production file and measured memory:
[`docs/backend/deployment.md`](docs/backend/deployment.md).
Accessibility is checked in the user interface `qopt-web` (axe in Light and Dark, in `npm run verify`); results in
`docs/ux/accessibility-report.md`.

Configuration comes from environment variables; see `.env.example`. Generate `.env` (git-ignored) with
`scripts/docker/generate-env.sh > .env`, or copy `.env.example` and set every password yourself (for example
`openssl rand -hex 24`), before `docker compose up`: there are no default passwords, and
the platform and the database container refuse to start without them. Database copies (SCR-12) are registered from the
folder `QOPT_SNAPSHOT_DIR` on the platform server: copy a `pg_dump -Fc` file there, then a DBA adds it by name
(ADR 0010). CI scans the full Git history for secrets
(gitleaks, `secret-scan` job in `.github/workflows/ci.yml`).

Database accounts (`docs/database/security.md`): on an empty volume the container runs
`docs/database/sql/01_roles.sql` once as the superuser (`docker/db-init/01_roles.sh`). Flyway migrations then run as
`app_admin`, the owner of the objects; the platform connects as `qopt_app` and the services as `qopt_api`,
`qopt_ingest` and `qopt_worker`, each with only the rights its service needs (migration V14); none is a superuser or
can change structure. Keycloak gets its own database `keycloak`. A volume created before this change has no such roles; recreate it with `docker compose down -v`
(it holds only local development data).

### Web interface (qopt-web)
Requirements: Node.js 20.19 or newer. Runs without the platform: a mock API answers the draft contract with Spring
PetClinic demo data (ADR 0011). Live demo: https://qopt-demo.pages.dev. Details:
[`docs/frontend/README.md`](docs/frontend/README.md).

```bash
cd qopt-web && npm ci
npm run dev                 # http://localhost:5173, demo accounts on the sign-in page (password "demo")
npm run verify              # format, lint, types, unit tests, build, Playwright end-to-end tests
```

### Run with demo data
```bash
SPRING_PROFILES_ACTIVE=demo ./mvnw -pl qopt-platform -am spring-boot:run
```
The profile `demo` loads `docs/database/sql/20_test_data.sql` (3 projects, 5 problems, 5 recommendations, 5
verifications, 1406 statements) into an empty database after the schema migrations. The data are synthetic: names
are fictional, e-mail addresses use the reserved domain `example.org`, and every number is made up; they are not
experiment results. Sign in on http://localhost:8080/login with `QOPT_ADMIN_USER` / `QOPT_ADMIN_PASSWORD` (the seed users'
passwords are unknown). The web interface uses form sign-in, the `/api/**` endpoints HTTP Basic (ADR 0009).
Without the profile the database holds only reference data. Use a separate database or volume for the demo.

With colima, Testcontainers needs the socket location:
```bash
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

### Third-party assets of the user interface
The user interface is the React single page application `qopt-web` (ADR 0011). Its dependencies, versions and
licences are listed in [`docs/frontend/tech-stack.md`](docs/frontend/tech-stack.md); fonts and icons are served
from the application itself (no CDN). The retired server pages that stay in `qopt-platform` until the JSON API
replaces them, and their assets, are described in [`qopt-platform/README.md`](qopt-platform/README.md).

## Status
MVP implementation started 2026-11-01 (PLAN.md Phase 2a): Maven skeleton, event contract, CI. Architecture: ADR 0001-0008. The PetClinic spike is described in `bench/petclinic/README.md`.
