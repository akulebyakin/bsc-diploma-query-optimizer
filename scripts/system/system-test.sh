#!/usr/bin/env bash
# System test of the platform (step B12, docs/testing/README.md "System test"): the production images on the Docker
# Compose stack, the SPA signed in through Keycloak, data from the real ingest endpoint and a real verification.
#   1. writes an env file with fresh secrets (scripts/docker/generate-env.sh) to a private temporary folder;
#   2. prepares the database copy: PostgreSQL 18.0 with the PetClinic tables and the seeded, downsized bench data
#      (qopt-worker/src/test/resources/petclinic/{schema,scale-data}.sql: 20,000 owners), saved with pg_dump -Fc into
#      the stack's snapshot folder;
#   3. starts docker-compose.yml under its own project name and ports and waits until qopt-migrate has exited 0 and
#      every other service is healthy;
#   4. runs the Playwright system test (qopt-web/e2e/system) against the reverse proxy;
#   5. on failure saves the service logs next to the Playwright report; tears the stack down (volumes included).
#
# Images: <QOPT_IMAGE_PREFIX>qopt-<module>:<QOPT_IMAGE_TAG> must exist (scripts/docker/build-images.sh).
# Environment (all optional):
#   QOPT_IMAGE_TAG     image tag (default: git rev-parse --short=12 HEAD, with -dirty if the tree is dirty)
#   QOPT_IMAGE_PREFIX  image name prefix (default: none)
#   SYSTEM_PORT_BASE   host ports base+0 (proxy), +1 (Keycloak), +2 (PostgreSQL); default 28088; when one of them
#                      is taken, the next block of 1000 is tried (up to four times)
#   WAIT_SECONDS       how long to wait for health (default 600)
#   KEEP=1             leave the stack running afterwards (prints how to stop it)
#   LOG_DIR            where to save the service logs on failure (default qopt-web/test-results/system-logs)
#   QOPT_PLAYWRIGHT    command that runs the Playwright CLI (default npx playwright; CI on the self-hosted runner:
#                      scripts/ci/playwright-docker.sh)
# Arguments are passed to Playwright (e.g. --headed, --grep). Exit code: that of Playwright, 1 when the stack fails.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

