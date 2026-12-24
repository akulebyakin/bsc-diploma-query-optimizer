#!/usr/bin/env bash
# loop.sh setup | n-plus-one | full-scan
# One loop-closing case per problem type (README.md of this folder): detect, suggest, verify, decide, apply the fix
# in PetClinic, analyse again. Talks to qopt-api with the bearer token of the Keycloak client qopt-scripts.
# Saved: one JSON file per step in results/<case>/<start time>/ (ids, statuses, verdicts, numbers; never the access
# key, which stays in $LOOP_WORK). Settings: LOOP_RUNS (measured runs per variant of each attempt, default "20 40": an
# INCONCLUSIVE verdict is verified again with more runs, as the result page suggests), LOOP_ROUNDS (load rounds,
# default 3), LOOP_ANALYSIS_WINDOW (must equal the worker's QOPT_ANALYSIS_WINDOW given to platform.sh, default 2m).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../../.." && pwd)
work=${LOOP_WORK:-$repo/private/loop-closing}
results=${LOOP_RESULTS:-$here/../results}
api=http://localhost:8088/api/v1
runs=${LOOP_RUNS:-20 40}
rounds=${LOOP_ROUNDS:-3}
window=${LOOP_ANALYSIS_WINDOW:-2m}
runner=${LOOP_RUNNER_EMAIL:-loop-runner@example.org}
set -a; source "$work/.env"; set +a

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

started=$(date -u +%Y-%m-%dT%H%M)
save() { mkdir -p "$results/$case/$started"; jq . > "$results/$case/$started/$1.json"; }

seconds() { case $1 in *m) echo $(( ${1%m} * 60 ));; *s) echo "${1%s}";; *h) echo $(( ${1%h} * 3600 ));; esac; }

analyse() { # analyse <project> -> latest analysis after a new run
  local before after
  before=$(call GET "/projects/$1/analyses/latest" 2>/dev/null | jq -r '.id // 0' || echo 0)
  call POST "/projects/$1/analyses" > /dev/null
  for _ in $(seq 300); do
    after=$(call GET "/projects/$1/analyses/latest" 2>/dev/null | jq -r '.id // 0' || echo 0)
    if [[ $after != "$before" && $after != 0 ]]; then call GET "/projects/$1/analyses/latest"; return; fi
    sleep 2
  done
  log "analysis of project $1 did not finish"; return 1
}

register_copy() { # register_copy <project> <file name>
  "$here/petclinic.sh" dump "$work/snapshots/$2"
  call POST "/projects/$1/snapshots" "{\"fileName\":\"$2\"}"
}

record_load() { # record_load <key> <batch fetch size> <label>
  "$here/petclinic.sh" start "$1" "$2"
  "$here/load.sh" "$rounds" | tee "$work/logs/load-$case-$3.txt" >&2
  sleep 12 # the collector sends at least every 5 s (qopt.flush-interval)
  "$here/petclinic.sh" stop
}

verify_and_decide() { # verify_and_decide <suggestion> <snapshot>; prints the final verdict
  local verdict=none attempt=0 n
  for n in $runs; do
    attempt=$((attempt + 1))
    verdict=$(verify_once "$1" "$2" "$n" "$attempt")
    log "attempt $attempt ($n runs): $verdict"
    [[ $verdict == INCONCLUSIVE ]] || break
  done
  if [[ $verdict == IMPROVES ]]; then
    call POST "/suggestions/$1/decision" '{"decision":"ACCEPT","expectedStatus":"VERIFIED"}' \
      | jq '{id, status, history: [.history[] | {oldStatus, newStatus}]}' | save "decision"
  fi
  echo "$verdict"
}

