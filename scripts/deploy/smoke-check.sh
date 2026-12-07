#!/usr/bin/env bash
# Smoke check of the public production URL after a deployment (ADR 0025, docs/backend/deployment.md section 11):
#   GET https://${PUBLIC_HOST}/               -> 200, text/html            (qopt-web serves the SPA)
#   GET https://${PUBLIC_HOST}/api/v1/projects -> 401, application/problem+json  (Traefik routes /api to qopt-api,
#                                                                               which refuses a guest)
# (GET /api/v1/session is open to guests and answers 204, so it cannot tell qopt-api from a missing route.)
# Retries until both pass or SMOKE_TIMEOUT seconds (default 300) have passed, because containers start after
# Coolify reports the deployment.
#
# Environment: PUBLIC_HOST (host name only, e.g. qopt.example.org; a leading https:// is removed),
#              SMOKE_TIMEOUT (seconds), SMOKE_INTERVAL (seconds between rounds, default 10),
#              SMOKE_SCHEME (default https; http only for a local test of this script).
set -euo pipefail

host="${PUBLIC_HOST:?set PUBLIC_HOST}"
host="${host#https://}"
host="${host#http://}"
host="${host%%/*}"
scheme="${SMOKE_SCHEME:-https}"
timeout="${SMOKE_TIMEOUT:-300}"
interval="${SMOKE_INTERVAL:-10}"
base="${scheme}://${host}"

body="$(mktemp)"
trap 'rm -f "$body"' EXIT

# check PATH EXPECTED_STATUS EXPECTED_CONTENT_TYPE_PREFIX: 0 when both match; prints what it saw
check() {
  local path="$1" want_status="$2" want_type="$3" result status type
  # curl prints "000 " for a connection failure, so the exit code is not needed
  result="$(curl -s -o "$body" -w '%{http_code} %{content_type}' --max-time 20 "${base}${path}")" || true
  status="${result%% *}"
  type="${result#* }"
  type="${type%%;*}"
  if [[ "$status" == "$want_status" && "${type,,}" == "${want_type}"* ]]; then
    echo "ok   GET ${path}: ${status} ${type}"
    return 0
  fi
  echo "not yet GET ${path}: ${status} ${type} (want ${want_status} ${want_type})"
  return 1
}

deadline=$((SECONDS + timeout))
while true; do
  passed=0
  check / 200 text/html && passed=$((passed + 1))
  if check /api/v1/projects 401 application/problem+json; then
    passed=$((passed + 1))
    code="$(jq -r '.code // empty' "$body" 2>/dev/null || true)"
    echo "     problem code: ${code:-none}"
  fi
  if ((passed == 2)); then
    echo "Smoke check passed for ${base}"
    exit 0
  fi
  if ((SECONDS >= deadline)); then
    echo "::error title=Smoke check::${base} did not pass within ${timeout} s"
    exit 1
  fi
  sleep "$interval"
done
