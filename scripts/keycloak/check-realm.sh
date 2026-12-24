#!/usr/bin/env bash
# Checks the Keycloak realm qopt (deploy/keycloak/realm-qopt.json) against a running Keycloak:
#   1. starts deploy/keycloak/compose.keycloak.yml with freshly generated secrets,
#   2. waits for /health/ready,
#   3. gets client-credentials tokens for qopt-scripts and qopt-api-admin and checks their roles,
#   4. reads the realm through the Admin REST API (as the bootstrap administrator) and checks the password
#      policy, brute-force settings, sign-up settings, theme, clients and that secrets came from the environment,
#   5. creates a throwaway user to check that the policy is enforced, that Argon2 is used and that five wrong
#      passwords on the login form lock the account,
#   6. tears everything down (also on failure).
# Needs: docker with compose, curl, jq, openssl. Usage: scripts/keycloak/check-realm.sh
# Environment: KC_HTTP_PORT (default 18080), KEEP=1 keeps the containers for inspection.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
COMPOSE_FILE="$ROOT/deploy/keycloak/compose.keycloak.yml"
PORT="${KC_HTTP_PORT:-18080}"
BASE="http://localhost:$PORT"
WORK="$(mktemp -d)"
ENV_FILE="$WORK/keycloak.env"
PROJECT="qopt-keycloak-check"
FAILURES=0

for tool in docker curl jq openssl; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done

secret() { openssl rand -hex 32; }

cat >"$ENV_FILE" <<EOF
KC_HTTP_PORT=$PORT
KC_HOSTNAME=$BASE
KC_DB_PASSWORD=$(secret)
KC_BOOTSTRAP_ADMIN_USERNAME=check-admin
KC_BOOTSTRAP_ADMIN_PASSWORD=$(secret)
QOPT_API_CLIENT_SECRET=$(secret)
QOPT_API_REDIRECT_URI=http://localhost:8081/login/oauth2/code/keycloak
QOPT_API_POST_LOGOUT_REDIRECT_URI=http://localhost:5173/
QOPT_SCRIPTS_CLIENT_SECRET=$(secret)
QOPT_API_ADMIN_CLIENT_SECRET=$(secret)
GRAFANA_CLIENT_SECRET=$(secret)
GRAFANA_REDIRECT_URI=http://localhost:3000/login/generic_oauth
GRAFANA_POST_LOGOUT_REDIRECT_URI=http://localhost:3000/login
EOF
set -a; . "$ENV_FILE"; set +a

compose() { docker compose -p "$PROJECT" -f "$COMPOSE_FILE" --env-file "$ENV_FILE" "$@"; }

cleanup() {
  local code=$?
  if [[ "${KEEP:-0}" == "1" ]]; then
    echo "KEEP=1: containers left running; env file $ENV_FILE"
  else
    compose down -v --remove-orphans >/dev/null 2>&1 || true
    rm -rf "$WORK"
  fi
  exit "$code"
}
trap cleanup EXIT

