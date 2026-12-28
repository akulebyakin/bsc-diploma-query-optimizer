#!/usr/bin/env bash
# Fully local platform (docs/run-locally.md section 1.6): docker-compose.yml + docker-compose.local.yml, everything built
# from this checkout, no AI provider, nothing sent outside the machine.
#
#   scripts/local/qopt-local.sh up [--no-build]   .env if missing, local project key, start, wait until healthy
#   scripts/local/qopt-local.sh starter           install the collector starters into ~/.m2 (needs JDK 25)
#   scripts/local/qopt-local.sh key               print the access key of the local project
#   scripts/local/qopt-local.sh analyse           run an analysis of the local project now and wait for it
#   scripts/local/qopt-local.sh report [--csv]    print the detected problems of the local project
#   scripts/local/qopt-local.sh mcp               agent key of the local project + the command for Claude Code (ADR 0080)
#   scripts/local/qopt-local.sh selftest          run the example test compose (scripts/local/example), analyse, report
#   scripts/local/qopt-local.sh down [-v]         stop (-v also deletes the database volume)
#
# Environment: QOPT_LOCAL_PROJECT_NAME (default "local"), WAIT_SECONDS (default 900), and every variable of
# .env.example (read from .env).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
ENV_FILE="$ROOT/.env"
compose() { docker compose -f docker-compose.yml -f docker-compose.local.yml "$@"; }
log() { printf '== %s\n' "$*" >&2; }
die() { printf 'qopt-local: %s\n' "$*" >&2; exit 1; }

load_env() {
  [[ -f "$ENV_FILE" ]] || die ".env not found: run 'scripts/local/qopt-local.sh up' first"
  set -a; . "$ENV_FILE"; set +a
  project_name="${QOPT_LOCAL_PROJECT_NAME:-local}"
}

# SQL as qopt_api (svc_api): only for the local agent key of cmd_mcp
api_sql() {
  compose exec -T -e PGPASSWORD="$QOPT_DB_API_PASSWORD" postgres \
    psql -h 127.0.0.1 -U qopt_api -d qopt -v ON_ERROR_STOP=1 "$@"
}

# read-only SQL as qopt_report (member of app_read, docs/database/security.md)
report_sql() {
  compose exec -T -e PGPASSWORD="$QOPT_DB_REPORT_PASSWORD" postgres \
    psql -h 127.0.0.1 -U qopt_report -d qopt -v ON_ERROR_STOP=1 -v name="$project_name" "$@"
}

project_id() {
  local id
  id="$(report_sql -qtA <<<"SELECT id FROM project WHERE lower(name) = lower(:'name');" | tr -d '[:space:]')"
  [[ "$id" =~ ^[0-9]+$ ]] || die "project '$project_name' not found: is the stack up (scripts/local/qopt-local.sh up)?"
  echo "$id"
}

ensure_env() {
  if [[ ! -f "$ENV_FILE" ]]; then
    log "generate .env with random secrets (git-ignored)"
    scripts/docker/generate-env.sh > "$ENV_FILE.new"
    mv "$ENV_FILE.new" "$ENV_FILE"
    chmod 600 "$ENV_FILE"
  fi
  if ! grep -q '^QOPT_LOCAL_PROJECT_KEY=.\+' "$ENV_FILE"; then
    # 32 random bytes in base64url without padding: the format of every project key (ADR 0007)
    local key
    key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
    printf '# access key of the local project (docker-compose.local.yml)\nQOPT_LOCAL_PROJECT_KEY=%s\n' "$key" >> "$ENV_FILE"
    log "new local project key written to .env"
  fi
}