verify_once() { # verify_once <suggestion> <snapshot> <runs> <attempt>; prints the verdict or the final status
  local options workload v status result
  options=$(call GET "/suggestions/$1/verification-options")
  workload=$(jq -r '[.workloads[] | select(.requests > 0)][0].id' <<< "$options")
  v=$(call POST "/suggestions/$1/verifications" \
    "{\"snapshotId\":$2,\"workloadId\":\"$workload\",\"repetitions\":$3}" | jq -r .id)
  log "verification $v of suggestion $1 started ($3 runs, workload $workload)"
  for _ in $(seq 600); do
    status=$(call GET "/verifications/$v" | jq -r .status)
    [[ $status =~ ^(DONE|FAILED|REFUSED|CANCELLED)$ ]] && break
    sleep 3
  done
  call GET "/verifications/$v" | jq '{id, status, verdict, repetitions, requestedAt, startedAt, finishedAt,
    failureReason}' | save "verification-$4"
  if [[ $status != DONE ]]; then echo "$status"; return; fi
  result=$(call GET "/verifications/$v/result")
  jq '{verdict, ratio, ciLower, ciUpper, baselineCv, cvLimit, before, after, conditions,
       measuredRuns: (.measurements | length)}' <<< "$result" | save "result-$4"
  jq -r .verdict <<< "$result"
}

new_project() { # new_project <name>; prints the id, keeps the key in $work
  local r
  r=$(call POST /projects "{\"name\":\"$1 $(date -u +%Y%m%d-%H%M%S)\"}")
  jq -r .accessKey <<< "$r" > "$work/key-$case"
  chmod 600 "$work/key-$case"
  jq '.project' <<< "$r" | save project
  jq -r .project.id <<< "$r"
}

