# Run the project locally

Services (`qopt-api`, `qopt-ingest`, `qopt-worker`, job `qopt-migrate`) and the SPA on a development machine.
Production: [`deployment.md`](backend/deployment.md); front end: [`frontend/README.md`](frontend/README.md).

```mermaid
flowchart LR
    E[generate-env.sh → .env] --> U[docker compose up -d --build]
    U --> A[http://localhost:8088<br/>sign in as QOPT_ADMIN_USER]
    W[qopt-web: npm run dev<br/>mock API, :5173] -.->|npm run dev:stack| U
```

## Requirements
- JDK 25 (the build rejects older JDKs)
- Docker (Docker Desktop or colima): the stack, the integration tests, the verification job
- Node.js 20.19 or newer, npm 10 or newer

## 1. Services

### 1.1 Configuration
Configuration comes from environment variables (`.env.example`). Generate `.env` (git-ignored) with random secrets:

```bash
scripts/docker/generate-env.sh > .env.new && mv .env.new .env
```

| Note | |
|---|---|
| `.env.new` then `mv` | keeps a working `.env` if the script fails (`>` empties the target first) |
| `DOCKER_GID` | the Docker socket group `qopt-worker` joins; read inside a container, so Docker Desktop and colima work; set it yourself to skip |
| No default passwords | database, services and observability refuse to start without them (full list in `.env.example`) |
| `QOPT_ADMIN_USER` | default `admin@example.org`; override in the script's environment |

### 1.2 colima only
Testcontainers and the verification job need the Docker socket location:

```bash
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

### 1.3 Start the stack
```bash
docker compose up -d --build
```

On an empty volume PostgreSQL creates the roles and the databases `qopt`, `keycloak` once
(`deploy/db-init/initdb/01_roles.sh`, [`security.md`](database/security.md)); migrations run as `app_admin`, each
service uses its own role. An old volume (before steps B3 or B11) lacks roles or keeps `qopt_app`: `docker compose down -v`.

Addresses (all bound to `127.0.0.1`; ports can be changed in `.env`):

| Address | What | Variable |
|---|---|---|
| http://localhost:8088 | SPA and API on one origin (local Traefik, same path rules as production) | `QOPT_HTTP_PORT` |
| http://localhost:8180 | Keycloak; admin console with `KC_BOOTSTRAP_ADMIN_USERNAME` / `KC_BOOTSTRAP_ADMIN_PASSWORD` | `KC_HTTP_PORT` |
| `127.0.0.1:55433` | PostgreSQL | `QOPT_DB_HOST_PORT` |

Sign in with `QOPT_ADMIN_USER` and the temporary password `QOPT_ADMIN_PASSWORD` (first administrator; Keycloak asks
for a new password, ADR 0019). The first start takes a few minutes.

```bash
docker compose ps
docker compose logs -f qopt-api
docker compose down        # -v also deletes the database volume
```

Smoke test of the stack with generated secrets (starts, checks, tears down): `scripts/docker/stack-smoke.sh`.

To run a single service with `./mvnw` or `java -jar` against a local database, start only PostgreSQL:
`docker compose up -d postgres`; the variables each service needs are in its README (`qopt-api/`, `qopt-ingest/`,
`qopt-worker/`, `qopt-migrate/`).

### 1.4 Demo data
Synthetic data ([`test-data.md`](database/test-data.md)), loaded by the migration job with profile `demo` into an
empty database:

```bash
SPRING_PROFILES_ACTIVE=demo QOPT_DB_ADMIN_PASSWORD=... java -jar qopt-migrate/target/qopt-migrate-0.1.0-SNAPSHOT-exec.jar
```

Use a separate database or volume for them ([`qopt-migrate/README.md`](../qopt-migrate/README.md)). The seed users
have no Keycloak account; sign in with the first administrator.

### 1.5 Observability (optional)
Prometheus, Alertmanager, Grafana, Loki, Alloy and `postgres_exporter`, on the same network as the services
([`docs/backend/observability.md`](backend/observability.md)):

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d
```

Grafana on http://localhost:3000 (`GRAFANA_ADMIN_PASSWORD`), Prometheus on http://localhost:9090, Alertmanager on
http://localhost:9093. Alerts to Telegram need `TELEGRAM_CHAT_ID` and `TELEGRAM_BOT_TOKEN_FILE`; the generated
placeholders are enough to start the stack.

## 2. Web interface (`qopt-web`)
With the mock API no service and no database are needed.

```bash
cd qopt-web && npm ci && npm run dev
```

The application opens on http://localhost:5173 with the mock API. Demo accounts (password `demo`, a public value of
the mock server only):

| E-mail | Shows |
|---|---|
| `developer@example.org` | Problems, Verify, own verifications |
| `tech.lead@example.org` | Decision panel (Accept, Reject, Reopen) |
| `dba@example.org` | Add database copy |
| `admin@example.org` | Register project, access keys, Administration |

Client configuration: `VITE_API_BASE_URL` and `VITE_API_MOCK` in `qopt-web/.env.development`; local overrides go to
`qopt-web/.env.local` (see `qopt-web/.env.example`).

On the real API instead of the mock: start the Docker Compose stack with `QOPT_PUBLIC_URL=http://localhost:5173` in
`.env`, then `npm run dev:stack` (proxy to http://localhost:8088; `docs/frontend/README.md`, "Development against the
local stack"). Sign in with the first administrator (`QOPT_ADMIN_USER`, temporary password `QOPT_ADMIN_PASSWORD`;
Keycloak asks for a new one).

## 3. Tests
Java unit tests, then unit and integration tests (Testcontainers, needs Docker):

```bash
./mvnw test      # unit
./mvnw verify    # plus integration tests (Docker)
```

Web interface: install the browser once, then run everything CI runs (format, lint, types, contract types, unit
tests, build, end-to-end tests):

```bash
cd qopt-web && npx playwright install chromium && npm run verify
```

One command per test type: [`docs/testing/README.md`](testing/README.md).
