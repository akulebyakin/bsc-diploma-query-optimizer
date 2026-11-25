#!/usr/bin/env bash
# Load test of the main read endpoints (issue #121, docs/testing/README.md). Starts a throwaway PostgreSQL 18.0
# container set up like docker-compose.yml (roles from docs/database/sql/01_roles.sql), the platform jar with the
# demo data on port 18080, and k6 in a container; writes the k6 summary to docs/testing/load/. Every password is
# generated for this run only and never written to a file. Needs Docker and JDK 25.
set -euo pipefail
cd "$(dirname "$0")/../../.."
K6_IMAGE="grafana/k6:1.0.0"
PG_IMAGE="postgres:18.0"
DB_PORT=55488
APP_PORT=18080
NAME="qopt-load-db"
OUT="docs/testing/load"
STAMP="$(date -u +%Y-%m-%dT%H%MZ)"

rand() { openssl rand -hex 16; }
export QOPT_DB_ADMIN_PASSWORD="$(rand)" QOPT_DB_APP_PASSWORD="$(rand)" QOPT_DB_REPORT_PASSWORD="$(rand)"
export QOPT_DB_API_PASSWORD="$(rand)" QOPT_DB_INGEST_PASSWORD="$(rand)" QOPT_DB_WORKER_PASSWORD="$(rand)"
export QOPT_DB_KEYCLOAK_PASSWORD="$(rand)"
SUPERUSER_PASSWORD="$(rand)"
export QOPT_ADMIN_USER="load-admin@example.org" QOPT_ADMIN_PASSWORD="$(rand)"

cleanup() {
  [ -n "${APP_PID:-}" ] && kill "$APP_PID" 2>/dev/null || true
  docker rm -f "$NAME" >/dev/null 2>&1 || true
}
trap cleanup EXIT

docker rm -f "$NAME" >/dev/null 2>&1 || true
# files are copied into the container instead of mounted, so the script also works where the Docker VM does not
# share the checkout's folder (e.g. colima outside the home directory)
docker create --name "$NAME" -p "127.0.0.1:${DB_PORT}:5432" \
  -e POSTGRES_PASSWORD="$SUPERUSER_PASSWORD" \
  -e QOPT_DB_ADMIN_PASSWORD -e QOPT_DB_APP_PASSWORD -e QOPT_DB_REPORT_PASSWORD \
  -e QOPT_DB_API_PASSWORD -e QOPT_DB_INGEST_PASSWORD -e QOPT_DB_WORKER_PASSWORD -e QOPT_DB_KEYCLOAK_PASSWORD \
  "$PG_IMAGE" >/dev/null
SQL_DIR="$(mktemp -d)"
cp docs/database/sql/01_roles.sql "$SQL_DIR/" && chmod 755 "$SQL_DIR" && chmod 644 "$SQL_DIR/01_roles.sql"
docker cp docker/db-init/01_roles.sh "$NAME:/docker-entrypoint-initdb.d/01_roles.sh"
docker cp "$SQL_DIR" "$NAME:/qopt-sql"
rm -rf "$SQL_DIR"
docker start "$NAME" >/dev/null
ready=no
for _ in $(seq 1 90); do
  if docker exec "$NAME" psql -U postgres -d qopt -Atc "SELECT 1" >/dev/null 2>&1; then ready=yes; break; fi
  sleep 1
done
[ "$ready" = yes ] || { echo "database did not start:"; docker logs "$NAME" | tail -20; exit 1; }

./mvnw -B -ntp -q -pl qopt-platform -am package -DskipTests -Djacoco.skip -Dcheckstyle.skip -Dspotbugs.skip
JAR="$(ls qopt-platform/target/qopt-platform-*.jar | grep -v original | head -1)"
QOPT_DB_URL="jdbc:postgresql://127.0.0.1:${DB_PORT}/qopt" QOPT_PORT="$APP_PORT" SPRING_PROFILES_ACTIVE=demo \
  QOPT_VERIFICATION_WORKER_ENABLED=false java -jar "$JAR" > "target-load-platform.log" 2>&1 &
APP_PID=$!
for _ in $(seq 1 120); do
  code="$(curl -s -o /dev/null -w '%{http_code}' -u "$QOPT_ADMIN_USER:$QOPT_ADMIN_PASSWORD" \
    "http://127.0.0.1:${APP_PORT}/api/v1/projects/1/problems" || true)"
  [ "$code" = "200" ] || [ "$code" = "404" ] && break
  sleep 1
done
PROJECT_IDS="$(docker exec "$NAME" psql -U postgres -d qopt -Atc "SELECT string_agg(id::text, ',' ORDER BY id) FROM project")"
echo "projects: $PROJECT_IDS"

mkdir -p "$OUT"
K6="qopt-load-k6"
docker rm -f "$K6" >/dev/null 2>&1 || true
docker create --name "$K6" --add-host=host.docker.internal:host-gateway \
  -e BASE_URL="http://host.docker.internal:${APP_PORT}" -e PROJECT_IDS="$PROJECT_IDS" \
  -e ADMIN_USER="$QOPT_ADMIN_USER" -e ADMIN_PASSWORD="$QOPT_ADMIN_PASSWORD" \
  "$K6_IMAGE" run --summary-export /tmp/summary.json /tmp/read-endpoints.js >/dev/null
docker cp scripts/testing/load/read-endpoints.js "$K6:/tmp/read-endpoints.js"
set +e
docker start -a "$K6" | tee "$OUT/k6-output-${STAMP}.txt"
K6_STATUS=${PIPESTATUS[0]}
set -e
docker cp "$K6:/tmp/summary.json" "$OUT/summary-${STAMP}.json" || true
docker rm -f "$K6" >/dev/null
echo "k6 exit status: $K6_STATUS (99 = a threshold was crossed)"
echo "results: $OUT/summary-${STAMP}.json"
exit "$K6_STATUS"
