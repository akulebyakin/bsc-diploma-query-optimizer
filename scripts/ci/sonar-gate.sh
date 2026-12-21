#!/usr/bin/env bash
# SonarQube quality gate on overall code (ADR 0024, step B15, docs/testing/README.md "Quality gates").
#
# 1. Uses the SonarQube server at SONAR_HOST_URL; when nothing answers there and SONAR_START is not "never", starts a
#    throwaway SonarQube Community container (CI starts its own container at the beginning of job java, restarts it if
#    it stopped during the tests, and runs this script with SONAR_START=never).
# 2. Waits until the server is UP, replaces the default admin password by a random one (fresh server only), sets the
#    default quality profiles (SONAR_PROFILES), creates an analysis token and a custom quality gate on OVERALL code
#    and makes it the default gate. A fresh server has no history, so the built-in gate (conditions on new code only)
#    would always pass.
# 3. Runs the analysis with the Maven Sonar plugin. Run `./mvnw verify` before: the analysis reads the compiled
#    classes and the JaCoCo XML reports (unit and integration tests merged per module).
# 4. Waits for the background task, reads the gate status from the SonarQube API, prints every condition and the open
#    bugs and vulnerabilities (rule, file, line) and exits 1 when the status is ERROR.
#
# Gate conditions (thresholds are proposals, ADR 0024): coverage (lines and branches, Sonar's "coverage") at least
# 80 percent; duplicated lines at most 3 percent; no blocker bug (reliability rating E) and no critical or blocker
# vulnerability (security rating D or E); every other bug and vulnerability is only listed. The server is switched to the Standard Experience mode first, so that issues are classified as bugs,
# vulnerabilities and code smells and the ratings are reliability_rating (bugs) and security_rating (vulnerabilities),
# the terms of ADR 0024; new servers start in the Multi-Quality Rule mode, which rates software qualities instead.
#
# Usage: scripts/ci/sonar-gate.sh [extra Maven arguments for the analysis]
# Environment:
#   SONAR_HOST_URL        default http://localhost:9000
#   SONAR_ADMIN_PASSWORD  current admin password; default "admin" (fresh server), then replaced by a random one
#   SONAR_START           auto (default): start a container when nothing answers at SONAR_HOST_URL;
#                         never: start nothing and wait (step 2) for the server at SONAR_HOST_URL, e.g. one that CI
#                         has just restarted
#   SONAR_IMAGE           image for SONAR_START=auto (default: the tag used in .github/workflows/ci.yml)
#   SONAR_PROFILES        quality profile per language, made the default before the analysis
#                         (default "java=Sonar way core xml=Sonar way core": the defaults of a fresh server, which
#                         every CI run used; a restarted server defaulted to "Sonar way comprehensive" instead)
#   SONAR_PROJECT_KEY     default qopt
#   SONAR_GATE_NAME       default qopt-overall
#   SONAR_REPORT_DIR      where the gate result is written (default target/sonar-gate)
# Exit code: 0 gate OK, 1 gate ERROR, 2 setup or analysis failed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

HOST="${SONAR_HOST_URL:-http://localhost:9000}"
ADMIN_PASSWORD="${SONAR_ADMIN_PASSWORD:-admin}"
START="${SONAR_START:-auto}"
IMAGE="${SONAR_IMAGE:-sonarqube:26.10.0.133078-community}"
PROJECT_KEY="${SONAR_PROJECT_KEY:-qopt}"
PROFILES="${SONAR_PROFILES:-java=Sonar way core xml=Sonar way core}"
GATE="${SONAR_GATE_NAME:-qopt-overall}"
REPORT_DIR="${SONAR_REPORT_DIR:-$ROOT/target/sonar-gate}"
CONTAINER=qopt-sonarqube

# quality gate conditions: metric operator threshold (operator GT = error when greater, LT = error when less)
CONDITIONS=(
  "coverage LT 80"
  "duplicated_lines_density GT 3"
  # ratings: 1 = A (none) ... 4 = D (a critical issue), 5 = E (a blocker); minor to critical findings are listed in the
  # summary but do not block main and the deployment (owner's decision 2026-12-21)
  "reliability_rating GT 4"
  "security_rating GT 3"
)

log() { printf '[sonar-gate] %s\n' "$*" >&2; }
die() { log "$*"; exit 2; }

# api METHOD PATH [curl args...] - authenticated call as admin; prints the body, fails on HTTP >= 400
api() {
  local method="$1" path="$2"
  shift 2
  local body
  if ! body="$(curl -sS --fail-with-body -u "admin:${ADMIN_PASSWORD}" -X "$method" "${HOST}${path}" "$@")"; then
    log "${method} ${path} failed: ${body}"
    return 1
  fi
  printf '%s' "$body"
}

json() { python3 -c "import json,sys; d=json.load(sys.stdin); print($1)"; }

