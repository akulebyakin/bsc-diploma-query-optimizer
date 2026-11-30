#!/usr/bin/env bash
# Load and stress test of the platform on the local Docker Compose stack (step B17 of
# docs/backend/implementation-plan.md; results and method in docs/testing/load/README.md). Not part of CI.
#   1. writes an env file with fresh secrets (scripts/docker/generate-env.sh) to a private temporary folder; sets the
#      platform account of the client qopt-scripts and the virtual-thread switch of qopt-api and qopt-ingest;
#   2. prepares the database copy of the system test (PetClinic tables, 20,000 owners, pg_dump -Fc);
#   3. starts docker-compose.yml (and docker-compose.observability.yml with OBSERVABILITY=1) under its own project
#      name and ports and waits until qopt-migrate has exited 0 and every other service is healthy;
#   4. seeds through SQL and the API: the scripts account (DEVELOPER, DBA), two projects with keys created through SQL
#      (one read, one written by the ingest phases), the copy registered, the PetClinic batches of the system test
#      ingested, the analysis awaited (3 problems), one verification of the count statement run to a final status;
#   5. runs the k6 phases (grafana/k6 in Docker, host network) and saves per phase the k6 output, the summary
#      (JSON), for the stress phases the time series (CSV) and the break-point analysis, and `docker stats` after the
#      phase; between phases it waits until the services are idle;
#   6. tears the stack down (volumes included) unless KEEP=1.
#
# Images: <QOPT_IMAGE_PREFIX>qopt-<module>:<QOPT_IMAGE_TAG> must exist (scripts/docker/build-images.sh).
# Environment (all optional):
#   VIRTUAL_THREADS    on (default) or off: spring.threads.virtual.enabled of qopt-api and qopt-ingest
#   PHASES             default "reads ingest stress-reads stress-ingest"
#   OBSERVABILITY=1    also start Prometheus (port base+3) and Grafana (base+4, user admin, password in the env file)
#   PAUSE_BEFORE_DOWN  seconds to keep the stack after the last phase (e.g. for Grafana screenshots); default 0
#   EXTRA_COMPOSE_FILE a compose file merged after the others (e.g. other JVM options for an experiment)
#   OUT_DIR            default docs/testing/load/results/<UTC time>-vt-<on|off>
#   QOPT_IMAGE_TAG     image tag (default: git rev-parse --short=12 HEAD, with -dirty if the tree is dirty)
#   QOPT_IMAGE_PREFIX  image name prefix (default: none)
#   LOAD_PORT_BASE     host ports base+0 (proxy), +1 (Keycloak), +2 (PostgreSQL); default 38088
#   WAIT_SECONDS       how long to wait for health (default 600)
#   KEEP=1             leave the stack running afterwards (prints how to stop it)
#   LOAD_VUS, LOAD_SECONDS, STRESS_STEP, STRESS_STEP_SECONDS, STRESS_MAX_VUS: profiles (scripts/testing/load/profiles.js)
# Exit code: 0 when every load phase passed its guards (a stress phase is expected to break them), 1 otherwise.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
cd "$ROOT"

K6_IMAGE="grafana/k6:1.0.0"
for tool in docker openssl curl jq python3; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done

# before anything is written to the results folder
commit_line="$(git rev-parse HEAD)"
[[ -z "$(git status --porcelain)" ]] || commit_line+=" (working tree with changes)"
mode="${VIRTUAL_THREADS:-on}"
case "$mode" in on) vt=true ;; off) vt=false ;; *) echo "VIRTUAL_THREADS must be on or off" >&2; exit 2 ;; esac
read -r -a phases <<<"${PHASES:-reads ingest stress-reads stress-ingest}"
# same tag as scripts/docker/build-images.sh; an if-block, because a failing [[ ]] in $( ) would stop set -e on a clean tree
tag="${QOPT_IMAGE_TAG:-}"
if [[ -z "$tag" ]]; then
  tag="$(git rev-parse --short=12 HEAD)"
  if [[ -n "$(git status --porcelain)" ]]; then
    tag="${tag}-dirty"
  fi