case=${1:-}
case $case in
  setup)
    # The token of qopt-scripts acts as the account in QOPT_SCRIPTS_ACCOUNT_EMAIL, which must not be linked to a
    # person's sign-in yet. The administrator creates it once in a browser session: here the Keycloak sign-in form
    # through curl with a cookie jar (the realm's redirect URI is http://localhost:8088), then POST /users with the
    # CSRF header, as the web interface does. Then qopt-api is restarted so that the token acts as that account.
    jar=$(mktemp); trap 'rm -f "$jar"' EXIT
    form=$(curl -s -c "$jar" -b "$jar" -L http://localhost:8088/oauth2/authorization/keycloak)
    action=$(grep -o 'action="[^"]*"' <<< "$form" | head -1 | sed 's/^action="//; s/"$//; s/&amp;/\&/g')
    page=$(curl -s -c "$jar" -b "$jar" -L "$action" --data-urlencode "username=$QOPT_ADMIN_USER" \
      --data-urlencode "password=$(cat "$work/admin-password" 2>/dev/null || echo "$QOPT_ADMIN_PASSWORD")")
    if grep -q 'login-update-password' <<< "$page"; then
      # the first administrator's password is temporary: set a new random one, kept in $work (git-ignored)
      echo "Loop-$(openssl rand -hex 16)" > "$work/admin-password"; chmod 600 "$work/admin-password"
      action=$(grep -o 'action="[^"]*"' <<< "$page" | head -1 | sed 's/^action="//; s/"$//; s/&amp;/\&/g')
      curl -s -o /dev/null -c "$jar" -b "$jar" -L "$action" --data-urlencode "password-new=$(cat "$work/admin-password")" \
        --data-urlencode "password-confirm=$(cat "$work/admin-password")"
    fi
    curl -s -o /dev/null -c "$jar" -b "$jar" http://localhost:8088/api/v1/session
    xsrf=$(awk '$6 == "XSRF-TOKEN" {print $7}' "$jar")
    status=$(curl -s -o /dev/null -w '%{http_code}' -c "$jar" -b "$jar" -X POST http://localhost:8088/api/v1/users \
      -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $xsrf" \
      --data "{\"email\":\"$runner\",\"fullName\":\"Loop Runner\",\"roles\":[\"DEVELOPER\",\"TECH_LEAD\",\"DBA\",\"ADMINISTRATOR\"],\"temporaryPassword\":\"Loop-$(openssl rand -hex 16)\"}")
    log "POST /users as the administrator: $status"
    [[ $status == 201 || $status == 409 ]] || exit 1
    "$here/platform.sh" restart-api "$runner"
    call GET /session | jq '{roles}'
    ;;
  n-plus-one)
    project=$(new_project "Loop N+1")
    key=$(cat "$work/key-$case")
    log "project $project: PetClinic with batch fetching off (the N+1 of run D1)"
    record_load "$key" 1 before
    snapshot=$(register_copy "$project" "loop-n1-before.dump" | jq -r .id)
    analyse "$project" | save analysis-1
    problem=$(call GET "/projects/$project/problems?type=N_PLUS_ONE" | jq '[.items[] | select(.title | test("visits"))][0]')
    save problem-1 <<< "$problem"
    pid=$(jq -r .id <<< "$problem")
    [[ $pid != null ]] || { log "no N+1 on visits detected"; exit 1; }
    suggestion=$(call GET "/projects/$project/suggestions?kind=N_PLUS_ONE_FIX" | jq -r --argjson p "$pid" \
      '[.items[] | select(.problemId == $p)][0].id')
    call GET "/suggestions/$suggestion" | jq '{id, kind, status, title, change, expectedEffect}' | save suggestion
    verdict=$(verify_and_decide "$suggestion" "$snapshot")
    log "verdict $verdict"
    [[ $verdict == IMPROVES ]] || { log "not accepted: the fix is not applied (README, section on failure cases)"; exit 0; }
    # the fix as suggested: hibernate.default_batch_fetch_size=32 instead of no batching
    batch=$(call GET "/suggestions/$suggestion" | jq -r '.change' | grep -o 'size = [0-9]*' | grep -o '[0-9]*' || echo 32)
    log "applying the fix (batch fetch size $batch); waiting $window so that the old statements leave the window"
    sleep "$(( $(seconds "$window") + 5 ))"
    record_load "$key" "$batch" after
    analyse "$project" | save analysis-2
    call GET "/problems/$pid" | jq '{id, type, status, title, lastDetectedAt}' | save problem-2
    call GET "/projects/$project/problems?type=N_PLUS_ONE&status=ALL" | jq '[.items[] | {id, status, title}]' \
      | save problems-after
    ;;
  full-scan)
    project=$(new_project "Loop full scan")
    key=$(cat "$work/key-$case")
    log "project $project: PetClinic as shipped (batch fetch size 16)"
    record_load "$key" 16 before
    snapshot=$(register_copy "$project" "loop-fs-before.dump" | jq -r .id)
    analyse "$project" | save analysis-1
    call GET "/projects/$project/problems?type=FULL_SCAN" | jq '[.items[] | {id, status, title, summary}]' \
      | save problems-1
    suggestion=$(call GET "/projects/$project/suggestions?kind=CREATE_INDEX" | jq -r '.items[0].id')
    call GET "/suggestions/$suggestion" | jq '{id, kind, status, title, change, problemIds}' | save suggestion
    verdict=$(verify_and_decide "$suggestion" "$snapshot")
    log "verdict $verdict"
    [[ $verdict == IMPROVES ]] || { log "not accepted: the fix is not applied (README, section on failure cases)"; exit 0; }
    ddl=$(call GET "/suggestions/$suggestion" | jq -r .change)
    log "applying the fix in the PetClinic database: $ddl"
    "$here/petclinic.sh" sql "$ddl"
    "$here/petclinic.sh" sql "analyze owners"
    # the next analysis plans on the latest copy, so the DBA registers a copy taken after the change
    register_copy "$project" "loop-fs-after.dump" > /dev/null
    record_load "$key" 16 after
    analyse "$project" | save analysis-2
    call GET "/projects/$project/problems?type=FULL_SCAN&status=ALL" | jq '[.items[] | {id, status, title}]' \
      | save problems-after
    ;;
  *) echo "usage: $0 setup|n-plus-one|full-scan" >&2; exit 2 ;;
esac
