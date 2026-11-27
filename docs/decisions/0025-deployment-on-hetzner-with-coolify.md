# ADR 0025: Deployment - Docker images in GitHub Container Registry, Hetzner VM with Coolify

- Status: accepted (owner, 2026-11-25); amended 2026-11-25 (step B16) and 2026-11-27 (issue #206)
- Date: 2026-11-25
- Deciders: owner; architecture role

## Context
The criterion asks for a production deployment reachable from the internet, automatic deployment from the latest
commit, no secrets in the repository and, for the maximum, a pipeline that builds a Docker image, pushes it to a
registry and deploys it with secrets injected. The worker starts PostgreSQL containers and needs a Docker daemon
(ADR 0005, 0017), which free platform-as-a-service offers do not provide. The owner has a Hetzner VM (8 GB memory)
with Coolify (open-source self-hosted platform with Traefik, encrypted environment variables and an API).
The static SPA demo stays on Cloudflare Pages (`docs/frontend/`).

## Options
| Criterion | A. Hetzner + Coolify | B. Free PaaS (Render, Fly, Koyeb) | C. Oracle Cloud free VM |
|---|---|---|---|
| Docker daemon for replay | Yes | No | Yes |
| Memory for the full stack | 8 GB | Small free tiers | Larger, but account set-up takes time |
| Secrets management | Coolify environment variables | Yes | Manual |
| Available now | Yes | Yes | No |

## Decision
Option A.
- **Images:** `qopt-api`, `qopt-ingest`, `qopt-worker`, `qopt-migrate` (Java 25 JRE base, layered Spring Boot jar,
  non-root user, health check, `-XX:MaxRAMPercentage`) and `qopt-web` (unprivileged nginx serving the production SPA
  build with a content security policy and SPA fallback). Tags: commit SHA and `main`. Registry:
  `ghcr.io/akulebyakin/…`, pushed by CI with the workflow token; Coolify pulls with a read-only token.
- **Stack definition:** `deploy/compose.prod.yml` in the repository with every secret as a required variable
  (`${VAR:?}`), memory limits per container, `qopt-migrate` first (`depends_on: service_completed_successfully`),
  the snapshot folder as a read-only host volume for `qopt-api` and `qopt-worker`, the Docker socket for
  `qopt-worker` only. A local `docker-compose.yml` runs the same stack for development.
- **Routing:** one host for the SPA and the API (no CORS; the session cookie stays first-party): `/` → `qopt-web`,
  `/api/v1/ingest` → `qopt-ingest`, `/api/**`, `/oauth2/**`, `/login/**`, `/logout` → `qopt-api`; Keycloak and Grafana
  on sub-domains. TLS by Traefik. The domain is chosen by the owner (a free `sslip.io` name works for a start).
- **Secrets:** only in Coolify environment variables (database passwords per role, Keycloak client secrets and admin,
  Redis password, Telegram bot token, first administrator). `.env.example` lists the names without values.
- **Pipeline:** on `main`, after all gates (ADR 0024): build and push images, set the image tag in Coolify and trigger
  the deployment through the Coolify API (the exact endpoints are checked against the Coolify documentation when the
  job is written), then a smoke check of `/actuator/health` through the public URL. A manual workflow redeploys an
  earlier SHA (rollback).
- **SPA:** production build with `VITE_API_MOCK=false` and `VITE_API_BASE_URL=/api/v1`; the mock build stays for
  Cloudflare Pages and tests.
- **Demo data:** no test data in production; the demo project is filled by running the pinned PetClinic with the
  starter against the public ingest endpoint (`bench/petclinic`), and its snapshot is copied to the snapshot folder.

## Consequences
- The VM is a single point of failure; backups of the platform database are a manual `pg_dump` in the runbook for now.
- The Docker socket in `qopt-worker` gives that container control over the host's Docker; stated as a security
  limitation (as in ADR 0007), limited to one container.
- Automatic deployment depends on GitHub Actions running (billing, ADR 0024). Coolify's own Git integration can deploy
  on push as a fallback, but without the gates.
- Memory is tight (estimates in `docs/backend/architecture.md` section 12); replay containers are limited to 1 GB in
  production and the limit is recorded with each result.

## Amendment 2026-11-25 (step B16)
- The public smoke check after a deployment requests `/` (the SPA, 200) and `GET /api/v1/session` (401
  `application/problem+json`), not `/actuator/health`: Actuator listens on the management port, which Traefik does
  not route (ADR 0023). Container health checks still use `/actuator/health` on that port.
- The deployment is its own workflow (`.github/workflows/deploy.yml`) started by `workflow_run` of `ci` on `main`
  with conclusion `success`; see the amendment of ADR 0024. Rollback: `.github/workflows/rollback.yml`.
- Images stay private in GHCR; Coolify pulls them with a read-only token (the repository is private).

## Amendment 2026-11-27 (API documentation, issue #206)
- Traefik also routes `/swagger-ui*`, `/v3/api-docs*` and `/api-docs/**` to `qopt-api`, so Swagger UI with the
  reviewed contract (ADR 0031) is available at `https://<QOPT_DOMAIN>/swagger-ui.html` after a deployment. These paths
  stay behind sign-in (`SecurityConfig.DOCUMENTATION_PATHS`); a guest is sent to the Keycloak sign-in.
- The static documentation site of `docs/api` is published with the SPA demo by `.github/workflows/pages.yml` (under
  `/docs/`) or uploaded to Cloudflare Pages by `npm run deploy:cloudflare` in `docs/api`; it is not part of the
  production stack.
