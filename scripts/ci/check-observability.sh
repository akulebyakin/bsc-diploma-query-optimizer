#!/usr/bin/env bash
# Static checks of the observability configuration in deploy/ (ADR 0023, docs/backend/observability.md).
# Runs the official tools in their Docker images, with the same tags as deploy/compose.observability.yml:
#   promtool check config, promtool check rules, promtool test rules   (prom/prometheus)
#   amtool check-config, amtool template render                        (prom/alertmanager)
#   loki -verify-config                                                (grafana/loki)
#   alloy fmt                                                          (grafana/alloy)
# plus JSON validity of the dashboards and `docker compose config` with placeholder values.
# Needs Docker. Exit code 0 = all checks passed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEPLOY="$ROOT/deploy"
COMPOSE="$DEPLOY/compose.observability.yml"

image_of() {
  local tag
  tag="$(grep -E "^\s+image:\s+$1:" "$COMPOSE" | head -n1 | awk '{print $2}')"
  [[ -n "$tag" ]] || { echo "no image $1 in $COMPOSE" >&2; exit 2; }
  echo "$tag"
}
PROMETHEUS_IMAGE="$(image_of prom/prometheus)"
ALERTMANAGER_IMAGE="$(image_of prom/alertmanager)"
LOKI_IMAGE="$(image_of grafana/loki)"
ALLOY_IMAGE="$(image_of grafana/alloy)"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
chmod 0755 "$WORK"

step() { printf '\n== %s\n' "$*"; }

step "promtool check config ($PROMETHEUS_IMAGE)"
docker run --rm \
  -v "$DEPLOY/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro" \
  -v "$DEPLOY/prometheus/alerts.yml:/etc/prometheus/alerts.yml:ro" \
  --entrypoint promtool "$PROMETHEUS_IMAGE" check config /etc/prometheus/prometheus.yml

step "promtool check rules"
docker run --rm -v "$DEPLOY/prometheus:/rules:ro" -w /rules \
  --entrypoint promtool "$PROMETHEUS_IMAGE" check rules alerts.yml

step "promtool test rules"
docker run --rm -v "$DEPLOY/prometheus:/rules:ro" -w /rules \
  --entrypoint promtool "$PROMETHEUS_IMAGE" test rules alerts.test.yml

step "amtool check-config ($ALERTMANAGER_IMAGE)"
# alertmanager.yml carries the placeholder that entrypoint.sh fills from TELEGRAM_CHAT_ID; render it the same way.
count="$(grep -cE '^\s+chat_id: \$\{TELEGRAM_CHAT_ID\}$' "$DEPLOY/alertmanager/alertmanager.yml" || true)"
[[ "$count" == "1" ]] || { echo "alertmanager.yml needs exactly one line 'chat_id: \${TELEGRAM_CHAT_ID}' (found $count)" >&2; exit 1; }
mkdir -p "$WORK/am"
cp "$DEPLOY/alertmanager/telegram.tmpl" "$WORK/am/"
sed 's/\${TELEGRAM_CHAT_ID}/-1001234567890/' "$DEPLOY/alertmanager/alertmanager.yml" > "$WORK/am/alertmanager.yml"
printf 'placeholder-token\n' > "$WORK/token"
chmod -R a+rX "$WORK"
docker run --rm \
  -v "$WORK/am:/etc/alertmanager:ro" \
  -v "$WORK/token:/run/secrets/telegram_bot_token:ro" \
  --entrypoint amtool "$ALERTMANAGER_IMAGE" check-config /etc/alertmanager/alertmanager.yml

step "amtool template render (Telegram message with example data)"
docker run --rm -v "$DEPLOY/alertmanager:/etc/alertmanager:ro" \
  --entrypoint amtool "$ALERTMANAGER_IMAGE" template render \
  --template.glob=/etc/alertmanager/telegram.tmpl \
  --template.text='{{ template "qopt.telegram.message" . }}'

step "loki -verify-config ($LOKI_IMAGE)"
docker run --rm -v "$DEPLOY/loki/config.yml:/etc/loki/config.yml:ro" \
  "$LOKI_IMAGE" -config.file=/etc/loki/config.yml -verify-config
echo "  SUCCESS"

step "alloy fmt ($ALLOY_IMAGE)"
docker run --rm -v "$DEPLOY/alloy/config.alloy:/etc/alloy/config.alloy:ro" \
  "$ALLOY_IMAGE" fmt /etc/alloy/config.alloy > "$WORK/config.alloy"
if ! diff -u "$DEPLOY/alloy/config.alloy" "$WORK/config.alloy"; then
  echo "deploy/alloy/config.alloy is not formatted (alloy fmt); see the diff above" >&2
  exit 1
fi
echo "  SUCCESS"

step "Grafana dashboards are valid JSON with unique UIDs"
python3 - "$DEPLOY/grafana/dashboards" <<'PY'
import json, pathlib, sys
uids = {}
for path in sorted(pathlib.Path(sys.argv[1]).glob("*.json")):
    dashboard = json.loads(path.read_text(encoding="utf-8"))
    uid = dashboard.get("uid")
    if not uid or uid in uids:
        sys.exit(f"{path.name}: missing or duplicate uid {uid!r}")
    uids[uid] = path.name
    for panel in dashboard.get("panels", []):
        for target in panel.get("targets", []):
            if target.get("datasource", {}).get("uid") not in ("prometheus", "loki"):
                sys.exit(f"{path.name}: panel {panel.get('title')!r} uses an unprovisioned data source")
    print(f"  {path.name}: uid {uid}, {len(dashboard.get('panels', []))} panels")
if len(uids) != 5:
    sys.exit(f"expected 5 dashboards, found {len(uids)}")
PY

step "docker compose config (placeholder values)"
TELEGRAM_CHAT_ID=-1001234567890 \
TELEGRAM_BOT_TOKEN_FILE="$WORK/token" \
GRAFANA_ADMIN_PASSWORD=placeholder \
GRAFANA_OAUTH_CLIENT_SECRET=placeholder \
POSTGRES_EXPORTER_PASSWORD=placeholder \
  docker compose -f "$COMPOSE" config --quiet
echo "  SUCCESS"

printf '\nAll observability checks passed.\n'
