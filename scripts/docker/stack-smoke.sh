#!/usr/bin/env bash
# Smoke test of the full local stack (step B13, docs/backend/deployment.md section 7):
#   1. writes an env file with freshly generated secrets (scripts/docker/generate-env.sh) to a private temp folder;
#   2. checks `docker compose config` of docker-compose.yml, the observability include and deploy/compose.prod.yml;
#   3. starts docker-compose.yml under its own project name and ports (a running development stack is not touched);
#   4. waits until qopt-migrate has exited and every other service is healthy; fails if migrate exited non-zero;
#   5. checks Keycloak (issuer as the browser sees it, back-channel endpoints on the internal address);
#   6. creates a project with a random key through SQL (as qopt-api will: only the SHA-256 digest is stored), sends a
#      batch through the reverse proxy to qopt-ingest and expects 202, the stored batch, and 401 without the key;
#      then waits until qopt-worker has run the analysis triggered by the Kafka event ingest.batch-received;
#   7. prints `docker stats --no-stream` after an idle period, then tears the stack down (volumes included).
#
# Images: <QOPT_IMAGE_PREFIX>qopt-<module>:<QOPT_IMAGE_TAG> must exist; build them with scripts/docker/build-images.sh
# (tag = 12-character commit SHA, the default here; "-dirty" when the working tree had changes).
#
# Environment (all optional):
#   QOPT_IMAGE_TAG     image tag (default: git rev-parse --short=12 HEAD, with -dirty if the tree is dirty)
#   QOPT_IMAGE_PREFIX  image name prefix (default: none)
#   KEEP=1             leave the stack running (prints the project name and env file)
#   IDLE_SECONDS       idle time before docker stats (default 60)
#   WAIT_SECONDS       how long to wait for health (default 600)
#   SMOKE_PORT_BASE    host ports base+0 (proxy), +1 (Keycloak), +2 (PostgreSQL); default 18088
# Exit code 0 when every check passes.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

for tool in docker openssl curl; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done

# same tag as scripts/docker/build-images.sh; an if-block, because a failing [[ ]] in $( ) would stop set -e on a clean tree
tag="${QOPT_IMAGE_TAG:-}"
if [[ -z "$tag" ]]; then
  tag="$(git rev-parse --short=12 HEAD)"
  if [[ -n "$(git status --porcelain)" ]]; then
    tag="${tag}-dirty"
  fi
fi
prefix="${QOPT_IMAGE_PREFIX:-}"
base="${SMOKE_PORT_BASE:-18088}"
http_port=$base; kc_port=$((base + 1)); db_port=$((base + 2))
idle="${IDLE_SECONDS:-60}"
wait_seconds="${WAIT_SECONDS:-600}"
export COMPOSE_PROJECT_NAME="qopt-smoke-$$"

work="$(mktemp -d)"
chmod 700 "$work"
env_file="$work/.env"
mkdir "$work/snapshots"
chmod 755 "$work/snapshots"

failures=0
pass() { printf '  ok    %s\n' "$1"; }
fail() { printf '  FAIL  %s\n' "$1"; failures=$((failures + 1)); }
step() { printf '\n== %s\n' "$1"; }

compose() { docker compose --env-file "$env_file" -f docker-compose.yml "$@"; }

teardown() {
  local code=$?
  if [[ "${KEEP:-0}" == 1 ]]; then
    echo "KEEP=1: stack left running; project $COMPOSE_PROJECT_NAME, env file $env_file"
    echo "  stop with: COMPOSE_PROJECT_NAME=$COMPOSE_PROJECT_NAME docker compose --env-file $env_file down -v"
    exit "$code"
  fi
  step "tear down"
  compose down -v --remove-orphans >/dev/null 2>&1 || true
  rm -rf "$work"
  exit "$code"
}
trap teardown EXIT

step "env file with generated secrets"
{
  scripts/docker/generate-env.sh
  echo "QOPT_IMAGE_TAG=$tag"
  echo "QOPT_IMAGE_PREFIX=$prefix"
  echo "QOPT_HTTP_PORT=$http_port"
  echo "QOPT_PUBLIC_URL=http://localhost:$http_port"
  echo "KC_HTTP_PORT=$kc_port"
  echo "KC_HOSTNAME=http://localhost:$kc_port"
  echo "QOPT_DB_HOST_PORT=$db_port"
  echo "QOPT_SNAPSHOT_HOST_DIR=$work/snapshots"
} > "$env_file"
chmod 600 "$env_file"
set -a; . "$env_file"; set +a
pass "secrets generated (project $COMPOSE_PROJECT_NAME, images tag $tag)"