server_status() { curl -s -m 5 "${HOST}/api/system/status" 2>/dev/null | json "d.get('status','')" 2>/dev/null || true; }

start_server() {
  if [[ -n "$(server_status)" ]]; then
    log "using the server at ${HOST}"
    return
  fi
  if [[ "$START" == never ]]; then
    log "no answer from ${HOST} yet; SONAR_START=never, so waiting for that server instead of starting one"
    return
  fi
  command -v docker >/dev/null || die "no SonarQube server at ${HOST} and no Docker to start one"
  log "starting ${IMAGE} as container ${CONTAINER} on ${HOST}"
  docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
  # Elasticsearch inside SonarQube: no mmap and no bootstrap checks, so that it starts without a raised
  # vm.max_map_count (nested containers, developer machines)
  docker run -d --name "$CONTAINER" -p 127.0.0.1:9000:9000 \
    -e SONAR_ES_BOOTSTRAP_CHECKS_DISABLE=true \
    -e SONAR_SEARCH_JAVAADDITIONALOPTS=-Dnode.store.allow_mmap=false \
    -e SONAR_TELEMETRY_ENABLE=false \
    "$IMAGE" >/dev/null
}

wait_until_up() {
  local status=""
  for _ in $(seq 1 120); do
    status="$(server_status)"
    [[ "$status" == UP ]] && { log "server is UP"; return; }
    sleep 5
  done
  die "server at ${HOST} not UP after 10 minutes (last status: '${status:-none}')"
}

secure_admin() {
  # a fresh server accepts admin/admin; replace it by a random password so the server is not open with defaults
  if [[ "$ADMIN_PASSWORD" == admin ]]; then
    local new
    new="Q$(openssl rand -hex 16)!a"
    if api POST /api/users/change_password --data-urlencode login=admin \
         --data-urlencode previousPassword=admin --data-urlencode "password=${new}" >/dev/null 2>&1; then
      ADMIN_PASSWORD="$new"
      log "default admin password replaced by a random one (not printed)"
    else
      die "admin/admin was refused; set SONAR_ADMIN_PASSWORD to the admin password of ${HOST}"
    fi
  fi
}

pin_profiles() {
  # the same rules on every server: the default profile of a language is not stable across a restart of the server
  local entry lang name
  while read -r entry; do
    [[ -n "$entry" ]] || continue
    lang="${entry%%=*}"
    name="${entry#*=}"
    api POST /api/qualityprofiles/set_default --data-urlencode "language=${lang}" \
      --data-urlencode "qualityProfile=${name}" >/dev/null || die "quality profile '${name}' (${lang}) not found"
    log "default quality profile for ${lang}: ${name}"
  done < <(sed -E 's/ ([a-z]+=)/\n\1/g' <<<"$PROFILES")
}

create_token() {
  local name
  name="qopt-ci-$(date +%s)-$RANDOM"
  TOKEN="$(api POST /api/user_tokens/generate --data-urlencode "name=${name}" \
    --data-urlencode type=GLOBAL_ANALYSIS_TOKEN | json "d['token']")"
  [[ -n "$TOKEN" ]] || die "no token returned"
  if [[ -n "${GITHUB_ACTIONS:-}" ]]; then echo "::add-mask::${TOKEN}"; fi
  log "analysis token ${name} created"
}

standard_mode() {
  api PATCH /api/v2/clean-code-policy/mode -H 'Content-Type: application/merge-patch+json' \
    --data '{"mode":"STANDARD_EXPERIENCE"}' >/dev/null
  log "server in the Standard Experience mode (bugs, vulnerabilities, code smells)"
}

create_gate() {
  local known
  known="$(api GET /api/metrics/search?ps=500 | json "' '.join(m['key'] for m in d['metrics'])")"
  # a rerun against the same server: the default gate cannot be removed, so make the built-in one default first
  if api GET "/api/qualitygates/show?name=${GATE}" >/dev/null 2>&1; then
    api POST /api/qualitygates/set_as_default --data-urlencode "name=Sonar way" >/dev/null
    api POST /api/qualitygates/destroy --data-urlencode "name=${GATE}" >/dev/null
  fi
  api POST /api/qualitygates/create --data-urlencode "name=${GATE}" >/dev/null
  # a new gate starts with the server's "clean as you code" conditions on new code; keep only the conditions below
  local id
  for id in $(api GET "/api/qualitygates/show?name=${GATE}" | json "' '.join(c['id'] for c in d['conditions'])"); do
    api POST /api/qualitygates/delete_condition --data-urlencode "id=${id}" >/dev/null
  done
  local condition metric op threshold
  for condition in "${CONDITIONS[@]}"; do
    read -r metric op threshold <<<"$condition"
    if [[ " ${known} " != *" ${metric} "* ]]; then
      die "metric ${metric} not offered by this server"
    fi
    api POST /api/qualitygates/create_condition --data-urlencode "gateName=${GATE}" \
      --data-urlencode "metric=${metric}" --data-urlencode "op=${op}" --data-urlencode "error=${threshold}" >/dev/null
    log "gate ${GATE}: error when ${metric} ${op} ${threshold}"
  done
  api POST /api/qualitygates/set_as_default --data-urlencode "name=${GATE}" >/dev/null
}