fi
prefix="${QOPT_IMAGE_PREFIX:-}"
base="${LOAD_PORT_BASE:-38088}"
http_port=$base; kc_port=$((base + 1)); db_port=$((base + 2)); prom_port=$((base + 3)); grafana_port=$((base + 4))
wait_seconds="${WAIT_SECONDS:-600}"
stamp="$(date -u +%Y-%m-%dT%H%MZ)"
out="${OUT_DIR:-$ROOT/docs/testing/load/results/${stamp}-vt-${mode}}"
mkdir -p "$out"
export COMPOSE_PROJECT_NAME="qopt-load-$$"

work="$(mktemp -d)"
chmod 755 "$work"
env_file="$work/.env"
snapshots="$work/snapshots"
mkdir "$snapshots"
chmod 755 "$snapshots"
snapshot_file=petclinic-20000-owners.dump
seed_db="qopt-load-seed-$$"
scripts_email="load-scripts@example.org"

step() { printf '\n== %s\n' "$1"; }
files=(-f docker-compose.yml)
[[ "${OBSERVABILITY:-0}" == 1 ]] && files+=(-f docker-compose.observability.yml)
[[ -n "${EXTRA_COMPOSE_FILE:-}" ]] && files+=(-f "$EXTRA_COMPOSE_FILE")
compose() { docker compose --env-file "$env_file" "${files[@]}" "$@"; }
psql_as() { # role password-variable: runs stdin in the platform database
  compose exec -T -e PGPASSWORD="$2" postgres psql -h 127.0.0.1 -U "$1" -d qopt -tA -v ON_ERROR_STOP=1 "${@:3}"
}

# shellcheck disable=SC2317 # called by the EXIT trap
teardown() {
  local code=$?
  docker rm -f "$seed_db" >/dev/null 2>&1 || true
  if [[ -n "${events_pid:-}" ]]; then
    kill "$events_pid" 2>/dev/null || true
    while read -r nanos rest; do
      echo "$(date -u -d "@${nanos:0:10}" +%Y-%m-%dT%H:%M:%SZ) $rest"
    done < "$work/events.txt" > "$out/container-events.txt"
  fi
  if [[ -f "$env_file" ]]; then
    compose ps -a > "$out/compose-ps.txt" 2>&1 || true
    if [[ $code -ne 0 ]]; then
      for service in $(compose config --services 2>/dev/null); do
        compose logs --no-color --tail 200 "$service" > "$work/$service.log" 2>&1 || true
      done
      echo "last service logs in $work (not removed)"
    fi
  fi
  if [[ "${KEEP:-0}" == 1 ]]; then
    echo "KEEP=1: stack left running; project $COMPOSE_PROJECT_NAME, env file $env_file"
    echo "  stop with: COMPOSE_PROJECT_NAME=$COMPOSE_PROJECT_NAME docker compose --env-file $env_file ${files[*]} down -v"
    exit "$code"
  fi
  step "tear down"
  compose down -v --remove-orphans >/dev/null 2>&1 || true
  [[ $code -eq 0 ]] && rm -rf "$work"
  exit "$code"
}
trap teardown EXIT