for tool in docker openssl npx; do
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
# a port is taken when something answers on it or a container publishes it (Docker refuses to bind it then, even
# when the container that holds it is a leftover of another run); try the next block of 1000 until three are free
port_taken() {
  (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null && return 0
  [[ -n "$(docker ps -aq --filter "publish=$1")" ]]
}
base="${SYSTEM_PORT_BASE:-28088}"
for _ in 1 2 3 4 5; do
  if ! port_taken "$base" && ! port_taken $((base + 1)) && ! port_taken $((base + 2)); then break; fi
  echo "a port of $base-$((base + 2)) is taken, trying $((base + 1000))" >&2
  base=$((base + 1000))
done
if port_taken "$base" || port_taken $((base + 1)) || port_taken $((base + 2)); then
  echo "no free block of three host ports found (last tried $base)" >&2; exit 1
fi
http_port=$base; kc_port=$((base + 1)); db_port=$((base + 2))
wait_seconds="${WAIT_SECONDS:-600}"
log_dir="${LOG_DIR:-$ROOT/qopt-web/test-results/system-logs}"
export COMPOSE_PROJECT_NAME="qopt-system-$$"

work="$(mktemp -d)"
chmod 700 "$work"
env_file="$work/.env"
snapshots="$work/snapshots"
mkdir "$snapshots"
# the services run as uid 10001 and read the folder and the dump
chmod 755 "$work" "$snapshots"
snapshot_file=petclinic-20000-owners.dump
seed_db="qopt-system-seed-$$"

step() { printf '\n== %s\n' "$1"; }
compose() { docker compose --env-file "$env_file" -f docker-compose.yml "$@"; }

teardown() {
  local code=$?
  docker rm -f "$seed_db" >/dev/null 2>&1 || true
  if [[ $code -ne 0 && -f "$env_file" ]]; then
    mkdir -p "$log_dir"
    compose ps -a > "$log_dir/compose-ps.txt" 2>&1 || true
    for service in $(compose config --services 2>/dev/null); do
      compose logs --no-color "$service" > "$log_dir/$service.log" 2>&1 || true
    done
    echo "service logs saved in $log_dir"
  fi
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

# A run that was stopped (a cancelled job, a killed runner) never reaches teardown and leaves its stack holding this
# port block; the next run then fails with "port is already allocated". The block belongs to this runner, which runs
# one job at a time, so a system-test stack that still publishes one of its ports is stale and is removed.
step "remove stale system-test stacks on ports $http_port, $kc_port, $db_port"
for port in "$http_port" "$kc_port" "$db_port"; do
  for container in $(docker ps -q --filter "publish=$port"); do
    project="$(docker inspect -f '{{ index .Config.Labels "com.docker.compose.project" }}' "$container")"
    if [[ "$project" != qopt-system-* ]]; then
      echo "port $port is held by container $container (project '${project:-none}'), not by a system-test stack" >&2
      exit 1
    fi
    echo "removing stale stack $project"
    docker ps -aq --filter "label=com.docker.compose.project=$project" | xargs -r docker rm -f >/dev/null
    docker volume ls -q --filter "label=com.docker.compose.project=$project" | xargs -r docker volume rm >/dev/null
    docker network ls -q --filter "label=com.docker.compose.project=$project" | xargs -r docker network rm >/dev/null
  done
done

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
  echo "QOPT_SNAPSHOT_HOST_DIR=$snapshots"
} > "$env_file"
chmod 600 "$env_file"
set -a
# shellcheck disable=SC1090 # the env file is generated above
. "$env_file"
set +a
echo "project $COMPOSE_PROJECT_NAME, images tag $tag, http://localhost:$http_port"

step "images"
for module in qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web; do
  docker image inspect "${prefix}${module}:${tag}" >/dev/null 2>&1 \
    || { echo "${prefix}${module}:${tag} not found (build with scripts/docker/build-images.sh)" >&2; exit 1; }
done
echo "all five images present"

step "database copy from the PetClinic bench data (pg_dump -Fc, PostgreSQL 18.0)"
seed_password="$(openssl rand -hex 16)"
docker run -d --name "$seed_db" -e POSTGRES_PASSWORD="$seed_password" -e POSTGRES_DB=petclinic postgres:18.0 >/dev/null
# TCP on 127.0.0.1 answers only once the server after initialisation runs (the init server listens on the socket)
until docker exec "$seed_db" pg_isready -h 127.0.0.1 -U postgres -d petclinic -q 2>/dev/null; do sleep 1; done
cat qopt-worker/src/test/resources/petclinic/schema.sql qopt-worker/src/test/resources/petclinic/scale-data.sql \
  | docker exec -i "$seed_db" psql -q -U postgres -d petclinic -v ON_ERROR_STOP=1 >/dev/null
docker exec "$seed_db" pg_dump -Fc -U postgres -d petclinic > "$snapshots/$snapshot_file"
docker rm -f "$seed_db" >/dev/null
chmod 644 "$snapshots/$snapshot_file"
echo "$snapshot_file: $(docker run --rm -v "$snapshots:/s:ro" postgres:18.0 pg_restore -l "/s/$snapshot_file" \
  | grep -c 'TABLE DATA') tables with data, $(du -h "$snapshots/$snapshot_file" | cut -f1)"

step "start (docker compose up -d, no build)"
compose up -d --no-build --quiet-pull 2>&1 | tail -n 5
mapfile -t services < <(compose config --services)
deadline=$((SECONDS + wait_seconds))
while :; do
  pending=()
  for service in "${services[@]}"; do
    id="$(compose ps -aq "$service")"
    if [[ -z "$id" ]]; then pending+=("$service:absent"); continue; fi
    if [[ "$service" == qopt-migrate ]]; then
      state="$(docker inspect -f '{{.State.Status}} {{.State.ExitCode}}' "$id")"
      [[ "$state" == "exited 0" ]] && continue
      if [[ "$state" == exited* ]]; then echo "qopt-migrate exited with code ${state#exited }" >&2; exit 1; fi
      pending+=("$service:$state"); continue
    fi
    health="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} {{.State.Status}}' "$id")"
    [[ "$health" == "healthy running" ]] || pending+=("$service:${health// /,}")
  done
  [[ ${#pending[@]} -eq 0 ]] && break
  if (( SECONDS > deadline )); then echo "not healthy after ${wait_seconds}s: ${pending[*]}" >&2; exit 1; fi
  sleep 5
done
echo "qopt-migrate exited 0; ${#services[@]} services up"

step "Playwright system test (qopt-web/e2e/system)"
cd qopt-web
QOPT_SYSTEM_URL="http://localhost:$http_port" \
QOPT_SYSTEM_SNAPSHOT="$snapshot_file" \
QOPT_ADMIN_USER="$QOPT_ADMIN_USER" \
QOPT_ADMIN_PASSWORD="$QOPT_ADMIN_PASSWORD" \
  ${QOPT_PLAYWRIGHT:-npx playwright} test --config e2e/system/playwright.config.ts "$@"
