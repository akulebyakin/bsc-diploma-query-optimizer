#!/usr/bin/env bash
# API test with Newman on the local Docker Compose stack (docs/testing/qa/08-tools.md, docs/testing/api/README.md).
#   1. writes an env file with fresh secrets to a private temporary folder and the database copy of the system test
#      (PetClinic tables, 20,000 owners, pg_dump -Fc) into the stack's copy folder (as scripts/testing/load/run.sh);
#   2. starts docker-compose.yml under its own project name and ports and waits until qopt-migrate has exited 0 and
#      every other service is healthy;
#   3. seeds through SQL what only an administrator could do: the platform account of the client qopt-scripts
#      (DEVELOPER, DBA) and one project with its key (as run.sh); everything else goes through the API in the
#      collection (copy, batches, analysis, verification);
#   4. runs docs/testing/api/qopt-api.postman_collection.json with Newman and writes a summary without headers,
#      bodies or tokens to docs/testing/qa/metrics/newman-cycle-<CYCLE>.json;
#   5. tears the stack down (volumes included) unless KEEP=1.
#
# Images: qopt-<module>:<QOPT_IMAGE_TAG> must exist (scripts/docker/build-images.sh).
# Environment (all optional): CYCLE (default 2), QOPT_IMAGE_TAG (default: git rev-parse --short=12 HEAD, -dirty when
# the tree has changes), NEWMAN_PORT_BASE (default 48088: proxy, +1 Keycloak, +2 PostgreSQL), WAIT_SECONDS (600),
# NEWMAN_VERSION (6.2.1), KEEP=1.
# Exit code: that of Newman (1 when an assertion failed), 1 when the stack fails.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
cd "$ROOT"
for tool in docker openssl curl jq python3 npx; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done

cycle="${CYCLE:-2}"
newman_version="${NEWMAN_VERSION:-6.2.1}"
commit_line="$(git rev-parse HEAD)"
[[ -z "$(git status --porcelain)" ]] || commit_line+=" (working tree with changes)"
tag="${QOPT_IMAGE_TAG:-}"
if [[ -z "$tag" ]]; then
  tag="$(git rev-parse --short=12 HEAD)"
  if [[ -n "$(git status --porcelain)" ]]; then tag="${tag}-dirty"; fi
fi
base="${NEWMAN_PORT_BASE:-48088}"
http_port=$base; kc_port=$((base + 1)); db_port=$((base + 2))
wait_seconds="${WAIT_SECONDS:-600}"
out="$ROOT/docs/testing/qa/metrics/newman-cycle-${cycle}.json"
export COMPOSE_PROJECT_NAME="qopt-newman-$$"

work="$(mktemp -d)"
chmod 700 "$work"
env_file="$work/.env"
# The copy folder lives on the Docker host and is written by containers only: under colima the Mac's $HOME is shared
# with mode 750, so the services (uid 10001) could not read a dump written there, and /var/folders is not shared.
snapshots="/var/tmp/qopt-newman-$$"
snapshot_file=petclinic-20000-owners.dump
seed_db="qopt-newman-seed-$$"
scripts_email="newman-scripts@example.org"

step() { printf '\n== %s\n' "$1"; }
compose() { docker compose --env-file "$env_file" -f docker-compose.yml "$@"; }
psql_as() { # role password: runs stdin in the platform database
  compose exec -T -e PGPASSWORD="$2" postgres psql -h 127.0.0.1 -U "$1" -d qopt -tA -v ON_ERROR_STOP=1 "${@:3}"
}

teardown() {
  local code=$?
  docker rm -f "$seed_db" >/dev/null 2>&1 || true
  if [[ "${KEEP:-0}" == 1 ]]; then
    echo "copy folder on the Docker host: $snapshots"
    echo "KEEP=1: stack left running; project $COMPOSE_PROJECT_NAME, env file $env_file"
    echo "  stop with: COMPOSE_PROJECT_NAME=$COMPOSE_PROJECT_NAME docker compose --env-file $env_file -f docker-compose.yml down -v"
    exit "$code"
  fi
  if [[ $code -ne 0 && -f "$env_file" ]]; then
    for service in $(compose config --services 2>/dev/null); do
      compose logs --no-color --tail 100 "$service" > "$work/$service.log" 2>&1 || true
    done
    echo "service logs in $work (not removed)"
  fi
  step "tear down"
  compose down -v --remove-orphans >/dev/null 2>&1 || true
  docker run --rm -v /var/tmp:/t postgres:18.0 rm -rf "/t/qopt-newman-$$" >/dev/null 2>&1 || true
  [[ $code -eq 0 ]] && rm -rf "$work"
  exit "$code"
}
trap teardown EXIT