analyse() {
  log "analysing with the Maven Sonar plugin (project key ${PROJECT_KEY})"
  rm -f target/sonar/report-task.txt
  ./mvnw -B -ntp org.sonarsource.scanner.maven:sonar-maven-plugin:sonar \
    -Dsonar.host.url="$HOST" -Dsonar.token="$TOKEN" \
    -Dsonar.projectKey="$PROJECT_KEY" -Dsonar.projectName=qopt \
    -Dsonar.scanner.skipJreProvisioning=true \
    -Dsonar.qualitygate.wait=false \
    "$@" || die "analysis failed"
  [[ -f target/sonar/report-task.txt ]] || die "target/sonar/report-task.txt missing after the analysis"
}

read_gate() {
  local task_id status analysis_id body
  task_id="$(grep '^ceTaskId=' target/sonar/report-task.txt | cut -d= -f2)"
  for _ in $(seq 1 120); do
    body="$(api GET "/api/ce/task?id=${task_id}")"
    status="$(echo "$body" | json "d['task']['status']")"
    case "$status" in
      SUCCESS) break ;;
      FAILED | CANCELED) die "background task ${task_id} ended with ${status}" ;;
    esac
    sleep 5
  done
  [[ "$status" == SUCCESS ]] || die "background task ${task_id} not finished after 10 minutes"
  analysis_id="$(echo "$body" | json "d['task']['analysisId']")"

  mkdir -p "$REPORT_DIR"
  api GET "/api/qualitygates/project_status?analysisId=${analysis_id}" >"$REPORT_DIR/project_status.json"
  api GET "/api/measures/component?component=${PROJECT_KEY}&metricKeys=coverage,line_coverage,branch_coverage,duplicated_lines_density,bugs,vulnerabilities,code_smells,reliability_rating,security_rating,ncloc" \
    >"$REPORT_DIR/measures.json"
  # the open bugs and vulnerabilities behind the two ratings, so that a red gate can be fixed from the CI artifact
  api GET "/api/issues/search?componentKeys=${PROJECT_KEY}&types=BUG,VULNERABILITY&resolved=false&ps=500" \
    >"$REPORT_DIR/issues.json" || echo '{"issues":[]}' >"$REPORT_DIR/issues.json"

  python3 - "$REPORT_DIR" "$GATE" <<'PY' | tee "$REPORT_DIR/summary.md"
import json, sys
report_dir, gate = sys.argv[1], sys.argv[2]
status = json.load(open(f"{report_dir}/project_status.json"))["projectStatus"]
measures = json.load(open(f"{report_dir}/measures.json"))["component"]["measures"]
print(f"Quality gate `{gate}` on overall code: **{status['status']}**")
print()
print("| Metric | Condition (error when) | Actual | Status |")
print("|---|---|---|---|")
for c in status.get("conditions", []):
    op = {"LT": "<", "GT": ">"}.get(c["comparator"], c["comparator"])
    print(f"| {c['metricKey']} | {op} {c['errorThreshold']} | {c.get('actualValue', '-')} | {c['status']} |")
print()
print("| Measure | Value |")
print("|---|---|")
for m in sorted(measures, key=lambda m: m["metric"]):
    print(f"| {m['metric']} | {m.get('value', '-')} |")
issues = json.load(open(f"{report_dir}/issues.json")).get("issues", [])
if issues:
    print()
    print("| Type | Severity | Rule | Location | Message |")
    print("|---|---|---|---|---|")
    for i in sorted(issues, key=lambda i: (i.get("type", ""), i["component"], i.get("line", 0))):
        where = i["component"].split(":", 1)[-1] + (f":{i['line']}" if "line" in i else "")
        message = i.get("message", "").replace("|", "\\|")
        print(f"| {i.get('type', '-')} | {i.get('severity', '-')} | {i['rule']} | {where} | {message} |")
PY
  GATE_STATUS="$(json "d['projectStatus']['status']" <"$REPORT_DIR/project_status.json")"
}

start_server
wait_until_up
secure_admin
standard_mode
pin_profiles
create_token
create_gate
analyse "$@"
read_gate
if [[ "$GATE_STATUS" == ERROR ]]; then
  log "quality gate ${GATE}: ERROR"
  exit 1
fi
log "quality gate ${GATE}: ${GATE_STATUS}"