step "images"
for module in qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web; do
  if docker image inspect "${prefix}${module}:${tag}" >/dev/null 2>&1; then
    pass "${prefix}${module}:${tag}"
  else
    fail "${prefix}${module}:${tag} not found (build with scripts/docker/build-images.sh)"
  fi
done
[[ $failures -eq 0 ]] || exit 1

step "compose files"
if compose config --quiet; then pass "docker-compose.yml"; else fail "docker-compose.yml"; fi
if QOPT_LOCAL_PROJECT_KEY=smoke compose -f docker-compose.local.yml config --quiet; then
  pass "docker-compose.yml + docker-compose.local.yml"
else
  fail "local overlay"
fi
if compose -f docker-compose.observability.yml config --quiet; then
  pass "docker-compose.yml + docker-compose.observability.yml"
else
  fail "observability include"
fi
prod_env="$work/prod.env"
{
  cat "$env_file"
  echo "IMAGE_TAG=$tag"
  echo "QOPT_DOMAIN=qopt.example.org"
  echo "QOPT_KEYCLOAK_DOMAIN=auth.qopt.example.org"
  echo "QOPT_GRAFANA_DOMAIN=grafana.qopt.example.org"
} > "$prod_env"
if docker compose --env-file "$prod_env" -f deploy/compose.prod.yml config --quiet; then
  pass "deploy/compose.prod.yml"
else
  fail "deploy/compose.prod.yml"
fi
missing="$(env -i PATH="$PATH" HOME="$HOME" docker compose --env-file /dev/null -f deploy/compose.prod.yml config 2>&1 || true)"
if [[ "$missing" == *"required variable"* ]]; then
  pass "deploy/compose.prod.yml refuses to start without its secrets"
else
  fail "deploy/compose.prod.yml accepted an empty environment"
fi

step "start (docker compose up -d, no build)"
compose up -d --no-build --quiet-pull 2>&1 | tail -n 5

