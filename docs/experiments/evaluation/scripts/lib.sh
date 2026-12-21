#!/usr/bin/env bash
# Shared helpers of the evaluation scripts (docs/experiments/evaluation). Sourced, not run.
# The platform is the one of the loop-closing experiment (docs/experiments/loop-closing/scripts/platform.sh), with the
# scripts account set up by its loop.sh setup.
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$here/../../../.." && pwd)
eval_dir=$(cd "$here/.." && pwd)
work=${EVAL_WORK:-$repo/private/evaluation}
loop_work=${LOOP_WORK:-$repo/private/loop-closing}
api=http://localhost:8088/api/v1
mkdir -p "$work/logs" "$work/pids"
set -a; source "$loop_work/.env"; set +a

log() { printf '%s %s\n' "$(date -u +%H:%M:%S)" "$*" >&2; }

token() {
  curl -sf -X POST http://localhost:8180/realms/qopt/protocol/openid-connect/token -d grant_type=client_credentials \
    -d client_id=qopt-scripts --data-urlencode "client_secret=$QOPT_SCRIPTS_CLIENT_SECRET" | jq -r .access_token
}

call() { # call <method> <path> [json body]; prints the body, fails on a status >= 400
  local out status
  out=$(mktemp)
  status=$(curl -s -o "$out" -w '%{http_code}' -X "$1" "$api$2" -H "Authorization: Bearer $(token)" \
    -H 'Content-Type: application/json' -H 'Accept: application/json' ${3:+--data "$3"})
  if (( status >= 400 )); then log "$1 $2 -> $status $(cat "$out")"; rm -f "$out"; return 1; fi
  cat "$out"; rm -f "$out"
}

# superuser-free read access to the platform database for the B1 baseline and the result export (app_admin)
qdb() { PGPASSWORD=$QOPT_DB_ADMIN_PASSWORD psql -h localhost -p "${QOPT_DB_HOST_PORT:-55433}" -U app_admin -d qopt \
  -v ON_ERROR_STOP=1 -q "$@"; }

analyse() { # analyse <project> -> latest analysis after a new run
  local before after
  before=$(call GET "/projects/$1/analyses/latest" 2>/dev/null | jq -r '.id // 0' || echo 0)
  call POST "/projects/$1/analyses" > /dev/null
  for _ in $(seq 600); do
    after=$(call GET "/projects/$1/analyses/latest" 2>/dev/null | jq -r '.id // 0' || echo 0)
    if [[ $after != "$before" && $after != 0 ]]; then call GET "/projects/$1/analyses/latest"; return; fi
    sleep 2
  done
  log "analysis of project $1 did not finish"; return 1
}

wait_http() { # wait_http <url> <seconds>
  for _ in $(seq "$2"); do curl -s -o /dev/null "$1" && return 0; sleep 1; done
  echo "no answer from $1" >&2; return 1
}

# HTTP helpers of the load scripts: count answers by status class
ok=0; fail=0
hit() { # hit <method> <url> [curl args...]
  local m=$1 u=$2; shift 2
  local s; s=$(curl -s -o /dev/null -w '%{http_code}' -X "$m" "$u" "$@")
  if [[ $s =~ ^2 ]]; then ok=$((ok + 1)); else fail=$((fail + 1)); log "$m $u -> $s"; fi
}
