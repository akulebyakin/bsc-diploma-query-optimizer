# Run the project locally

How to start the platform (`qopt-platform`) and the web interface (`qopt-web`) on a development machine. Short
reference: the "Build and run" section of the root [`README.md`](../README.md); front-end details:
[`docs/frontend/README.md`](frontend/README.md).

**The two parts run independently.** `qopt-web` answers its API calls in the browser with a mock server (Mock Service
Worker) and Spring PetClinic demo data (ADR 0011). The platform implements only part of the draft contract
[`docs/api/openapi.yaml`](api/openapi.yaml), and the Vite development server has no proxy to it, so the web
interface does not show data of a running platform yet.

## Requirements
- JDK 21
- Docker (Docker Desktop or colima): metadata database, integration tests, verification job
- Node.js 20.19 or newer, npm 10 or newer

## 1. Platform (`qopt-platform`)

### 1.1 Configuration
Configuration comes from environment variables (`.env.example`). Create `.env` (git-ignored):

```bash
cp .env.example .env
```

Set every password in `.env`; there are no default passwords, and the database container and the platform refuse
to start without them: `QOPT_DB_SUPERUSER_PASSWORD`, `QOPT_DB_ADMIN_PASSWORD`, `QOPT_DB_APP_PASSWORD`,
`QOPT_DB_REPORT_PASSWORD`, `QOPT_DB_API_PASSWORD`, `QOPT_DB_INGEST_PASSWORD`, `QOPT_DB_WORKER_PASSWORD`,
`QOPT_DB_KEYCLOAK_PASSWORD`, `QOPT_ADMIN_PASSWORD`. Generate each one locally:

```bash
openssl rand -hex 16
```

### 1.2 colima only
Testcontainers and the verification job need the Docker socket location:

```bash
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

### 1.3 Metadata database
PostgreSQL 18 on `127.0.0.1:55433`. On an empty volume the container creates the roles and the databases `qopt` and
`keycloak` once (`docker/db-init/01_roles.sh`, accounts in [`docs/database/security.md`](database/security.md)). A
volume created before the service roles (step B3) lacks `qopt_api`, `qopt_ingest`, `qopt_worker` and `keycloak`;
recreate it with `docker compose down -v` (local development data only). Since step B13 `docker-compose.yml` holds the
whole stack and its compose project is named `qopt`, so a volume of the earlier file (project named after the folder)
is not reused. Every secret of the stack is required even when only PostgreSQL is started; generate them once.

```bash
scripts/docker/generate-env.sh > .env
docker compose up -d postgres
```

The whole stack in containers: `docker compose up -d --build` (see
[`docs/backend/deployment.md`](backend/deployment.md)).

A volume created before the roles existed has no `app_admin` and `qopt_app`; recreate it (it holds only local
development data):

```bash
docker compose down -v && docker compose up -d postgres
```

### 1.4 Start the platform
Spring Boot does not read `.env`; export its variables into the same shell first:

```bash
set -a; source .env; set +a
```

```bash
./mvnw -pl qopt-platform -am spring-boot:run
```

The platform listens on http://localhost:8080 (`QOPT_PORT`). At start-up Flyway runs the migrations as `app_admin`,
the platform connects as `qopt_app`, and the first administrator is created from `QOPT_ADMIN_USER` /
`QOPT_ADMIN_PASSWORD` when no active administrator exists.

With demo data (profile `demo`, loads `docs/database/sql/20_test_data.sql` into an empty database: 3 projects,
5 problems, 5 recommendations, 5 verifications, 1406 statements; synthetic values, not experiment results). Use a
separate database or volume for it:

```bash
SPRING_PROFILES_ACTIVE=demo ./mvnw -pl qopt-platform -am spring-boot:run
```

### 1.5 Check
The `/api/**` endpoints use HTTP Basic (ADR 0009):

```bash
curl -u "$QOPT_ADMIN_USER:$QOPT_ADMIN_PASSWORD" http://localhost:8080/api/v1/projects
```

The retired server pages are off (`QOPT_WEB_SERVER_PAGES_ENABLED=false`); set it to `true` in `.env` to serve them.

## 2. Web interface (`qopt-web`)
No platform and no database are needed.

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
