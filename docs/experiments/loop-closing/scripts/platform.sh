#!/usr/bin/env bash
# platform.sh up|down|restart-api|status: the platform for the loop-closing experiment (README.md of this folder).
# Infrastructure from docker-compose.yml (project "qopt-loop": postgres, kafka, redis, keycloak, with the override
# compose.host-services.yml); qopt-migrate, qopt-api, qopt-ingest and qopt-worker run on the host from their jars.
# State (generated .env, logs, pids, database copies) lives in $LOOP_WORK (default private/loop-closing, git-ignored).
set -euo pipefail
# JDK 25 for the services (JAVA_HOME, as for the build); PetClinic runs on it too
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../../.." && pwd)
work=${LOOP_WORK:-$repo/private/loop-closing}
mkdir -p "$work/logs" "$work/snapshots" "$work/pids"
env_file=$work/.env
compose=(docker compose -p qopt-loop --env-file "$env_file" -f "$repo/docker-compose.yml" -f "$here/compose.host-services.yml")

# the account the experiment's bearer token acts as (QOPT_SCRIPTS_ACCOUNT_EMAIL); created by loop.sh setup
runner_email=${LOOP_RUNNER_EMAIL:-loop-runner@example.org}

load_env() {
  if [[ ! -f "$env_file" ]]; then
    QOPT_ADMIN_USER=${QOPT_ADMIN_USER:-loop-admin@example.org} "$repo/scripts/docker/generate-env.sh" > "$env_file.new"
    mv "$env_file.new" "$env_file"
    chmod 600 "$env_file"
  fi
  set -a; source "$env_file"; set +a
}

# the executable jar: <module>-<version>-exec.jar where the module also builds a library jar, else the only jar
jar() { ls "$repo/$1"/target/"$1"-*-exec.jar 2>/dev/null || ls "$repo/$1"/target/"$1"-*.jar | grep -v -e '-sources\.jar$' -e '-tests\.jar$' | head -1; }

start() { # start <name> <jar module> [env...]
  local name=$1 module=$2; shift 2
  env "$@" nohup "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$(jar "$module")" > "$work/logs/$name.log" 2>&1 &
  echo $! > "$work/pids/$name"
}

stop() {
  local f=$work/pids/$1
  if [[ -f $f ]]; then kill "$(cat "$f")" 2>/dev/null || true; rm -f "$f"; fi
}

wait_http() { # wait_http <url> <seconds>
  for _ in $(seq "$2"); do curl -s -o /dev/null "$1" && return 0; sleep 1; done
  echo "no answer from $1" >&2; return 1
}

db=jdbc:postgresql://localhost:${QOPT_DB_HOST_PORT:-55433}/qopt
common() {
  echo QOPT_DB_URL=$db QOPT_KAFKA_BOOTSTRAP_SERVERS=localhost:59094 QOPT_REDIS_HOST=localhost QOPT_REDIS_PORT=56379 \
    QOPT_REDIS_PASSWORD=$QOPT_REDIS_PASSWORD QOPT_SNAPSHOT_DIR=$work/snapshots
}

start_api() { # start_api <scripts account e-mail>
  # shellcheck disable=SC2046
  start qopt-api qopt-api $(common) QOPT_DB_API_PASSWORD="$QOPT_DB_API_PASSWORD" QOPT_API_PORT=8088 \
    QOPT_API_MANAGEMENT_PORT=8081 QOPT_OIDC_ISSUER_URI=http://localhost:8180/realms/qopt \
    QOPT_KEYCLOAK_URL=http://localhost:8180 QOPT_API_CLIENT_SECRET="$QOPT_API_CLIENT_SECRET" \
    QOPT_API_ADMIN_CLIENT_SECRET="$QOPT_API_ADMIN_CLIENT_SECRET" QOPT_ADMIN_USER="$QOPT_ADMIN_USER" \
    QOPT_ADMIN_PASSWORD="$QOPT_ADMIN_PASSWORD" QOPT_SCRIPTS_ACCOUNT_EMAIL="$1" \
    QOPT_VERIFICATION_N_PLUS_ONE_LATENCY_MS="${LOOP_LATENCY_MS:-0}"
  wait_http http://localhost:8081/actuator/health 120
}

case ${1:-} in
  up)
    load_env
    "${compose[@]}" up -d --wait postgres kafka redis keycloak
    # the jars of the checked-out commit (rebuilt every time, so that they match the recorded commit)
    (cd "$repo" && ./mvnw -q -B -ntp -pl qopt-migrate,qopt-api,qopt-ingest,qopt-worker -am package -DskipTests \
      -Djacoco.skip=true)
    env QOPT_DB_URL="$db" QOPT_DB_ADMIN_PASSWORD="$QOPT_DB_ADMIN_PASSWORD" "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$(jar qopt-migrate)" \
      > "$work/logs/qopt-migrate.log" 2>&1
    # first start: the token acts as the bootstrap administrator until loop.sh setup created the runner account
    start_api "${LOOP_SCRIPTS_ACCOUNT:-$QOPT_ADMIN_USER}"
    # shellcheck disable=SC2046
    start qopt-ingest qopt-ingest $(common) QOPT_DB_INGEST_PASSWORD="$QOPT_DB_INGEST_PASSWORD" QOPT_INGEST_PORT=8090 \
      QOPT_MANAGEMENT_PORT=8091
    # shellcheck disable=SC2046
    start qopt-worker qopt-worker $(common) QOPT_DB_WORKER_PASSWORD="$QOPT_DB_WORKER_PASSWORD" \
      QOPT_WORKER_MANAGEMENT_PORT=8092 QOPT_ANALYSIS_WINDOW="${LOOP_ANALYSIS_WINDOW:-24h}"
    wait_http http://localhost:8091/actuator/health 120
    wait_http http://localhost:8092/actuator/health 120
    echo "platform up; state in $work"
    ;;
  restart-api)
    load_env
    stop qopt-api
    sleep 2
    start_api "${2:-$runner_email}"
    ;;
  down)
    load_env
    for s in qopt-worker qopt-ingest qopt-api; do stop $s; done
    "${compose[@]}" down -v
    ;;
  status)
    for s in qopt-api qopt-ingest qopt-worker; do
      if [[ -f $work/pids/$s ]] && kill -0 "$(cat "$work/pids/$s")" 2>/dev/null; then echo "$s running"; else echo "$s stopped"; fi
    done
    ;;
  *) echo "usage: $0 up|down|restart-api [account e-mail]|status" >&2; exit 2 ;;
esac