wait_healthy() {
  local deadline=$((SECONDS + ${WAIT_SECONDS:-900})) pending service id state
  while :; do
    pending=()
    for service in $(compose config --services); do
      id="$(compose ps -aq "$service")"
      if [[ -z "$id" ]]; then pending+=("$service:absent"); continue; fi
      state="$(docker inspect -f '{{.State.Status}} {{.State.ExitCode}} {{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")"
      case "$service:$state" in
        qopt-migrate:"exited 0 "*|qopt-bootstrap:"exited 0 "*) ;;
        qopt-migrate:exited*|qopt-bootstrap:exited*) compose logs --tail 40 "$service"; die "$service failed ($state)" ;;
        *:"running 0 healthy") ;;
        *) pending+=("$service") ;;
      esac
    done
    [[ ${#pending[@]} -eq 0 ]] && return 0
    (( SECONDS > deadline )) && die "not ready after ${WAIT_SECONDS:-900}s: ${pending[*]} (docker compose logs <service>)"
    sleep 5
  done
}

cmd_up() {
  command -v docker >/dev/null || die "Docker is required"
  ensure_env
  load_env
  local build=(--build)
  [[ "${1:-}" == --no-build ]] && build=(--no-build)
  log "start the stack (first build takes several minutes)"
  compose up -d "${build[@]}"
  log "wait until every service is healthy"
  wait_healthy
  compose logs --no-log-prefix qopt-bootstrap | tail -n 1
  cat <<INFO

Platform:        ${QOPT_PUBLIC_URL:-http://localhost:${QOPT_HTTP_PORT:-8088}}  (sign in: $QOPT_ADMIN_USER, temporary password QOPT_ADMIN_PASSWORD in .env)
Project:         $project_name   key: scripts/local/qopt-local.sh key
Collector URL:   http://localhost:${QOPT_HTTP_PORT:-8088}   (application on this machine)
                 http://qopt-ingest:8080   (container on the network ${QOPT_COLLECT_NETWORK:-qopt-collect})
INFO
}

cmd_starter() {
  log "install qopt-spring-boot3-starter, qopt-spring-boot4-starter and qopt-temporal into the local Maven repository"
  ./mvnw -B -ntp -q -pl qopt-spring-boot3-starter,qopt-spring-boot4-starter,qopt-temporal -am install -DskipTests -Djacoco.skip=true
  log "done: io.github.akulebyakin.qopt:qopt-spring-boot{3,4}-starter:$(./mvnw -q help:evaluate -Dexpression=project.version -DforceStdout)"
}

cmd_analyse() {
  load_env
  local id t0 event done_count deadline
  id="$(project_id)"
  t0="$(report_sql -qtA <<<"SELECT now() - interval '2 seconds';" | head -n1)"
  # the same JSON event qopt-api publishes for "Analyse now" (AnalysisRequested, schema version 1)
  event="$(printf '{"eventId":"%s","schemaVersion":1,"occurredAt":"%s","projectId":%s}' \
    "$(openssl rand -hex 16 | sed -E 's/(.{8})(.{4})(.{4})(.{4})(.{12})/\1-\2-\3-\4-\5/')" \
    "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$id")"
  printf '%s\n' "$event" | compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic qopt.analysis.requested >/dev/null
  log "analysis of project $id requested; waiting"
  deadline=$((SECONDS + ${WAIT_SECONDS:-900}))
  while :; do
    done_count="$(report_sql -qtA -v id="$id" -v t0="$t0" \
      <<<"SELECT count(*) FROM analysis_run WHERE project_id = :id AND started_at >= :'t0';" | tr -d '[:space:]')"
    [[ "$done_count" != 0 ]] && break
    (( SECONDS > deadline )) && die "no analysis after ${WAIT_SECONDS:-900}s (docker compose logs qopt-worker)"
    sleep 3
  done
  report_sql -v id="$id" <<'SQL'
SELECT id AS analysis, started_at, statements, requests, full_scan_status, full_scan_note
  FROM analysis_run WHERE project_id = :id ORDER BY started_at DESC LIMIT 1;
SQL
}

cmd_report() {
  load_env
  local id format=() # bash 3.2 of macOS: an empty array is "unbound" with set -u, hence ${format[@]+...} below
  id="$(project_id)"
  [[ "${1:-}" == --csv ]] && format=(--csv)
  report_sql ${format[@]+"${format[@]}"} -v id="$id" <<'SQL'
SELECT problem_id, type, status, endpoint, calls,
       round(total_duration_ns / 1e6, 1) AS total_ms,
       round(share_of_endpoint_time::numeric, 3) AS share,
       class_name || '.' || method_name || coalesce(':' || line_number, '') AS code,
       left(statement_sql, 120) AS statement
  FROM v_problem_list
 WHERE project_id = :id AND status = 'OPEN'
 ORDER BY total_duration_ns DESC NULLS LAST;
SQL
}

# A user "Local agent" (role DEVELOPER) owns a VERIFY key of the local project, written as qopt_api (svc_api, ADR 0063).
# The key is kept in .env and replaced when it is missing, revoked or expires within a day (keys live 90 days).
cmd_mcp() {
  load_env
  local id key active url
  id="$(project_id)"
  key="${QOPT_LOCAL_AGENT_KEY:-}"
  active=0
  if [[ -n "$key" ]]; then
    active="$(api_sql -qtA -v key="$key" -v id="$id" <<<"SELECT count(*) FROM agent_key WHERE project_id = :id AND key_sha256 = sha256(convert_to(:'key', 'UTF8'))
      AND revoked_at IS NULL AND expires_at > now() + interval '1 day';" | tr -d '[:space:]')"
  fi
  if [[ "$active" == 0 ]]; then
    key="qak_$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
    api_sql -qtA -v id="$id" -v key="$key" >/dev/null <<'SQL'
INSERT INTO user_account (email, full_name)
SELECT 'local-agent@qopt.local', 'Local agent'
 WHERE NOT EXISTS (SELECT 1 FROM user_account WHERE lower(email) = 'local-agent@qopt.local');
INSERT INTO user_role (user_id, role_code)
SELECT id, 'DEVELOPER' FROM user_account WHERE lower(email) = 'local-agent@qopt.local'
ON CONFLICT DO NOTHING;
UPDATE agent_key SET revoked_at = now()
 WHERE revoked_at IS NULL AND project_id = :id
   AND user_id = (SELECT id FROM user_account WHERE lower(email) = 'local-agent@qopt.local');
INSERT INTO agent_key (user_id, project_id, name, scope, key_sha256, key_hint, expires_at)
SELECT id, :id, 'local', 'VERIFY', sha256(convert_to(:'key', 'UTF8')), right(:'key', 4), now() + interval '90 days'
  FROM user_account WHERE lower(email) = 'local-agent@qopt.local';
SQL
    sed -i.bak '/^QOPT_LOCAL_AGENT_KEY=/d; /^# agent key of the local project/d' "$ENV_FILE" && rm -f "$ENV_FILE.bak"
    printf '# agent key of the local project (scripts/local/qopt-local.sh mcp)\nQOPT_LOCAL_AGENT_KEY=%s\n' "$key" >> "$ENV_FILE"
    log "new agent key written to .env"
  fi
  # only a member opens a project (ADR 0073); outside the branch above, so that an older key starts to work too
  api_sql -qtA -v id="$id" >/dev/null <<'SQL'
INSERT INTO project_member (project_id, user_id)
SELECT :id, id FROM user_account WHERE lower(email) = 'local-agent@qopt.local'
ON CONFLICT DO NOTHING;
SQL
  url="${QOPT_PUBLIC_URL:-http://localhost:${QOPT_HTTP_PORT:-8088}}/api/v1/mcp"
  cat <<INFO
Add qopt to Claude Code (run in the folder of your project):

  claude mcp add --transport http qopt $url --header "Authorization: Bearer $key"

Then ask Claude Code: "Use qopt get_report and fix the problems in this code."
Or choose the fixes on the site (Fix plan) and ask: "Use qopt get_fix_plan, make the changes, run the tests and call
mark_code_changed."
INFO
}

cmd_selftest() {
  load_env
  local example=(docker compose -f scripts/local/example/compose.yml)
  export QOPT_LOCAL_PROJECT_KEY
  log "example test run: test DB + statements sent to http://qopt-ingest:8080"
  "${example[@]}" up -d --wait test-db
  "${example[@]}" run --rm tests
  # the worker plans the statements on the example's test DB only when .env points it there (section 1.6)
  cmd_analyse
  cmd_report
  "${example[@]}" down -v
}

case "${1:-}" in
  up) shift; cmd_up "$@" ;;
  starter) cmd_starter ;;
  key) load_env; echo "${QOPT_LOCAL_PROJECT_KEY:?no key in .env}" ;;
  analyse|analyze) cmd_analyse ;;
  report) shift; cmd_report "$@" ;;
  mcp) cmd_mcp ;;
  selftest) cmd_selftest ;;
  down) shift; compose down "$@" ;;
  *) sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'; exit 2 ;;
esac