pass() { printf 'PASS  %s\n' "$1"; }
fail() { printf 'FAIL  %s\n' "$1"; FAILURES=$((FAILURES + 1)); }
# expect <description> <actual> <expected>
expect() { if [[ "$2" == "$3" ]]; then pass "$1"; else fail "$1 (expected '$3', got '$2')"; fi; }
# jwt_payload <token>: decodes the payload part of a JWT (no signature check; Keycloak issued it to us just now).
jwt_payload() {
  local p="${1#*.}"; p="${p%%.*}"; p="$(tr '_-' '/+' <<<"$p")"
  while (( ${#p} % 4 )); do p="$p="; done
  base64 -d <<<"$p"
}

echo "== Starting Keycloak (project $PROJECT, port $PORT)"
compose config --quiet
compose up -d --quiet-pull

echo "== Waiting for /health/ready"
started=$(date +%s)
for _ in $(seq 1 90); do
  status="$(docker inspect -f '{{.State.Health.Status}}' "$(compose ps -q keycloak)" 2>/dev/null || echo starting)"
  [[ "$status" == "healthy" ]] && break
  [[ "$status" == "unhealthy" ]] && break
  sleep 2
done
if [[ "$status" != "healthy" ]]; then
  compose logs keycloak | tail -50
  echo "Keycloak did not become healthy (status: $status)" >&2
  exit 1
fi
pass "Keycloak healthy after $(( $(date +%s) - started )) s"
compose logs keycloak | grep -q "Realm 'qopt' imported" && pass "realm qopt imported at start-up" \
  || fail "import message for realm qopt not found in the log"

TOKEN_URL="$BASE/realms/qopt/protocol/openid-connect/token"
client_token() { # client_token <client id> <secret>
  curl -fsS "$TOKEN_URL" -d grant_type=client_credentials --data-urlencode "client_id=$1" \
    --data-urlencode "client_secret=$2" | jq -r .access_token
}

echo "== Client credentials"
SCRIPTS_TOKEN="$(client_token qopt-scripts "$QOPT_SCRIPTS_CLIENT_SECRET")"
[[ -n "$SCRIPTS_TOKEN" && "$SCRIPTS_TOKEN" != null ]] && pass "qopt-scripts gets a client-credentials token" \
  || fail "qopt-scripts token"
SCRIPTS_CLAIMS="$(jwt_payload "$SCRIPTS_TOKEN")"
expect "qopt-scripts token issuer" "$(jq -r .iss <<<"$SCRIPTS_CLAIMS")" "$BASE/realms/qopt"
expect "qopt-scripts token azp" "$(jq -r .azp <<<"$SCRIPTS_CLAIMS")" "qopt-scripts"
expect "qopt-scripts token has no realm-management roles" \
  "$(jq -r '.resource_access["realm-management"] // "none"' <<<"$SCRIPTS_CLAIMS")" "none"
code="$(curl -s -o /dev/null -w '%{http_code}' "$TOKEN_URL" -d grant_type=client_credentials \
  -d client_id=qopt-scripts --data-urlencode 'client_secret=${QOPT_SCRIPTS_CLIENT_SECRET}')"
expect "the literal placeholder is not a valid secret" "$code" "401"
code="$(curl -s -o /dev/null -w '%{http_code}' "$TOKEN_URL" -d grant_type=client_credentials \
  -d client_id=qopt-scripts -d client_secret=wrong)"
expect "a wrong secret is refused" "$code" "401"
code="$(curl -s -o /dev/null -w '%{http_code}' "$TOKEN_URL" -d grant_type=client_credentials \
  -d client_id=qopt-api --data-urlencode "client_secret=$QOPT_API_CLIENT_SECRET")"
expect "qopt-api has no client-credentials grant" "$code" "401"

ADMIN_CLIENT_TOKEN="$(client_token qopt-api-admin "$QOPT_API_ADMIN_CLIENT_SECRET")"
ADMIN_CLAIMS="$(jwt_payload "$ADMIN_CLIENT_TOKEN")"
RM_ROLES="$(jq -c '.resource_access["realm-management"].roles | sort' <<<"$ADMIN_CLAIMS")"
expect "qopt-api-admin token has the Admin API audience (scope kc-admin-api)" \
  "$(jq -r --arg a "$BASE/admin/realms/qopt" '[.aud] | flatten | index($a) != null' <<<"$ADMIN_CLAIMS")" "true"
expect "qopt-api-admin realm-management roles (view-users expands to query-*)" "$RM_ROLES" \
  '["manage-users","query-groups","query-users","view-users"]'
code="$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ADMIN_CLIENT_TOKEN" \
  "$BASE/admin/realms/qopt/users?max=1")"
expect "qopt-api-admin may list users" "$code" "200"
code="$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ADMIN_CLIENT_TOKEN" \
  "$BASE/admin/realms/qopt/clients")"
expect "qopt-api-admin may not read clients" "$code" "403"

echo "== Realm settings through the Admin REST API"
ADMIN_TOKEN="$(curl -fsS "$BASE/realms/master/protocol/openid-connect/token" -d grant_type=password \
  -d client_id=admin-cli --data-urlencode "username=$KC_BOOTSTRAP_ADMIN_USERNAME" \
  --data-urlencode "password=$KC_BOOTSTRAP_ADMIN_PASSWORD" | jq -r .access_token)"
api() { curl -fsS -H "Authorization: Bearer $ADMIN_TOKEN" "$BASE/admin/realms/qopt$1"; }
REALM="$(api "")"
r() { jq -r "$1" <<<"$REALM"; }
expect "passwordPolicy" "$(r .passwordPolicy)" \
  "length(7) and regexPattern(.*[A-Za-z].*) and specialChars(1) and notUsername and passwordHistory(3) and hashAlgorithm(argon2)"
expect "bruteForceProtected" "$(r .bruteForceProtected)" "true"
expect "bruteForceStrategy" "$(r .bruteForceStrategy)" "MULTIPLE"
expect "failureFactor" "$(r .failureFactor)" "5"
expect "permanentLockout" "$(r .permanentLockout)" "false"
expect "waitIncrementSeconds" "$(r .waitIncrementSeconds)" "60"
expect "maxFailureWaitSeconds" "$(r .maxFailureWaitSeconds)" "900"
expect "maxDeltaTimeSeconds" "$(r .maxDeltaTimeSeconds)" "43200"
expect "registrationAllowed" "$(r .registrationAllowed)" "true"
expect "registrationEmailAsUsername" "$(r .registrationEmailAsUsername)" "true"
expect "resetPasswordAllowed" "$(r .resetPasswordAllowed)" "true"
expect "verifyEmail" "$(r .verifyEmail)" "false"
expect "sslRequired" "$(r .sslRequired)" "external"
expect "loginTheme" "$(r .loginTheme)" "qopt"
expect "displayName" "$(r .displayName)" "Query Optimizer"

CLIENTS="$(api /clients)"
client() { jq -c --arg id "$1" '.[] | select(.clientId == $id)' <<<"$CLIENTS"; }
c() { jq -r "$2" <<<"$(client "$1")"; }
for id in qopt-api qopt-scripts qopt-api-admin grafana; do
  [[ -n "$(client "$id")" ]] && pass "client $id exists" || fail "client $id missing"
  expect "$id is confidential" "$(c "$id" .publicClient)" "false"
  expect "$id has no direct access grants" "$(c "$id" .directAccessGrantsEnabled)" "false"
  expect "$id has no implicit flow" "$(c "$id" .implicitFlowEnabled)" "false"
done
expect "qopt-api standard flow" "$(c qopt-api .standardFlowEnabled)" "true"
expect "qopt-api no service account" "$(c qopt-api .serviceAccountsEnabled)" "false"
expect "qopt-api PKCE method" "$(c qopt-api '.attributes["pkce.code.challenge.method"]')" "S256"
expect "qopt-api redirect URIs" "$(c qopt-api '.redirectUris | join(",")')" "$QOPT_API_REDIRECT_URI"
expect "qopt-api post-logout redirect" "$(c qopt-api '.attributes["post.logout.redirect.uris"]')" \
  "$QOPT_API_POST_LOGOUT_REDIRECT_URI"
expect "qopt-api front-channel logout off" "$(c qopt-api .frontchannelLogout)" "false"
for id in qopt-scripts qopt-api-admin; do
  expect "$id service account only: standard flow off" "$(c "$id" .standardFlowEnabled)" "false"
  expect "$id service account on" "$(c "$id" .serviceAccountsEnabled)" "true"
done
expect "grafana standard flow" "$(c grafana .standardFlowEnabled)" "true"
expect "grafana redirect URIs" "$(c grafana '.redirectUris | join(",")')" "$GRAFANA_REDIRECT_URI"
GRAFANA_ROLES="$(api "/clients/$(c grafana .id)/roles" | jq -c '[.[].name] | sort')"
expect "grafana client roles" "$GRAFANA_ROLES" '["grafana-admin","grafana-viewer"]'

check_secret() { # check_secret <client id> <expected value>
  local value
  value="$(api "/clients/$(c "$1" .id)/client-secret" | jq -r .value)"
  if [[ "$value" == "$2" ]]; then pass "$1 secret comes from the environment"; else fail "$1 secret differs"; fi
}
check_secret qopt-api "$QOPT_API_CLIENT_SECRET"
check_secret qopt-scripts "$QOPT_SCRIPTS_CLIENT_SECRET"
check_secret qopt-api-admin "$QOPT_API_ADMIN_CLIENT_SECRET"
check_secret grafana "$GRAFANA_CLIENT_SECRET"
expect "no users in the realm after import (service accounts excluded)" "$(api /users/count)" "0"

echo "== Password policy, hashing and lockout on a throwaway user"
# registrationEmailAsUsername: the e-mail is the user name
EMAIL="policy-check@example.invalid"
USERNAME="$EMAIL"
curl -fsS -o /dev/null -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  "$BASE/admin/realms/qopt/users" \
  -d "{\"username\":\"$USERNAME\",\"email\":\"$EMAIL\",\"firstName\":\"Policy\",\"lastName\":\"Check\",\"enabled\":true}"
USER_ID="$(api "/users?username=$USERNAME&exact=true" | jq -r '.[0].id')"
set_password() { # set_password <password> -> HTTP status
  curl -s -o "$WORK/pw.json" -w '%{http_code}' -X PUT -H "Authorization: Bearer $ADMIN_TOKEN" \
    -H 'Content-Type: application/json' "$BASE/admin/realms/qopt/users/$USER_ID/reset-password" \
    -d "$(jq -n --arg v "$1" '{type:"password",temporary:false,value:$v}')"
}
expect "6-character password refused" "$(set_password 'Abcde!')" "400"
expect "password without a symbol refused" "$(set_password 'Abcdefgh1')" "400"
expect "password without a Latin letter refused" "$(set_password '1234567!')" "400"
expect "7 characters with a Latin letter and a symbol accepted" "$(set_password 'abcdef!')" "204"
expect "password equal to the user name refused" "$(set_password "$USERNAME")" "400"
GOOD_PASSWORD="Pw-$(openssl rand -hex 8)"
expect "long password accepted" "$(set_password "$GOOD_PASSWORD")" "204"
expect "reusing the current password refused (history)" "$(set_password "$GOOD_PASSWORD")" "400"
ALGORITHM="$(api "/users/$USER_ID/credentials" | jq -r '.[] | select(.type=="password") | .credentialData' \
  | jq -r .algorithm)"
expect "stored hash algorithm" "$ALGORITHM" "argon2"

# Sign-in on the real login form: authorization code flow with PKCE (S256).
urlenc() { jq -rn --arg u "$1" '$u|@uri'; }
auth_url() { # auth_url <client id> <redirect uri> <challenge>
  printf '%s' "$BASE/realms/qopt/protocol/openid-connect/auth?client_id=$1&response_type=code&scope=openid"
  printf '%s' "&redirect_uri=$(urlenc "$2")&code_challenge=$3&code_challenge_method=S256&state=check"
}
new_verifier() { openssl rand -hex 48; }
challenge_of() { printf '%s' "$1" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '='; }
form_action() { grep -o 'action="[^"]*"' | head -1 | sed 's/^action="//; s/"$//; s/&amp;/\&/g'; }
# submit_login <cookie jar> <auth url> <password> -> prints the Location header of the answer (empty if none)
submit_login() {
  local action
  action="$(curl -fsS -c "$1" -b "$1" "$2" | form_action)"
  curl -s -o /dev/null -D - -c "$1" -b "$1" "$action" --data-urlencode "username=$USERNAME" \
    --data-urlencode "password=$3" -d credentialId= | tr -d '\r' | sed -n 's/^[Ll]ocation: //p'
}
code_from() { sed -n 's/.*[?&]code=\([^&]*\).*/\1/p' <<<"$1"; }
redeem() { # redeem <client id> <secret> <redirect uri> <code> <verifier> -> token response
  curl -sS "$TOKEN_URL" -d grant_type=authorization_code --data-urlencode "client_id=$1" \
    --data-urlencode "client_secret=$2" --data-urlencode "redirect_uri=$3" --data-urlencode "code=$4" \
    --data-urlencode "code_verifier=$5"
}

LOCATION="$(curl -s -o /dev/null -D - "$BASE/realms/qopt/protocol/openid-connect/auth?client_id=qopt-api&response_type=code&scope=openid&redirect_uri=$(urlenc "$QOPT_API_REDIRECT_URI")&state=check" \
  | tr -d '\r' | sed -n 's/^[Ll]ocation: //p')"
[[ "$LOCATION" == *"error=invalid_request"* && "$LOCATION" == *"code_challenge"* ]] \
  && pass "qopt-api authorization request without PKCE refused (invalid_request)" \
  || fail "qopt-api authorization request without PKCE not refused: $LOCATION"
code="$(curl -s -o /dev/null -w '%{http_code}' "$(auth_url qopt-api http://evil.example/cb "$(challenge_of x)")")"
expect "unregistered redirect URI refused" "$code" "400"

JAR="$WORK/session.txt"
VERIFIER="$(new_verifier)"
URL="$(auth_url qopt-api "$QOPT_API_REDIRECT_URI" "$(challenge_of "$VERIFIER")")"
PAGE="$(curl -fsS -c "$JAR" -b "$JAR" "$URL")"
grep -q '<title>Sign in to Query Optimizer</title>' <<<"$PAGE" && pass "login page title" || fail "login page title"
grep -q 'login/qopt/css/qopt.css' <<<"$PAGE" && pass "login page uses the qopt theme stylesheet" \
  || fail "qopt stylesheet not linked"
grep -q 'login-actions/reset-credentials' <<<"$PAGE" && pass "login page offers password reset" \
  || fail "no password reset link"
grep -q 'login-actions/registration' <<<"$PAGE" && pass "login page offers registration (ADR 0067)" \
  || fail "login page offers no registration"
CODE="$(code_from "$(submit_login "$JAR" "$URL" "$GOOD_PASSWORD")")"
[[ -n "$CODE" ]] && pass "qopt-api sign-in returns an authorization code" || fail "no authorization code"
code="$(redeem qopt-api "$QOPT_API_CLIENT_SECRET" "$QOPT_API_REDIRECT_URI" "$CODE" "wrong-$VERIFIER" | jq -r .error)"
expect "code with a wrong PKCE verifier refused" "$code" "invalid_grant"
# Second request with the SSO session cookie: Keycloak answers with a redirect carrying a new code, no form.
VERIFIER="$(new_verifier)"
URL="$(auth_url qopt-api "$QOPT_API_REDIRECT_URI" "$(challenge_of "$VERIFIER")")"
CODE="$(code_from "$(curl -s -o /dev/null -D - -c "$JAR" -b "$JAR" "$URL" | tr -d '\r' | sed -n 's/^[Ll]ocation: //p')")"
TOKENS="$(redeem qopt-api "$QOPT_API_CLIENT_SECRET" "$QOPT_API_REDIRECT_URI" "$CODE" "$VERIFIER")"
ID_CLAIMS="$(jwt_payload "$(jq -r .id_token <<<"$TOKENS")")"
expect "qopt-api ID token subject is the user" "$(jq -r .sub <<<"$ID_CLAIMS")" "$USER_ID"
expect "qopt-api ID token carries the e-mail" "$(jq -r .email <<<"$ID_CLAIMS")" "$EMAIL"
expect "qopt-api access token carries no realm roles (authorization stays in the platform)" \
  "$(jwt_payload "$(jq -r .access_token <<<"$TOKENS")" | jq -r '.realm_access // "none"')" "none"

# Grafana: the user gets grafana-viewer; the ID token carries it in grafana_roles.
GRAFANA_ID="$(c grafana .id)"
VIEWER="$(api "/clients/$GRAFANA_ID/roles/grafana-viewer")"
curl -fsS -o /dev/null -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  "$BASE/admin/realms/qopt/users/$USER_ID/role-mappings/clients/$GRAFANA_ID" -d "[$VIEWER]"
GJAR="$WORK/grafana.txt"
VERIFIER="$(new_verifier)"
URL="$(auth_url grafana "$GRAFANA_REDIRECT_URI" "$(challenge_of "$VERIFIER")")"
CODE="$(code_from "$(submit_login "$GJAR" "$URL" "$GOOD_PASSWORD")")"
TOKENS="$(redeem grafana "$GRAFANA_CLIENT_SECRET" "$GRAFANA_REDIRECT_URI" "$CODE" "$VERIFIER")"
expect "grafana ID token roles claim" \
  "$(jwt_payload "$(jq -r .id_token <<<"$TOKENS")" | jq -c '.grafana_roles')" '["grafana-viewer"]'

# Brute force: wrong passwords on the form, slower than quickLoginCheckMilliSeconds (1 s), so the failure
# counter and failureFactor decide (quick successive failures would lock earlier by the quick-login rule).
LJAR="$WORK/lockout.txt"
URL="$(auth_url qopt-api "$QOPT_API_REDIRECT_URI" "$(challenge_of "$(new_verifier)")")"
for n in 1 2 3 4 5; do
  submit_login "$LJAR" "$URL" "wrong-$(openssl rand -hex 4)" >/dev/null
  if (( n == 4 )); then
    expect "not locked after 4 failures" "$(api "/attack-detection/brute-force/users/$USER_ID" | jq -r .disabled)" \
      "false"
  fi
  sleep 1.2
done
ATTACK="$(api "/attack-detection/brute-force/users/$USER_ID")"
expect "failures counted" "$(jq -r .numFailures <<<"$ATTACK")" "5"
expect "account temporarily locked after 5 failures" "$(jq -r .disabled <<<"$ATTACK")" "true"
LOCKED="$(submit_login "$LJAR" "$URL" "$GOOD_PASSWORD")"
[[ -z "$(code_from "$LOCKED")" ]] && pass "correct password refused while locked" \
  || fail "locked account signed in"

echo "== Resources"
MEM="$(docker stats --no-stream --format '{{.MemUsage}}' "$(compose ps -q keycloak)")"
echo "INFO  Keycloak memory after the checks: $MEM"

echo
if (( FAILURES > 0 )); then echo "$FAILURES check(s) failed"; exit 1; fi
echo "All checks passed"