services=($(compose config --services))
deadline=$((SECONDS + wait_seconds))
while :; do
  pending=()
  for service in "${services[@]}"; do
    id="$(compose ps -aq "$service")"
    if [[ -z "$id" ]]; then pending+=("$service:absent"); continue; fi
    if [[ "$service" == qopt-migrate ]]; then
      state="$(docker inspect -f '{{.State.Status}} {{.State.ExitCode}}' "$id")"
      if [[ "$state" == "exited 0" ]]; then continue; fi
      if [[ "$state" == exited* ]]; then
        fail "qopt-migrate exited with code ${state#exited }"
        compose logs --tail 40 qopt-migrate
        exit 1
      fi
      pending+=("$service:$state")
      continue
    fi
    health="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} {{.State.Status}}' "$id")"
    [[ "$health" == "healthy running" ]] || pending+=("$service:${health// /,}")
  done
  [[ ${#pending[@]} -eq 0 ]] && break
  if (( SECONDS > deadline )); then
    fail "not healthy after ${wait_seconds}s: ${pending[*]}"
    for p in "${pending[@]}"; do compose logs --tail 40 "${p%%:*}" || true; done
    exit 1
  fi
  sleep 5
done
pass "qopt-migrate exited 0"
for service in "${services[@]}"; do
  [[ "$service" == qopt-migrate ]] || pass "$service healthy"
done
migrations="$(compose exec -T -e PGPASSWORD="$QOPT_DB_ADMIN_PASSWORD" postgres \
  psql -h 127.0.0.1 -U app_admin -d qopt -tA -c "select count(*) from flyway_schema_history where success")"
pass "flyway_schema_history: $migrations successful migrations"

step "Keycloak"
issuer="$(curl -fsS "http://localhost:$kc_port/realms/qopt/.well-known/openid-configuration" | sed -n 's/.*"issuer":"\([^"]*\)".*/\1/p')"
if [[ "$issuer" == "http://localhost:$kc_port/realms/qopt" ]]; then pass "issuer $issuer"; else fail "issuer '$issuer'"; fi
internal="$(compose exec -T qopt-api wget -qO- http://keycloak:8080/realms/qopt/.well-known/openid-configuration)"
token_endpoint="$(sed -n 's/.*"token_endpoint":"\([^"]*\)".*/\1/p' <<<"$internal")"
internal_issuer="$(sed -n 's/.*"issuer":"\([^"]*\)".*/\1/p' <<<"$internal")"
if [[ "$token_endpoint" == http://keycloak:8080/* && "$internal_issuer" == "$issuer" ]]; then
  pass "from qopt-api: token endpoint $token_endpoint, same issuer"
else
  fail "from qopt-api: token endpoint '$token_endpoint', issuer '$internal_issuer'"
fi

step "routing through the reverse proxy (http://localhost:$http_port)"
code="$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$http_port/projects/1/problems")"
csp="$(curl -s -D - -o /dev/null "http://localhost:$http_port/" | grep -ci '^content-security-policy:' || true)"
if [[ "$code" == 200 && "$csp" == 1 ]]; then pass "/ and client routes -> qopt-web (200, policy header)"; else fail "qopt-web route: $code"; fi
api_headers="$(curl -s -D - -o /dev/null "http://localhost:$http_port/api/v1/projects")"
if [[ -n "$api_headers" ]] && ! grep -qi '^content-security-policy:' <<<"$api_headers"; then
  pass "/api/v1/projects -> qopt-api ($(head -n1 <<<"$api_headers" | tr -d '\r'))"
else
  fail "/api/v1/projects did not reach qopt-api"
fi

step "ingest a batch with a project key created through SQL"
key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
project_id="$(compose exec -T -e PGPASSWORD="$QOPT_DB_API_PASSWORD" postgres \
  psql -h 127.0.0.1 -U qopt_api -d qopt -tA -v ON_ERROR_STOP=1 -v key="$key" -v hint="${key: -4}" <<'SQL'
INSERT INTO project (name, token_sha256, token_hint)
VALUES ('stack-smoke', sha256(convert_to(:'key', 'UTF8')), :'hint') RETURNING id;
SQL
)"
project_id="$(head -n1 <<<"$project_id" | tr -d '[:space:]')"
if [[ "$project_id" =~ ^[0-9]+$ ]]; then pass "project $project_id created as qopt_api"; else fail "project insert: $project_id"; fi

now_ms=$(( $(date +%s) * 1000 ))
batch="$(cat <<JSON
{"protocolVersion":1,"appName":"stack-smoke","collectorVersion":"0.1.0","sentAtEpochMillis":$now_ms,
 "droppedEvents":0,"statements":[{"requestId":"smoke-1","endpoint":"GET /owners",
 "startedAtEpochMillis":$((now_ms - 500)),"durationNanos":412000,
 "sql":"select v1_0.pet_id,v1_0.id from visits v1_0 where v1_0.pet_id=?",
 "params":[{"index":1,"jdbcType":"INTEGER","isNull":false,"length":"NOT_APPLICABLE",
            "leadingWildcard":false,"trailingWildcard":false}],
 "location":{"className":"org.example.OwnerController","methodName":"find","lineNumber":112},
 "batchSize":1,"success":true}]}
JSON
)"
url="http://localhost:$http_port/api/v1/ingest/batches"
unauth="$(curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' --data-binary "$batch" "$url")"
if [[ "$unauth" == 401 ]]; then pass "without key: 401"; else fail "without key: $unauth"; fi
response="$(curl -s -w '\n%{http_code}' -H 'Content-Type: application/json' -H "Authorization: Bearer $key" \
  --data-binary "$batch" "$url")"
status="$(tail -n1 <<<"$response")"
if [[ "$status" == 202 ]]; then pass "with key: 202 $(head -n1 <<<"$response")"; else fail "with key: $response"; fi
stored="$(compose exec -T -e PGPASSWORD="$QOPT_DB_ADMIN_PASSWORD" postgres psql -h 127.0.0.1 -U app_admin -d qopt -tA \
  -c "select count(*) from ingest_batch where project_id = $project_id")"
if [[ "$stored" == 1 ]]; then pass "ingest_batch has the batch"; else fail "ingest_batch rows: $stored"; fi

analysed=0
for _ in $(seq 1 30); do
  analysed="$(compose exec -T -e PGPASSWORD="$QOPT_DB_ADMIN_PASSWORD" postgres psql -h 127.0.0.1 -U app_admin -d qopt \
    -tA -c "select count(*) from analysis_run where project_id = $project_id")"
  [[ "$analysed" -ge 1 ]] && break
  sleep 2
done
if [[ "$analysed" -ge 1 ]]; then
  pass "qopt-worker ran the analysis after ingest.batch-received (Kafka)"
else
  fail "no analysis_run for project $project_id after 60 s"
  compose logs --tail 40 qopt-worker || true
fi

step "idle memory after ${idle}s (docker stats --no-stream)"
sleep "$idle"
docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}\t{{.CPUPerc}}' \
  $(compose ps -q) | sed "s/${COMPOSE_PROJECT_NAME}-//"

step "result"
if [[ $failures -eq 0 ]]; then
  echo "all checks passed"
else
  echo "$failures check(s) failed"
  exit 1
fi
