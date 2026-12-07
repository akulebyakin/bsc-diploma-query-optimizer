#!/usr/bin/env bash
# Sets IMAGE_TAG on the Coolify resource of the production stack and starts a deployment through the Coolify API,
# then waits until Coolify reports the deployment as finished (ADR 0025, docs/backend/deployment.md section 11).
# Used by .github/workflows/deploy.yml and .github/workflows/rollback.yml.
#
# Coolify API reference: https://coolify.io/docs/api-reference (OpenAPI file of Coolify 4:
# https://github.com/coollabsio/coolify/blob/v4.x/openapi.yaml, read 2026-11-25). Operations used:
#   PATCH /api/v1/applications/{uuid}/envs   (update-env-by-application-uuid; body: key, value, is_literal)
#   PATCH /api/v1/services/{uuid}/envs       (update-env-by-service-uuid; same body)
#   POST  /api/v1/deploy?uuid=...&force=false (deploy-by-tag-or-uuid; returns deployments[].deployment_uuid)
#   GET   /api/v1/deployments/{uuid}          (get-deployment-by-uuid; field "status")
# Authentication: bearer token (Coolify: Keys & Tokens, API tokens).
#
# Environment:
#   COOLIFY_URL            base URL of the Coolify instance, e.g. https://coolify.example.org (no /api/v1)
#   COOLIFY_TOKEN          API token with permission to deploy and to write environment variables
#   COOLIFY_RESOURCE_UUID  UUID of the resource built from deploy/compose.prod.yml
#   IMAGE_TAG              image tag to deploy (12-character commit SHA, as written by scripts/docker/build-images.sh)
#   COOLIFY_RESOURCE_KIND  "applications" (default: a Docker Compose application from the Git repository) or
#                          "services" (a Docker Compose service pasted into Coolify)
#   DEPLOY_TIMEOUT         seconds to wait for the deployment (default 900)
#   CF_ACCESS_CLIENT_ID, CF_ACCESS_CLIENT_SECRET
#                          optional, both or neither: service token of Cloudflare Access when the Coolify instance
#                          is behind it; sent as the headers CF-Access-Client-Id and CF-Access-Client-Secret
set -euo pipefail

: "${COOLIFY_URL:?set COOLIFY_URL}"
: "${COOLIFY_TOKEN:?set COOLIFY_TOKEN}"
: "${COOLIFY_RESOURCE_UUID:?set COOLIFY_RESOURCE_UUID}"
: "${IMAGE_TAG:?set IMAGE_TAG}"
kind="${COOLIFY_RESOURCE_KIND:-applications}"
timeout="${DEPLOY_TIMEOUT:-900}"
poll_interval="${DEPLOY_POLL_INTERVAL:-10}"

case "$kind" in
  applications | services) ;;
  *) echo "COOLIFY_RESOURCE_KIND must be 'applications' or 'services', got '$kind'" >&2; exit 2 ;;
esac
if [[ ! "$IMAGE_TAG" =~ ^[0-9a-f]{7,40}$ ]]; then
  echo "IMAGE_TAG must be a commit SHA (7-40 lowercase hex characters), got '$IMAGE_TAG'" >&2
  exit 2
fi

if [[ -n "${CF_ACCESS_CLIENT_ID:-}" && -z "${CF_ACCESS_CLIENT_SECRET:-}" ]] ||
  [[ -z "${CF_ACCESS_CLIENT_ID:-}" && -n "${CF_ACCESS_CLIENT_SECRET:-}" ]]; then
  echo "set both CF_ACCESS_CLIENT_ID and CF_ACCESS_CLIENT_SECRET, or neither" >&2
  exit 2
fi

api="${COOLIFY_URL%/}/api/v1"
body_file="$(mktemp)"
trap 'rm -f "$body_file"' EXIT

# call METHOD PATH [JSON]: prints the HTTP status; the response body is in $body_file
call() {
  local method="$1" path="$2" data="${3:-}"
  local args=(-sS -o "$body_file" -w '%{http_code}' -X "$method" --max-time 60
    -H "Authorization: Bearer ${COOLIFY_TOKEN}" -H 'Accept: application/json')
  if [[ -n "${CF_ACCESS_CLIENT_ID:-}" ]]; then
    args+=(-H "CF-Access-Client-Id: ${CF_ACCESS_CLIENT_ID}" -H "CF-Access-Client-Secret: ${CF_ACCESS_CLIENT_SECRET}")
  fi
  if [[ -n "$data" ]]; then args+=(-H 'Content-Type: application/json' --data "$data"); fi
  curl "${args[@]}" "${api}${path}"
}

fail() {
  echo "::error title=Coolify::$1"
  echo "response body:" >&2
  head -c 2000 "$body_file" >&2 || true
  echo >&2
  exit 1
}

echo "Setting IMAGE_TAG=${IMAGE_TAG} on ${kind}/${COOLIFY_RESOURCE_UUID}"
payload="$(jq -cn --arg value "$IMAGE_TAG" '{key: "IMAGE_TAG", value: $value, is_literal: true}')"
status="$(call PATCH "/${kind}/${COOLIFY_RESOURCE_UUID}/envs" "$payload")"
case "$status" in
  2??) ;;
  404) fail "IMAGE_TAG not updated (HTTP 404): the resource or its IMAGE_TAG variable does not exist; create IMAGE_TAG once in Coolify (docs/backend/deployment.md section 11.1)" ;;
  *) fail "IMAGE_TAG not updated (HTTP ${status})" ;;
esac

echo "Starting the deployment"
status="$(call POST "/deploy?uuid=${COOLIFY_RESOURCE_UUID}&force=false")"
[[ "$status" == 2?? ]] || fail "deployment not started (HTTP ${status})"
deployment="$(jq -r '.deployments[0].deployment_uuid // empty' "$body_file")"
jq -r '.deployments[]? | "  \(.message // "") resource=\(.resource_uuid // "") deployment=\(.deployment_uuid // "")"' \
  "$body_file" || true

if [[ -z "$deployment" ]]; then
  # Coolify queues application deployments; a response without a deployment UUID gives nothing to poll,
  # so the smoke check that follows is the only confirmation.
  echo "::notice title=Coolify::no deployment UUID in the response; relying on the smoke check"
  exit 0
fi

# The OpenAPI file declares "status" as a free string without an enum; its cancel operation names the end states
# "finished", "failed" and "cancelled-by-user". Any other value (queued, in progress) means "wait". To be confirmed
# on the first real deployment (docs/backend/deployment.md section 11.6).
deadline=$((SECONDS + timeout))
last=""
while ((SECONDS < deadline)); do
  status="$(call GET "/deployments/${deployment}")"
  [[ "$status" == 2?? ]] || fail "deployment ${deployment} not readable (HTTP ${status})"
  state="$(jq -r '.status // "unknown"' "$body_file")"
  if [[ "$state" != "$last" ]]; then
    echo "deployment ${deployment}: ${state}"
    last="$state"
  fi
  case "$state" in
    finished) exit 0 ;;
    failed | cancelled*) fail "deployment ${deployment} ended with status '${state}'; see its log in Coolify" ;;
  esac
  sleep "$poll_interval"
done
fail "deployment ${deployment} did not finish within ${timeout} s (last status '${last}')"
