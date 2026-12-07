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
- **Testing evidence** (criterion "Qualitative or Quantitative Testing"): test plan with risks, traceability, test case catalogue, test design, execution report of three cycles, defect log, metrics with charts, tools (Postman/Newman), methods comparison, technical report and the criterion mapping; start at [`docs/testing/qa/README.md`](docs/testing/qa/README.md)
- `docs/cicd/` - CI/CD pipeline: workflows and jobs, environments, secrets, security scans, run evidence and criterion map ([`docs/cicd/README.md`](docs/cicd/README.md))
- `LOG.md` - session journal
- `docs/university/` - official university requirements (BA block, defense, EHU writing rules) and the topic application; summary in `requirements-and-deadlines.md`
- `docs/` - decisions, requirements, literature, knowledge notes, thesis, diagrams, experiments
- **`docs/frontend/` - the React single page application `qopt-web`: how to run and test it, architecture, user flows, API usage, tech stack, Lighthouse results, and where each part of the Front-end criterion is implemented; start at [`docs/frontend/README.md`](docs/frontend/README.md)**
- **`docs/adaptive-ui/` - the adaptive interface: breakpoints shared by Figma and code, layouts and navigation per device class (watch, phone, tablet, desktop, 4K, ultrawide, foldable), device detection, display settings, tests on 11 emulated devices, and where each part of the Adaptive UI criterion is in Figma and in the code; start at [`docs/adaptive-ui/README.md`](docs/adaptive-ui/README.md)**
- **`docs/api/` - API documentation: OpenAPI reference checked against the code and real responses, guides (getting started, tutorial, authentication, overview with diagrams), topic pages, changelog, strategy; start at [`docs/api/README.md`](docs/api/README.md), criterion map in [API documentation](#api-documentation) below**
- **`docs/ai-assistant/` - the query tuning assistant (AI assistant / chatbot criterion): a chat in the SPA that explains problems and verification results with read-only tools, off by default; description, architecture, prompts, API, limitations, guides, benchmarks, evidence and what is still missing; start at [`docs/ai-assistant/README.md`](docs/ai-assistant/README.md)**
- **`docs/realtime/` - real-time analytics: live ingest telemetry over Server-Sent Events, event path, measured latency, and where each part of the Real-time analytics criterion is implemented and how to verify it; start at [`docs/realtime/README.md`](docs/realtime/README.md)**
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
docs/ai-assistant/   query tuning assistant: design, prompts, API, limitations, evidence (ADR 0046)
qopt-protocol/       event contract between collector and platform
qopt-collector-core/ framework-neutral collector (proxy, masking, queue, sender)
qopt-spring-boot3-starter/, qopt-spring-boot4-starter/  auto-configuration for target apps
qopt-verdict/        pure statistics and verdict (ADR 0006)
qopt-replay/         snapshot database, parameter synthesis, replay and measurement (ADR 0005)
qopt-scenario/       verification scenario documents: JSON Schema, reader, headless runner (ADR 0026)
qopt-service-commons/ reference codes, event records, topic names, error codes and the statement fingerprint shared by the services (ADR 0017, 0029)
qopt-migrate/        Flyway migrations and the job that applies them as app_admin (ADR 0017)
qopt-api/            JSON API service: JPA, Problem Details, springdoc checked against docs/api/openapi.yaml (B6)
qopt-ingest/         collector endpoint, project-key check, batch insert, IngestBatchReceived event (ADR 0017)
qopt-worker/         analysis and replay verification, Kafka listeners and fallback sweep (ADR 0017, 0018)
qopt-web/            React single page application (TypeScript, Vite), mock API from docs/api/openapi.yaml
docs/frontend/       front-end documentation, Lighthouse reports
docs/api/            API documentation: openapi.yaml, guides/, reference/, examples/, changelog, site build
bench/petclinic/     PetClinic spike and end-to-end scripts
```

## Build and run
Requirements: JDK 25 for the build (the enforcer rejects older JDKs), Docker (integration tests and the metadata
database). Module layout and versions: ADR 0008; Java levels: ADR 0020. The libraries that run inside target
applications (`qopt-protocol`, `qopt-collector-core`, both starters, `qopt-verdict`, `qopt-replay`, `qopt-scenario`) are compiled for
Java 17 (class-file major version 61); the service side (`qopt-service-commons`, `qopt-migrate`, `qopt-api`, `qopt-ingest`, `qopt-worker`)
for Java 25. A Java 17 library fails the build when one of its dependencies needs a newer runtime (enforcer rule
`enforceBytecodeVersion`).

```bash
./mvnw test                 # compile + unit tests
./mvnw verify               # + integration tests (*IT, Testcontainers, needs Docker), coverage gate, static analysis
python3 scripts/checks/check-class-versions.py   # after a build: class-file level of every module
# the Java 17 libraries alone on a JDK 17 (CI job libraries-jdk17); JAVA_HOME points to the JDK 17
./mvnw -Dqopt.build.jdk='[17,)' -pl qopt-protocol,qopt-collector-core,qopt-spring-boot3-starter,qopt-spring-boot4-starter,qopt-verdict,qopt-replay,qopt-scenario -am verify
scripts/docker/generate-env.sh > .env.new && mv .env.new .env   # random secrets for the local stack (git-ignored)
docker compose up -d                            # the full stack, see below
```
Full stack in containers (PostgreSQL, migration job, Kafka, Redis, Keycloak, `qopt-api`, `qopt-ingest`, `qopt-worker`,
`qopt-web` behind a local Traefik on http://localhost:8088): `docker compose up -d --build`; smoke test with
generated secrets: `scripts/docker/stack-smoke.sh`. Details, production file and measured memory:
[`docs/backend/deployment.md`](docs/backend/deployment.md).
Containerization criterion (images, containers, variables, measured build time, size, start-up, usage): [`docs/containerization/`](docs/containerization/README.md).
Accessibility is checked in the user interface `qopt-web` (axe in Light and Dark, in `npm run verify`); results in
`docs/ux/accessibility-report.md`.

Configuration comes from environment variables; see `.env.example`. Generate `.env` (git-ignored) with
`scripts/docker/generate-env.sh > .env.new && mv .env.new .env`, or copy `.env.example` and set every password yourself (for example
`openssl rand -hex 24`), before `docker compose up`: there are no default passwords, and
the services and the database container refuse to start without them. Database copies (SCR-12) are registered from
the folder `QOPT_SNAPSHOT_DIR` of `qopt-api` and `qopt-worker`: copy a `pg_dump -Fc` file there, then a DBA adds it by name
(ADR 0010). CI scans the full Git history for secrets
(gitleaks, `secret-scan` job in `.github/workflows/ci.yml`).

Database accounts (`docs/database/security.md`): on an empty volume the container runs
`docs/database/sql/01_roles.sql` once as the superuser (`deploy/db-init/initdb/01_roles.sh`). Flyway migrations then run as
`app_admin`, the owner of the objects; the services connect as `qopt_api`, `qopt_ingest` and `qopt_worker`, each
with only the rights its service needs (migrations V14 to V16); none is a superuser or can change structure. The role
`qopt_app` of the removed `qopt-platform` is no longer created, and V18 takes every right from its group `app_write`. Keycloak gets its own database `keycloak`. A volume created before this change has no such roles; recreate it with `docker compose down -v`
(it holds only local development data).

### Web interface (qopt-web)
Requirements: Node.js 20.19 or newer. Runs without the services: a mock API answers the draft contract with Spring
PetClinic demo data (ADR 0011). Live demo: https://qopt-demo.pages.dev. Details:
[`docs/frontend/README.md`](docs/frontend/README.md).

```bash
cd qopt-web && npm ci
npm run dev                 # http://localhost:5173, demo accounts on the sign-in page (password "demo")
npm run verify              # format, lint, types, unit tests, build, Playwright end-to-end tests
```

### Run with demo data
```bash
SPRING_PROFILES_ACTIVE=demo QOPT_DB_ADMIN_PASSWORD=... java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar
```
The migration job with the profile `demo` loads `docs/database/sql/20_test_data.sql` (3 projects, 5 problems, 5
recommendations, 5 verifications, 1406 statements) into an empty database after the schema migrations
([`qopt-migrate/README.md`](qopt-migrate/README.md)). The data are synthetic: names are fictional, e-mail addresses
use the reserved domain `example.org`, and every number is made up; they are not experiment results. Sign-in is at
Keycloak (ADR 0019); the seed users have no Keycloak account. Without the profile the database holds only reference
data. Use a separate database or volume for the demo.

With colima, Testcontainers needs the socket location:
```bash
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

### Third-party assets of the user interface
The user interface is the React single page application `qopt-web` (ADR 0011). Its dependencies, versions and
licences are listed in [`docs/frontend/tech-stack.md`](docs/frontend/tech-stack.md); fonts and icons are served
from the application itself (no CDN).

## API documentation
| What | Where |
|---|---|
| Start page of the documentation | [`docs/api/README.md`](docs/api/README.md) |
| Published site (guides, rendered reference, search, diagrams) | built by `cd docs/api && npm ci && npm run site:build` (output `docs/api/.vitepress/dist`); published to GitHub Pages under `/docs/` by [`pages.yml`](.github/workflows/pages.yml) once Actions run, or to Cloudflare Pages with `npm run deploy:cloudflare` (owner's account) |
| Swagger UI | `qopt-api` at `/swagger-ui.html` (signed-in users): locally http://localhost:8088/swagger-ui.html, after the deployment `https://<QOPT_DOMAIN>/swagger-ui.html` |
| Run the platform for the examples | [`docs/run-locally.md`](docs/run-locally.md); without a back end: `cd qopt-web && npm run dev` (mock API from the same contract) |
| Check the documentation | `cd docs/api && npm run lint` (Redocly, Spectral, ruleset self-test), `npm run lint:diagrams`; `./mvnw -pl qopt-api verify` (contract, examples, roles tests) |

Criterion "API documentation" (epic #199): requirement and evidence.

| Requirement | Evidence |
|---|---|
| Structured reference: endpoints, parameters, request and response formats, authentication, errors | [`docs/api/openapi.yaml`](docs/api/openapi.yaml): 27 operations with descriptions of every parameter and field, every status the service sends, roles (`x-qopt-roles`), security schemes |
| Industry-standard specification, validated, version-controlled | OpenAPI 3.1; Redocly CLI (`recommended-strict`) and Spectral with a custom ruleset ([`redocly.yaml`](docs/api/redocly.yaml), [`.spectral.yaml`](docs/api/.spectral.yaml), self-test [`lint-tests/`](docs/api/lint-tests/)); CI job `api-docs` |
| Examples for every endpoint, typical and edge cases, from real usage | [`docs/api/examples/`](docs/api/examples/): 58 requests and responses captured from the service on the demo data and compared on every build (`ApiExamplesIT`, `ExampleReferencesTest`); one hand-written 500, marked |
| Status codes, error messages, data models | `Problem` schema with the code table; [`reference/errors.md`](docs/api/reference/errors.md); responses validated against the schemas (`ContractDocument`) |
| Getting Started and integration tutorial | [`guides/getting-started.md`](docs/api/guides/getting-started.md), [`guides/tutorial-verify-a-suggestion.md`](docs/api/guides/tutorial-verify-a-suggestion.md) |
| Architecture overview: context, request flow, modules | [`guides/overview.md`](docs/api/guides/overview.md) |
| Developer-accessible format | Markdown in the repository and the static site (row above); Swagger UI in `qopt-api` |
| Documentation strategy, naming, versioning, formatting, known gaps | [`docs/api/strategy.md`](docs/api/strategy.md); ADR 0021, 0031 |
| Consistent structure (reference, guides, examples, schemas) | `docs/api/{guides,reference,examples}/`, schemas in `components/schemas` ([strategy](docs/api/strategy.md), section 4); naming checked by Spectral |
| Comprehensive system: conceptual guides, tutorials, onboarding, release notes, versioning | guides above, [`CHANGELOG.md`](docs/api/CHANGELOG.md), [`reference/versioning.md`](docs/api/reference/versioning.md) |
| Advanced topics | [pagination](docs/api/reference/pagination.md), [long-running operations](docs/api/reference/long-running-operations.md), [idempotency and concurrency](docs/api/reference/idempotency-and-concurrency.md), [caching and rate limits](docs/api/reference/caching-and-rate-limits.md), [authentication deep dive](docs/api/guides/authentication.md), [error taxonomy](docs/api/reference/errors.md), [versioning](docs/api/reference/versioning.md) |
| Diagrams and service interactions, cross-service contracts | 10 Mermaid diagrams (context, components, resource model, request lifecycle, sign-in, token, verification state and sequence, concurrent decisions); [ingest API](docs/api/reference/ingest.openapi.yaml) and the Kafka event table ([overview](docs/api/guides/overview.md), section 5) |
| Advanced tooling | lint (Redocly, Spectral), contract test code against spec (`OpenApiContractIT`, openapi-diff, roles), examples generated from real responses, schema validation of real responses, mock server (`qopt-web`, MSW, validated against the spec), generated TypeScript types, rendered diagrams checked in CI |

## Status
MVP implementation started 2026-11-01 (PLAN.md Phase 2a): Maven skeleton, event contract, CI. Architecture: ADR 0001-0008. The PetClinic spike is described in `bench/petclinic/README.md`.