step "env file with generated secrets (virtual threads $mode)"
echo "load-test-placeholder" > "$work/telegram-token"
chmod 444 "$work/telegram-token"
{
  # placeholders: Alertmanager needs a chat ID and a token file; nothing can be sent without a real token
  TELEGRAM_CHAT_ID=1 TELEGRAM_BOT_TOKEN_FILE="$work/telegram-token" scripts/docker/generate-env.sh
  echo "QOPT_IMAGE_TAG=$tag"
  echo "QOPT_IMAGE_PREFIX=$prefix"
  echo "QOPT_HTTP_PORT=$http_port"
  echo "QOPT_PUBLIC_URL=http://localhost:$http_port"
  echo "KC_HTTP_PORT=$kc_port"
  echo "KC_HOSTNAME=http://localhost:$kc_port"
  echo "QOPT_DB_HOST_PORT=$db_port"
  echo "QOPT_SNAPSHOT_HOST_DIR=$snapshots"
  echo "QOPT_SCRIPTS_ACCOUNT_EMAIL=$scripts_email"
  echo "QOPT_API_VIRTUAL_THREADS=$vt"
  echo "QOPT_INGEST_VIRTUAL_THREADS=$vt"
  echo "PROMETHEUS_PORT=$prom_port"
  echo "GRAFANA_PORT=$grafana_port"
  echo "GRAFANA_ROOT_URL=http://localhost:$grafana_port/"
  echo "KEYCLOAK_PUBLIC_URL=http://localhost:$kc_port"
  echo "ALERTMANAGER_PORT=$((base + 5))"
} > "$env_file"
chmod 600 "$env_file"
set -a
# shellcheck disable=SC1090 # generated above
. "$env_file"
set +a
echo "project $COMPOSE_PROJECT_NAME, images tag $tag, http://localhost:$http_port, results in ${out#"$ROOT"/}"

step "images"
for module in qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web; do
  docker image inspect "${prefix}${module}:${tag}" >/dev/null 2>&1 \
    || { echo "${prefix}${module}:${tag} not found (build with scripts/docker/build-images.sh)" >&2; exit 1; }
done
docker image inspect "$K6_IMAGE" >/dev/null 2>&1 || docker pull -q "$K6_IMAGE"

step "database copy from the PetClinic bench data (as scripts/system/system-test.sh)"
seed_password="$(openssl rand -hex 16)"
docker run -d --name "$seed_db" -e POSTGRES_PASSWORD="$seed_password" -e POSTGRES_DB=petclinic postgres:18.0 >/dev/null
until docker exec "$seed_db" pg_isready -h 127.0.0.1 -U postgres -d petclinic -q 2>/dev/null; do sleep 1; done
cat qopt-worker/src/test/resources/petclinic/schema.sql qopt-worker/src/test/resources/petclinic/scale-data.sql \
  | docker exec -i "$seed_db" psql -q -U postgres -d petclinic -v ON_ERROR_STOP=1 >/dev/null
