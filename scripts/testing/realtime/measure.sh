#!/usr/bin/env bash
# Latency of the live ingest telemetry on a running Docker Compose stack (docs/realtime/README.md, "Latency").
# Measures the time from an accepted ingest batch (202 from POST /api/v1/ingest/batches) to the `batch` event of the
# Server-Sent Events stream GET /api/v1/projects/{id}/live/stream, through the local Traefik, for several parallel
# streams. Not part of CI. Never prints the project key, the token or a secret.
#
# Prerequisites: the stack runs (`docker compose up -d` in the repository root) with an env file in which
# QOPT_SCRIPTS_ACCOUNT_EMAIL is set (the platform account that tokens of the client qopt-scripts act as, ADR 0037).
#   1. creates that account with the role DEVELOPER if it does not exist (SQL as app_admin, as the load test does);
#   2. creates a project "realtime-<time>" with a fresh key (SQL as qopt_api; the key stays in this process);
#   3. gets a client-credentials token of qopt-scripts from Keycloak;
#   4. runs measure.py: CLIENTS streams, SAMPLES batches of 7 statements, one every INTERVAL_MS;
#   5. copies the live figures of every replica of qopt-api (management port, inside the container) and writes environment.txt (commit, machine, Docker, images).
# Two replicas: `docker compose up -d --scale qopt-api=2` before the run.
# Environment (all optional): ENV_FILE (default .env), BASE_URL (default http://localhost:$QOPT_HTTP_PORT or 8088),
#   KC_URL (default $KC_HOSTNAME or http://localhost:8180), SAMPLES (50), CLIENTS (5), INTERVAL_MS (1000),
#   EVENT_TIMEOUT_S (10), RATE (0 = one batch after the other; else batches per second for DURATION_S (60), each of
#   REQUESTS_PER_BATCH (1) x 7 statements), HISTORY (0: statements the project has before the run),
#   RESTART_ONE (0; 1 = with RATE, stops one replica of qopt-api after a third of the run and starts it again after
#   two thirds), OUT_DIR (default docs/realtime/results/<UTC time>).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
cd "$ROOT"
for tool in docker curl jq python3 openssl; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done

env_file="${ENV_FILE:-.env}"
[[ -f "$env_file" ]] || { echo "env file $env_file not found" >&2; exit 2; }
set -a
# shellcheck disable=SC1090 # the stack's env file
. "$env_file"
set +a
[[ -n "${QOPT_SCRIPTS_ACCOUNT_EMAIL:-}" ]] \
  || { echo "set QOPT_SCRIPTS_ACCOUNT_EMAIL in $env_file and restart qopt-api" >&2; exit 2; }

commit="$(git rev-parse HEAD)"
[[ -z "$(git status --porcelain)" ]] || commit+=" (working tree with changes)"
base_url="${BASE_URL:-http://localhost:${QOPT_HTTP_PORT:-8088}}"
kc_url="${KC_URL:-${KC_HOSTNAME:-http://localhost:${KC_HTTP_PORT:-8180}}}"
stamp="$(date -u +%Y-%m-%dT%H%M%SZ)"
out="${OUT_DIR:-$ROOT/docs/realtime/results/$stamp}"
mkdir -p "$out"

compose() { docker compose --env-file "$env_file" "$@"; }
psql_as() { # role password: runs stdin in the platform database
  compose exec -T -e PGPASSWORD="$2" postgres psql -h 127.0.0.1 -U "$1" -d qopt -tA -v ON_ERROR_STOP=1 "${@:3}"
}

echo "== scripts account $QOPT_SCRIPTS_ACCOUNT_EMAIL"
psql_as app_admin "$QOPT_DB_ADMIN_PASSWORD" -v email="$QOPT_SCRIPTS_ACCOUNT_EMAIL" >/dev/null <<'SQL'
INSERT INTO user_account (email, full_name)
SELECT :'email', 'Real-time measurement scripts'
 WHERE NOT EXISTS (SELECT 1 FROM user_account WHERE lower(email) = lower(:'email'));
INSERT INTO user_role (user_id, role_code)
SELECT id, 'DEVELOPER' FROM user_account WHERE lower(email) = lower(:'email')
ON CONFLICT DO NOTHING;
SQL

echo "== project and key (SQL as qopt_api)"
key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
project_id="$(psql_as qopt_api "$QOPT_DB_API_PASSWORD" -v key="$key" -v hint="${key: -4}" -v name="realtime-$stamp" <<'SQL' | head -n1 | tr -d '[:space:]'
INSERT INTO project (name, token_sha256, token_hint)
VALUES (:'name', sha256(convert_to(:'key', 'UTF8')), :'hint') RETURNING id;
SQL
)"
echo "project $project_id"

