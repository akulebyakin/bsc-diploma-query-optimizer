# bsc-diploma-query-optimizer

[![ci](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/akulebyakin/bsc-diploma-query-optimizer/actions/workflows/ci.yml)
![Java line coverage](docs/testing/badges/coverage-java.svg)
![SPA line coverage](docs/testing/badges/coverage-web.svg)

Diploma project (EHU, Informatics): **Web Platform for Automated Detection and Empirically Verified Optimization of
Inefficient Database Queries in Java Applications**.

A Spring Boot starter records the SQL of a Spring/Hibernate application. The platform finds inefficient queries (N+1,
full scans, missing indexes and the checks of [`docs/checks/`](docs/checks/README.md)), suggests fixes and verifies
each fix by replaying the workload on an isolated PostgreSQL copy with repeated runs and a confidence interval.

```mermaid
flowchart LR
  app["Target app<br/>+ qopt starter"] -- SQL events --> ingest[qopt-ingest]
  ingest --> db[(PostgreSQL)]
  ingest -- Kafka --> worker[qopt-worker<br/>analysis, replay, verdict]
  worker --> db
  worker -- replay --> copy[(isolated DB copy)]
  web[qopt-web SPA] --> api[qopt-api] --> db
```

## Where to start
| I want to | Read |
|---|---|
| Understand the project and its state | [`CONTEXT.md`](CONTEXT.md), [`PLAN.md`](PLAN.md) |
| Run it locally | [`docs/run-locally.md`](docs/run-locally.md) |
| See what is new and upgrade | [`docs/releases/0.10.0.md`](docs/releases/0.10.0.md) |
| Work on it as an agent or contributor | [`AGENTS.md`](AGENTS.md), [`LOG.md`](LOG.md), [`docs/decisions/`](docs/decisions/) |
| Check university rules and deadlines | [`docs/university/requirements-and-deadlines.md`](docs/university/requirements-and-deadlines.md) |

## Documentation by university criterion
| Criterion | Start page |
|---|---|
| Back-end | [`docs/backend/`](docs/backend/criterion-status.md) |
| Database | [`docs/database/`](docs/database/README.md) |
| Front-end | [`docs/frontend/`](docs/frontend/README.md) |
| Adaptive UI | [`docs/adaptive-ui/`](docs/adaptive-ui/README.md) |
| UX design | [`docs/ux/`](docs/ux/README.md) |
| API documentation | [`docs/api/`](docs/api/README.md) |
| Testing | [`docs/testing/`](docs/testing/README.md), [`docs/testing/qa/`](docs/testing/qa/README.md) |
| CI/CD | [`docs/cicd/`](docs/cicd/README.md) |
| Containerization | [`docs/containerization/`](docs/containerization/README.md) |
| AI assistant | [`docs/ai-assistant/`](docs/ai-assistant/README.md) |
| Real-time analytics | [`docs/realtime/`](docs/realtime/README.md) |

Research side: [`docs/requirements/`](docs/requirements/backlog.md), [`docs/experiments/`](docs/experiments/),
[`docs/literature.md`](docs/literature.md), [`docs/thesis/`](docs/thesis/README.md).

## Modules
| Module | Java | Purpose |
|---|---|---|
| `qopt-protocol` | 17 | event contract between collector and platform |
| `qopt-collector-core` | 17 | framework-neutral collector: proxy, masking, queue, sender |
| `qopt-spring-boot3-starter`, `qopt-spring-boot4-starter` | 17 | auto-configuration for target apps |
| `qopt-temporal` | 17 | names the SQL of Temporal activities (ADR 0086) |
| `qopt-verdict` | 17 | statistics and verdict (ADR 0006) |
| `qopt-replay` | 17 | snapshot copy, parameter synthesis, replay, measurement (ADR 0005) |
| `qopt-scenario` | 17 | verification scenario documents (ADR 0026) |
| `qopt-compare` | 17 | two versions of an application under equal conditions (ADR 0093) |
| `qopt-service-commons` | 25 | codes, events, topics, fingerprint shared by the services |
| `qopt-migrate` | 25 | Flyway migrations, run as `app_admin` |
| `qopt-api` | 25 | JSON API (`docs/api/openapi.yaml`) |
| `qopt-ingest` | 25 | collector endpoint, batch insert |
| `qopt-worker` | 25 | analysis and replay verification |
| `qopt-web` | - | React SPA (TypeScript, Vite) |
| `bench/petclinic` | - | PetClinic spike and end-to-end scripts |

A Java 17 library fails the build when a dependency needs a newer runtime (ADR 0020, enforcer
`enforceBytecodeVersion`).

## Quick start
Requirements: JDK 25, Docker, Node.js 20.19+. Details and troubleshooting: [`docs/run-locally.md`](docs/run-locally.md).

```bash
./mvnw verify                                                   # build, unit and integration tests
scripts/docker/generate-env.sh > .env.new && mv .env.new .env   # random secrets, no defaults
docker compose up -d --build                                    # full stack on http://localhost:8088
cd qopt-web && npm ci && npm run dev                            # SPA alone with a mock API, http://localhost:5173
```

Live demo of the SPA: https://qopt-demo.pages.dev.