docker exec "$seed_db" pg_dump -Fc -U postgres -d petclinic > "$snapshots/$snapshot_file"
docker rm -f "$seed_db" >/dev/null
chmod 644 "$snapshots/$snapshot_file"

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
    [[ "$health" == "healthy running" || "$health" == "none running" ]] || pending+=("$service:${health// /,}")
  done
  [[ ${#pending[@]} -eq 0 ]] && break
  if (( SECONDS > deadline )); then echo "not healthy after ${wait_seconds}s: ${pending[*]}" >&2; exit 1; fi
  sleep 5
done
echo "qopt-migrate exited 0; ${#services[@]} services up"
# container exits and kills by the kernel's out-of-memory handler from now on (memory limits of the containers)
docker events --filter "label=com.docker.compose.project=$COMPOSE_PROJECT_NAME" --filter event=oom --filter event=die \
  --format '{{.TimeNano}} {{.Action}} {{index .Actor.Attributes "com.docker.compose.service"}} exit={{index .Actor.Attributes "exitCode"}}' \
  > "$work/events.txt" &
events_pid=$!
vt_api="$(compose exec -T qopt-api printenv QOPT_VIRTUAL_THREADS)"
vt_ingest="$(compose exec -T qopt-ingest printenv QOPT_VIRTUAL_THREADS)"
echo "QOPT_VIRTUAL_THREADS: qopt-api=$vt_api qopt-ingest=$vt_ingest"

step "seed: scripts account, projects and keys through SQL"
psql_as app_admin "$QOPT_DB_ADMIN_PASSWORD" -v email="$scripts_email" >/dev/null <<'SQL'
INSERT INTO user_account (email, full_name) VALUES (:'email', 'Load Test Scripts');
INSERT INTO user_role (user_id, role_code)
SELECT id, r FROM user_account, unnest(ARRAY['DEVELOPER', 'DBA']) AS r WHERE email = :'email';
SQL
new_project() { # name -> "id key"
  local key id
  key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
  id="$(psql_as qopt_api "$QOPT_DB_API_PASSWORD" -v key="$key" -v hint="${key: -4}" -v name="$1" <<'SQL'
INSERT INTO project (name, token_sha256, token_hint)
VALUES (:'name', sha256(convert_to(:'key', 'UTF8')), :'hint') RETURNING id;
SQL
)"
  echo "$(head -n1 <<<"$id" | tr -d '[:space:]') $key"
}
read -r read_project read_key <<<"$(new_project load-read)"
read -r ingest_project ingest_key <<<"$(new_project load-ingest)"
echo "projects: load-read $read_project, load-ingest $ingest_project (keys created through SQL as qopt_api)"

api="http://localhost:$http_port/api/v1"
token_url="http://localhost:$kc_port/realms/qopt/protocol/openid-connect/token"
token() {
  curl -fsS "$token_url" -d grant_type=client_credentials -d client_id=qopt-scripts \
    --data-urlencode "client_secret=$QOPT_SCRIPTS_CLIENT_SECRET" | jq -r .access_token
}
call() { # method path [json]
  local args=(-fsS -X "$1" -H "Authorization: Bearer $(token)" -H 'Accept: application/json')
  [[ $# -ge 3 ]] && args+=(-H 'Content-Type: application/json' --data-binary "$3")
  curl "${args[@]}" "$api$2"
}

step "seed: database copy, PetClinic batches, analysis, one verification (through the API)"
call POST "/projects/$read_project/snapshots" "{\"fileName\":\"$snapshot_file\"}" | jq -c '{id, name}'
mkdir -p "$work/k6"
cp scripts/testing/load/*.js "$work/k6/"
# the four batches of lib.js, sent by k6 itself so that seed and load use the same statements
docker run --rm --network host -u "$(id -u):$(id -g)" -v "$work/k6:/scripts:ro" \
  -e BASE_URL="http://localhost:$http_port" -e INGEST_KEY="$read_key" -e K6_NO_USAGE_REPORT=true \
  "$K6_IMAGE" run -q --include-system-env-vars /scripts/seed.js
echo "4 batches ingested into project $read_project"
problems=0
for _ in $(seq 1 90); do
  problems="$(call GET "/projects/$read_project/analyses/latest" 2>/dev/null | jq -r '.problemsDetected // 0' || echo 0)"
  [[ "$problems" -ge 3 ]] && break
  sleep 2
done
[[ "$problems" -ge 3 ]] || { echo "analysis found $problems problems, expected 3" >&2; exit 1; }
echo "latest analysis: $problems problems"
count_problem=""
for id in $(call GET "/projects/$read_project/problems?type=FULL_SCAN" | jq -r '.items[].id'); do
  detail="$(call GET "/problems/$id")"
  if jq -e '.query | startswith("select count(")' <<<"$detail" >/dev/null; then
    count_problem="$id"; suggestion="$(jq -r '.suggestions[0].id' <<<"$detail")"
  fi
done
[[ -n "$count_problem" ]] || { echo "no full scan of the owner count statement" >&2; exit 1; }
options="$(call GET "/suggestions/$suggestion/verification-options")"
workload="$(jq -r '[.workloads[] | select(.requests > 0)][0].id' <<<"$options")"
snapshot_id="$(jq -r '.snapshots[0].id' <<<"$options")"
verification="$(call POST "/suggestions/$suggestion/verifications" \
  "$(jq -cn --argjson s "$snapshot_id" --arg w "$workload" '{snapshotId: $s, workloadId: $w, repetitions: 10}')" \
  | jq -r .id)"
status=QUEUED
for _ in $(seq 1 120); do
  status="$(call GET "/verifications/$verification" | jq -r .status)"
  [[ "$status" =~ ^(DONE|FAILED|REFUSED|CANCELLED)$ ]] && break
  sleep 5
done
echo "verification $verification of suggestion $suggestion (workload $workload): $status"
for name in problems suggestions verifications; do
  echo "GET /projects/$read_project/$name: $(call GET "/projects/$read_project/$name" | jq '.items | length') items"
done | tee "$out/seed.txt"

# ------------------------------------------------------------------------------------------------------- phases
idle() { # waits until qopt-api, qopt-ingest, qopt-worker and postgres use less than 5 % CPU each (at most 120 s)
  for _ in $(seq 1 24); do
    mapfile -t ids < <(compose ps -q qopt-api qopt-ingest qopt-worker postgres)
    busy="$(docker stats --no-stream --format '{{.Name}} {{.CPUPerc}}' "${ids[@]}" \
      | awk '{gsub("%","",$2); if ($2 > 5) print $1}')"
    [[ -z "$busy" ]] && return 0
    sleep 5
  done
  echo "still busy after 120 s: $busy"
}

k6_run() { # phase script profile
  local phase=$1 script=$2 profile=$3 extra=()
  [[ "$profile" == stress ]] && extra=(--out "csv=/out/$phase-series.csv.gz")
  docker run --rm --network host -u "$(id -u):$(id -g)" \
    -v "$work/k6:/scripts:ro" -v "$out:/out" \
    -e BASE_URL="http://localhost:$http_port" -e TOKEN_URL="$token_url" \
    -e SCRIPTS_CLIENT_SECRET="$QOPT_SCRIPTS_CLIENT_SECRET" -e PROJECT_ID="$read_project" -e INGEST_KEY="$ingest_key" \
    -e PROFILE="$profile" -e LOAD_VUS -e LOAD_SECONDS -e STRESS_STEP -e STRESS_STEP_SECONDS -e STRESS_MAX_VUS \
    -e K6_NO_USAGE_REPORT=true \
    "$K6_IMAGE" run --include-system-env-vars --summary-export "/out/$phase-summary.json" "${extra[@]}" "/scripts/$script" \
    > "$work/$phase-k6-output.txt" 2>&1
  local code=$?
  # the summary keeps the measurements only: setup_data holds the access token that setup() fetched (secret-scan)
  if [[ -f "$out/$phase-summary.json" ]]; then
    jq 'del(.setup_data)' "$out/$phase-summary.json" > "$work/$phase-summary.json" \
      && mv "$work/$phase-summary.json" "$out/$phase-summary.json"
  fi
  # one line per kind of warning (k6 logs every failed request), with digits masked, instead of thousands of lines
  {
    grep -v 'level=warning' "$work/$phase-k6-output.txt"
    echo
    echo "warnings of k6 by kind (digits replaced by N):"
    grep 'level=warning' "$work/$phase-k6-output.txt" | sed -e 's/^.*msg="//' -e 's/"[^"]*$//' -e 's/[0-9]\+/N/g' \
      | sort | uniq -c | sort -rn
  } > "$out/$phase-k6-output.txt"
  return $code
}

result=0
{
  echo "date_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "commit=$commit_line"
  echo "images_tag=$tag"
  for module in qopt-api qopt-ingest qopt-worker; do
    echo "image_${module}=$(docker image inspect -f '{{.Id}}' "${prefix}${module}:${tag}")"
  done
  echo "k6_image=$K6_IMAGE"
  echo "virtual_threads=$mode (qopt-api $vt_api, qopt-ingest $vt_ingest)"
  echo "compose_files=${files[*]}"
  echo "java_tool_options_qopt_api=$(compose exec -T qopt-api printenv JAVA_TOOL_OPTIONS)"
  echo "phases=${phases[*]}"
  echo "host_cpus=$(nproc) host_memory=$(free -g | awk '/Mem:/ {print $2 " GiB"}') kernel=$(uname -r)"
  echo "cpu_model=$(grep -m1 'model name' /proc/cpuinfo | cut -d: -f2- | sed 's/^ //')"
  echo "docker=$(docker version -f '{{.Server.Version}}')"
  echo "read_project=$read_project ingest_project=$ingest_project verification=$verification ($status)"
} > "$out/setup.txt"
for phase in "${phases[@]}"; do
  idle
  case "$phase" in
    reads) script=api-reads.js profile=load ;;
    ingest) script=ingest.js profile=load ;;
    stress-reads) script=api-reads.js profile=stress ;;
    stress-ingest) script=ingest.js profile=stress ;;
    *) echo "unknown phase $phase" >&2; exit 2 ;;
  esac
  step "k6 phase $phase ($script, profile $profile), $(date -u +%H:%M:%S) UTC"
  echo "$phase start $(date -u +%Y-%m-%dT%H:%M:%SZ)" >> "$out/setup.txt"
  set +e
  k6_run "$phase" "$script" "$profile"
  code=$?
  set -e
  echo "$phase end $(date -u +%Y-%m-%dT%H:%M:%SZ) k6_exit=$code" >> "$out/setup.txt"
  mapfile -t ids < <(compose ps -q)
  docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}\t{{.CPUPerc}}' "${ids[@]}" \
    | sed "s/${COMPOSE_PROJECT_NAME}-//" > "$out/$phase-docker-stats.txt"
  # restarts and kills by the kernel's out-of-memory handler (memory limit of the container) during the phase
  for service in qopt-api qopt-ingest qopt-worker keycloak proxy postgres kafka redis; do
    docker inspect -f "$service restarts={{.RestartCount}} oom_killed={{.State.OOMKilled}} started={{.State.StartedAt}}" \
      "$(compose ps -q "$service")"
  done > "$out/$phase-containers.txt"
  grep -v 'restarts=0 oom_killed=false' "$out/$phase-containers.txt" || true
  tail -n 40 "$out/$phase-k6-output.txt"
  echo "k6 exit status $code (99 = a guard was crossed)"
  if [[ "$profile" == stress ]]; then
    python3 scripts/testing/load/analyze-stress.py "$out/$phase-series.csv.gz" "${STRESS_STEP_SECONDS:-20}" \
      | tee "$out/$phase-breakpoint.md"
  elif [[ $code -ne 0 ]]; then
    result=1
  fi
done
python3 scripts/testing/load/summarize.py "$out" | tee "$out/tables.md"

if [[ "${OBSERVABILITY:-0}" == 1 ]]; then
  step "Prometheus targets and Grafana screenshots"
  curl -fsS "http://localhost:$prom_port/api/v1/targets" \
    | jq -r '.data.activeTargets[] | "\(.labels.job) \(.scrapeUrl) \(.health)"' | tee "$out/prometheus-targets.txt" || true
  if node -e "require('playwright')" 2>/dev/null; then
    while read -r phase start end; do
      from=$(( $(date -d "$start" +%s) * 1000 - 30000 )); to=$(( $(date -d "$end" +%s) * 1000 + 30000 ))
      node scripts/testing/load/grafana-screenshot.cjs "http://localhost:$grafana_port" "$GRAFANA_ADMIN_PASSWORD" \
        "$from" "$to" "$out/$phase-grafana.png" && echo "$phase-grafana.png" || echo "screenshot of $phase failed"
    done < <(awk '$2 == "start" {s[$1] = $3} $2 == "end" {print $1, s[$1], $3}' "$out/setup.txt")
  else
    echo "no playwright package for node: screenshots skipped"
  fi
fi

if [[ "${PAUSE_BEFORE_DOWN:-0}" -gt 0 ]]; then
  step "stack kept for ${PAUSE_BEFORE_DOWN}s (Grafana http://localhost:$grafana_port, user admin)"
  sleep "$PAUSE_BEFORE_DOWN"
fi
exit "$result"