if [[ "${HISTORY:-0}" -gt 0 ]]; then
  echo "== history of $HISTORY statements in batches of 40 (SQL as app_admin)"
  psql_as app_admin "$QOPT_DB_ADMIN_PASSWORD" -v project="$project_id" -v statements="$HISTORY" >/dev/null <<'SQL'
WITH batch AS (
    INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name, collector_version,
                              dropped_events, statement_count)
    SELECT :project, now() - interval '1 day' - g * interval '10 seconds', now(), 1, 'history', '0.1.0', 0, 40
      FROM generate_series(1, :statements / 40) AS g RETURNING id, received_at),
fingerprint AS (
    INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
    VALUES (:project, repeat('0', 64), 'select 1') RETURNING id),
statement AS (
    INSERT INTO statement_text (project_id, fingerprint_id, sql_sha256, normalized_sql)
    SELECT :project, id, repeat('0', 64), 'select 1' FROM fingerprint RETURNING id)
INSERT INTO statement_event (project_id, batch_id, statement_text_id, started_at, duration_ns, success)
SELECT :project, b.id, s.id, b.received_at, 100000, true FROM batch b, statement s, generate_series(1, 40);
ANALYZE ingest_batch, statement_event;
SQL
fi

echo "== token of qopt-scripts"
token="$(curl -fsS "$kc_url/realms/qopt/protocol/openid-connect/token" -d grant_type=client_credentials \
  -d client_id=qopt-scripts --data-urlencode "client_secret=$QOPT_SCRIPTS_CLIENT_SECRET" | jq -r .access_token)"
[[ -n "$token" && "$token" != null ]] || { echo "no token from $kc_url" >&2; exit 1; }

mapfile -t replicas < <(compose ps -q qopt-api | xargs docker inspect --format '{{.Name}}' | tr -d / | sort)
live_metrics() { # the live figures of every replica of qopt-api, from inside its container
  for replica in "${replicas[@]}"; do
    echo "# $replica"
    docker exec "$replica" wget -qO- http://127.0.0.1:8081/actuator/prometheus 2>/dev/null \
      | grep -E '^qopt_live_(publish_delay_seconds_(count|sum|max)|events_total|streams)' || echo "# stopped"
  done
}

echo "== measurement with ${#replicas[@]} replica(s) of qopt-api, ${CLIENTS:-5} streams"
background=()
if [[ "${RATE:-0}" != 0 ]]; then
  third=$((${DURATION_S:-60} / 3))
  (sleep "$third"; live_metrics > "$out/metrics-during.txt") & background+=($!)
  if [[ "${RESTART_ONE:-0}" == 1 ]]; then
    (sleep $((third + 3)); docker stop "${replicas[0]}"; sleep "$third"; docker start "${replicas[0]}") >/dev/null &
    background+=($!)
  fi
fi
BASE_URL="$base_url" API_TOKEN="$token" PROJECT_ID="$project_id" PROJECT_KEY="$key" OUT_DIR="$out" \
  SAMPLES="${SAMPLES:-50}" CLIENTS="${CLIENTS:-5}" INTERVAL_MS="${INTERVAL_MS:-1000}" \
  EVENT_TIMEOUT_S="${EVENT_TIMEOUT_S:-10}" RATE="${RATE:-0}" DURATION_S="${DURATION_S:-60}" \
  REQUESTS_PER_BATCH="${REQUESTS_PER_BATCH:-1}" python3 scripts/testing/realtime/measure.py
[[ ${#background[@]} -eq 0 ]] || wait "${background[@]}"

echo "== server-side figures of qopt-api, cumulative since its start"
live_metrics | tee "$out/server-metrics.txt"

{
  echo "commit: $commit"
  echo "measured: $stamp"
  echo "base URL: $base_url (local Traefik of docker-compose.yml)"
  echo "replicas of qopt-api: ${#replicas[@]}, one restarted: ${RESTART_ONE:-0}"
  echo "history: ${HISTORY:-0} statements; load in summary.json"
  echo "kernel: $(uname -sr)"
  echo "cpus: $(nproc)"
  echo "memory: $(awk '/MemTotal/ {printf "%.1f GiB", $2 / 1048576}' /proc/meminfo)"
  echo "cpu model: $(awk -F': ' '/model name/ {print $2; exit}' /proc/cpuinfo)"
  echo "docker: $(docker version --format '{{.Server.Version}}')"
  echo "python: $(python3 --version 2>&1)"
  echo "images:"
  compose images --format json 2>/dev/null | jq -r '.[] | "  \(.Repository):\(.Tag) \(.ID[0:19])"' 2>/dev/null || true
} > "$out/environment.txt"
echo "results in ${out#"$ROOT"/}"
