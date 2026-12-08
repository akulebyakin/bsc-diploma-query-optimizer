#!/usr/bin/env bash
# Starts or stops the synthetic batch generator of the live ingest demonstration on the production server
# (docs/realtime/README.md, section 7; docs/backend/deployment.md, section 11.9). Run it ON the server, as a user
# that may use Docker, with live-traffic.py next to it:
#   live-demo-server.sh start https://qopt.example.org   create or re-key the project, (re)start the container
#   live-demo-server.sh stop                             remove the container and the key file; the project stays
#   live-demo-server.sh status                           container state and its last log lines
# The container is outside the Coolify resource on purpose: it uses the platform only through its public ingest
# URL, so a deployment neither starts nor stops it, and removing it changes nothing in the platform.
# The access key is generated here, stored as its SHA-256 digest in the platform database (SQL as qopt_api, as
# scripts/testing/realtime/measure.sh does) and written to a file that only the owner can read. It is never printed.
# Environment (optional): PROJECT_NAME (live-demo), INTERVAL_S (10), IMAGE (python:3.13-alpine),
#   STATE_DIR (/srv/qopt/live-demo), POSTGRES_CONTAINER (first running container whose name starts with "postgres").
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
name="qopt-live-demo"
project="${PROJECT_NAME:-live-demo}"
state="${STATE_DIR:-/srv/qopt/live-demo}"
image="${IMAGE:-python:3.13-alpine}"

case "${1:-}" in
  stop)
    docker rm -f "$name" >/dev/null 2>&1 || true
    rm -f "$state/env"
    echo "stopped; project \"$project\" and its statements stay in the platform"
    ;;
  status)
    docker ps -a --filter "name=^${name}$" --format '{{.Names}}: {{.Status}}'
    docker logs --tail 5 "$name" 2>&1 || true
    ;;
  start)
    url="${2:?usage: $0 start https://<public host>}"
    [[ -f "$here/live-traffic.py" ]] || { echo "live-traffic.py is not next to this script" >&2; exit 2; }
    pg="${POSTGRES_CONTAINER:-$(docker ps --format '{{.Names}}' | grep -m1 '^postgres' || true)}"
    [[ -n "$pg" ]] || { echo "no running postgres container found; set POSTGRES_CONTAINER" >&2; exit 2; }

    key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
    project_id="$(docker exec -i "$pg" sh -c \
      'PGPASSWORD="$QOPT_DB_API_PASSWORD" psql -h 127.0.0.1 -U qopt_api -d qopt -tA -v ON_ERROR_STOP=1 \
         -v key="$1" -v hint="$2" -v name="$3"' sh "$key" "${key: -4}" "$project" <<'SQL' | head -n1 | tr -d '[:space:]'
WITH rekeyed AS (
    UPDATE project
       SET token_sha256 = sha256(convert_to(:'key', 'UTF8')), token_hint = :'hint', token_created_at = now()
     WHERE lower(name) = lower(:'name')
 RETURNING id),
created AS (
    INSERT INTO project (name, token_sha256, token_hint)
    SELECT :'name', sha256(convert_to(:'key', 'UTF8')), :'hint'
     WHERE NOT EXISTS (SELECT 1 FROM rekeyed)
 RETURNING id)
SELECT id FROM rekeyed UNION ALL SELECT id FROM created;
SQL
)"
    [[ "$project_id" =~ ^[0-9]+$ ]] || { echo "project \"$project\" was not created" >&2; exit 1; }

    mkdir -p "$state"
    cp "$here/live-traffic.py" "$state/live-traffic.py"
    chmod 644 "$state/live-traffic.py"
    (umask 077; printf 'QOPT_DEMO_URL=%s\nQOPT_DEMO_KEY=%s\nQOPT_DEMO_INTERVAL_S=%s\n' \
      "${url%/}" "$key" "${INTERVAL_S:-10}" > "$state/env")
    unset key

    docker rm -f "$name" >/dev/null 2>&1 || true
    docker run -d --name "$name" --restart unless-stopped --memory 64m --cpus 0.25 --read-only --user 65534:65534 \
      --cap-drop ALL --security-opt no-new-privileges --env-file "$state/env" -e PYTHONUNBUFFERED=1 \
      -v "$state/live-traffic.py:/demo/live-traffic.py:ro" "$image" python /demo/live-traffic.py >/dev/null
    sleep 5
    echo "project \"$project\" has id $project_id"
    docker ps -a --filter "name=^${name}$" --format '{{.Names}}: {{.Status}}'
    docker logs --tail 5 "$name" 2>&1
    ;;
  *)
    echo "usage: $0 start https://<public host> | stop | status" >&2
    exit 2
    ;;
esac