step "env file with generated secrets"
{
  scripts/docker/generate-env.sh
  echo "QOPT_IMAGE_TAG=$tag"
  echo "QOPT_IMAGE_PREFIX="
  echo "QOPT_HTTP_PORT=$http_port"
  echo "QOPT_PUBLIC_URL=http://localhost:$http_port"
  echo "KC_HTTP_PORT=$kc_port"
  echo "KC_HOSTNAME=http://localhost:$kc_port"
  echo "QOPT_DB_HOST_PORT=$db_port"
  echo "QOPT_SNAPSHOT_HOST_DIR=$snapshots"
  echo "QOPT_SCRIPTS_ACCOUNT_EMAIL=$scripts_email"
} > "$env_file"
chmod 600 "$env_file"
set -a
# shellcheck disable=SC1090 # generated above
. "$env_file"
set +a

step "images (tag $tag)"
for module in qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web; do
  docker image inspect "${module}:${tag}" >/dev/null 2>&1 \
    || { echo "${module}:${tag} not found (build with scripts/docker/build-images.sh)" >&2; exit 1; }
done

step "database copy from the PetClinic bench data (pg_dump -Fc into $snapshots on the Docker host)"
seed_password="$(openssl rand -hex 16)"
docker run -d --name "$seed_db" -e POSTGRES_PASSWORD="$seed_password" -e POSTGRES_DB=petclinic postgres:18.0 >/dev/null
until docker exec "$seed_db" pg_isready -h 127.0.0.1 -U postgres -d petclinic -q 2>/dev/null; do sleep 1; done
cat qopt-worker/src/test/resources/petclinic/schema.sql qopt-worker/src/test/resources/petclinic/scale-data.sql \
  | docker exec -i "$seed_db" psql -q -U postgres -d petclinic -v ON_ERROR_STOP=1 >/dev/null
docker run --rm --network "container:$seed_db" -e PGPASSWORD="$seed_password" -v "$snapshots:/dst" postgres:18.0 \
  sh -c "pg_dump -h 127.0.0.1 -U postgres -Fc -f /dst/$snapshot_file petclinic && chmod 755 /dst && chmod 644 /dst/$snapshot_file"
docker rm -f "$seed_db" >/dev/null

step "start (docker compose up -d, no build)"
compose up -d --no-build --quiet-pull 2>&1 | tail -n 5
services=()
while IFS= read -r s; do services+=("$s"); done < <(compose config --services)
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
    [[ "$health" == "healthy running" || "$health" == "none running" ]] || pending+=("$service:${health// /,}")
  done
  [[ ${#pending[@]} -eq 0 ]] && break
  if (( SECONDS > deadline )); then echo "not healthy after ${wait_seconds}s: ${pending[*]}" >&2; exit 1; fi
  sleep 5
done
echo "qopt-migrate exited 0; ${#services[@]} services up"

step "seed: scripts account and one project with its key (SQL, as run.sh)"
psql_as app_admin "$QOPT_DB_ADMIN_PASSWORD" -v email="$scripts_email" >/dev/null <<'SQL'
INSERT INTO user_account (email, full_name) VALUES (:'email', 'Newman Scripts');
INSERT INTO user_role (user_id, role_code)
SELECT id, r FROM user_account, unnest(ARRAY['DEVELOPER', 'DBA']) AS r WHERE email = :'email';
SQL
key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
project="$(psql_as qopt_api "$QOPT_DB_API_PASSWORD" -v key="$key" -v hint="${key: -4}" -v name="newman-$$" <<'SQL' | head -n1 | tr -d '[:space:]'
INSERT INTO project (name, token_sha256, token_hint)
VALUES (:'name', sha256(convert_to(:'key', 'UTF8')), :'hint') RETURNING id;
SQL
)"
echo "project $project"

step "Newman $newman_version"
started="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
set +e
npx --yes "newman@$newman_version" run docs/testing/api/qopt-api.postman_collection.json \
  -e docs/testing/api/qopt-compose.postman_environment.json \
  --env-var "baseUrl=http://localhost:$http_port" \
  --env-var "tokenUrl=http://localhost:$kc_port/realms/qopt/protocol/openid-connect/token" \
  --env-var "scriptsClientSecret=$QOPT_SCRIPTS_CLIENT_SECRET" \
  --env-var "ingestKey=$key" --env-var "projectId=$project" --env-var "runId=$$" \
  --reporters cli,json --reporter-json-export "$work/newman.json" --color off
code=$?
set -e
python3 scripts/testing/api/newman-summary.py "$work/newman.json" "$out" \
  --commit "$commit_line" --images "$tag" --started "$started" --newman "$newman_version"
rm -f "$work/newman.json"
echo "summary: ${out#"$ROOT"/}"
exit "$code"
