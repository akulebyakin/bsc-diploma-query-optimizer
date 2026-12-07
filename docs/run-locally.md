# Run the project locally

How to start the services (`qopt-api`, `qopt-ingest`, `qopt-worker`, with the migration job `qopt-migrate`) and the
web interface (`qopt-web`) on a development machine. Short reference: the "Build and run" section of the root
[`README.md`](../README.md); deployment details: [`docs/backend/deployment.md`](backend/deployment.md); front-end
details: [`docs/frontend/README.md`](frontend/README.md). The single application `qopt-platform` that the services
replaced was removed in step B11.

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

The temporary file keeps a working `.env` when the script fails: the shell empties the target of `>` before the
script runs. The script reads the group of the Docker socket inside a container, as `qopt-worker` sees it, so it also
works with Docker Desktop and colima, where the socket is in a virtual machine; set `DOCKER_GID` yourself to skip that.

There are no default passwords; the database container and the services refuse to start without them
(`QOPT_DB_SUPERUSER_PASSWORD`, `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_REPORT_PASSWORD`, `QOPT_DB_API_PASSWORD`,
`QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`, `QOPT_DB_KEYCLOAK_PASSWORD`, the Keycloak and Redis secrets,
`QOPT_ADMIN_PASSWORD` and the observability secrets `GRAFANA_ADMIN_PASSWORD`, `POSTGRES_EXPORTER_PASSWORD`; the full
list is in `.env.example`). The script also sets `QOPT_ADMIN_USER` (default `admin@example.org`, override it in the
environment of the script) and `DOCKER_GID`, the group of `/var/run/docker.sock` that `qopt-worker` joins to start
replay containers.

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

PostgreSQL 18 runs on `127.0.0.1:55433`. On an empty volume the container creates the roles and the databases `qopt`
and `keycloak` once (`deploy/db-init/initdb/01_roles.sh`, accounts in [`docs/database/security.md`](database/security.md)).
The migration job applies the migrations as `app_admin`; each service connects with its own role (`qopt_api`,
`qopt_ingest`, `qopt_worker`). A volume created before the service roles (step B3) lacks them; recreate it with
`docker compose down -v` (local development data only). On a volume created before step B11 the role `qopt_app` of
the removed platform still exists without rights; recreating the volume removes it.

Addresses (all bound to `127.0.0.1`; ports can be changed in `.env`):

| Address | What | Variable |
|---|---|---|
| http://localhost:8088 | SPA and API on one origin (local Traefik, same path rules as production) | `QOPT_HTTP_PORT` |
| http://localhost:8180 | Keycloak; admin console with `KC_BOOTSTRAP_ADMIN_USERNAME` / `KC_BOOTSTRAP_ADMIN_PASSWORD` | `KC_HTTP_PORT` |
| `127.0.0.1:55433` | PostgreSQL | `QOPT_DB_HOST_PORT` |

Sign in on http://localhost:8088 at Keycloak with `QOPT_ADMIN_USER` and the temporary password `QOPT_ADMIN_PASSWORD`;
the account is created as the first administrator when none exists, and Keycloak asks for a new password (ADR 0019).

The first start builds the images and waits for the migration job, Kafka and Keycloak; it takes a few minutes.
Status, logs and shutdown:

```bash
docker compose ps
```

```bash
docker compose logs -f qopt-api
```

```bash
docker compose down        # add -v to delete the database volume as well
```

Smoke test of the stack with generated secrets (starts, checks, tears down): `scripts/docker/stack-smoke.sh`.

To run a single service with `./mvnw` or `java -jar` against a local database, start only PostgreSQL:
`docker compose up -d postgres`; the variables each service needs are in its README (`qopt-api/`, `qopt-ingest/`,
`qopt-worker/`, `qopt-migrate/`).

### 1.4 Demo data
Synthetic data, not experiment results (3 projects, 5 problems, 5 recommendations, 5 verifications, 1406
statements): the migration job with the profile `demo` loads `docs/database/sql/20_test_data.sql` into an empty
database after the schema migrations. After a build (`./mvnw package`), with the database running:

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
cd qopt-web && npm ci
```

```bash
npm run dev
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
./mvnw test
```

```bash
./mvnw verify
```

Web interface: install the browser once, then run everything CI runs (format, lint, types, contract types, unit
tests, build, end-to-end tests):

```bash
cd qopt-web && npx playwright install chromium
```

```bash
cd qopt-web && npm run verify
```

One command per test type: [`docs/testing/README.md`](testing/README.md).
