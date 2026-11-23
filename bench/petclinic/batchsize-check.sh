#!/usr/bin/env bash
# Captures the SQL that Hibernate emits for the PetClinic Pet.visits N+1 once the ORM fix is applied
# (@BatchSize(size = 20), batchsize-visits.patch). Used to choose the form of the N+1 after-variant in qopt-replay
# (ADR 0005 amendment). Same pinned PetClinic, image and scaled data as spike.sh; nothing is measured.
#
# Usage: bench/petclinic/batchsize-check.sh   (report written to bench/petclinic/results/)
# Requirements: bash, git, curl, a JDK 17+, a running Docker daemon.
set -euo pipefail

PETCLINIC_REPO="${PETCLINIC_REPO:-https://github.com/spring-projects/spring-petclinic.git}"
PETCLINIC_COMMIT="${PETCLINIC_COMMIT:-66747e344ec6d4ec5fce2c603c1b61eeeadda8ff}"
PG_IMAGE="${PG_IMAGE:-postgres:18.0@sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c}"
PG_PORT="${PG_PORT:-55433}"
APP_PORT="${APP_PORT:-18081}"
PROBE_URLS=("/owners?lastName=Abc" "/owners?lastName=&page=3")

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$HERE/../.." && pwd)"
WORK="${BATCH_WORK_DIR:-$HERE/target/batchsize}"
RESULTS="$HERE/results"
STAMP="$(date +%Y%m%d-%H%M%S)"
REPORT="$RESULTS/batchsize-$STAMP.txt"
CONTAINER="qopt-batchsize-pg-$STAMP"
APP_LOG="$WORK/app-$STAMP.log"
APP_PID=""

log() { echo "$*" | tee -a "$REPORT"; }
psql_db() { local db="$1"; shift; docker exec -i "$CONTAINER" psql -U petclinic -d "$db" -v ON_ERROR_STOP=1 "$@"; }
cleanup() {
  if [[ -n "$APP_PID" ]]; then kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; fi
  docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
}
trap cleanup EXIT
mkdir -p "$WORK" "$RESULTS"
: > "$REPORT"

log "== Environment =="
log "date:              $(date -u +%Y-%m-%dT%H:%M:%SZ)"
log "repository commit: $(git -C "$REPO_ROOT" rev-parse HEAD)"
log "petclinic commit:  $PETCLINIC_COMMIT + batchsize-visits.patch"
log "java:              $(java -version 2>&1 | sed -n 2p)"

if [[ ! -d "$WORK/spring-petclinic/.git" ]]; then
  git clone -q "$PETCLINIC_REPO" "$WORK/spring-petclinic"
fi
git -C "$WORK/spring-petclinic" checkout -q --force "$PETCLINIC_COMMIT"
git -C "$WORK/spring-petclinic" apply "$HERE/batchsize-visits.patch"
(cd "$WORK/spring-petclinic" && ./mvnw -q -B package -DskipTests -Dcheckstyle.skip -Dspring-javaformat.skip=true)
git -C "$WORK/spring-petclinic" checkout -q --force "$PETCLINIC_COMMIT"
JARS=("$WORK"/spring-petclinic/target/spring-petclinic-*.jar)
JAR="${JARS[0]}"
SQL_DIR="$WORK/spring-petclinic/src/main/resources/db/postgres"

# throwaway container: random password per run, passed to PetClinic as POSTGRES_PASS
PG_PASSWORD="$(openssl rand -hex 16)"
docker run -d --name "$CONTAINER" -e POSTGRES_PASSWORD="$PG_PASSWORD" -e POSTGRES_USER=petclinic \
  -e POSTGRES_DB=petclinic -p "127.0.0.1:$PG_PORT:5432" "$PG_IMAGE" >/dev/null
for _ in $(seq 1 60); do docker exec "$CONTAINER" pg_isready -U petclinic -d petclinic -h 127.0.0.1 >/dev/null 2>&1 && break; sleep 1; done
sleep 2
for _ in $(seq 1 30); do docker exec "$CONTAINER" pg_isready -U petclinic -d petclinic -h 127.0.0.1 >/dev/null 2>&1 && break; sleep 1; done
cat "$SQL_DIR/schema.sql" "$SQL_DIR/data.sql" | psql_db petclinic -q >/dev/null
psql_db petclinic -q < "$HERE/scale-data.sql" >/dev/null
log "image:             $PG_IMAGE"
log "server:            $(psql_db petclinic -Atc 'show server_version')"

POSTGRES_PASS="$PG_PASSWORD" POSTGRES_URL="jdbc:postgresql://localhost:$PG_PORT/petclinic" java -jar "$JAR" --spring.profiles.active=postgres \
  --spring.sql.init.mode=never --server.port="$APP_PORT" --logging.level.org.hibernate.SQL=debug \
  --logging.level.org.hibernate.orm.jdbc.bind=trace > "$APP_LOG" 2>&1 &
APP_PID=$!
for _ in $(seq 1 120); do
  curl -s -o /dev/null "localhost:$APP_PORT/" && break
  kill -0 "$APP_PID" 2>/dev/null || { echo "PetClinic exited, see $APP_LOG" >&2; exit 1; }
  sleep 1
done
log "hibernate:         $(grep -o 'Hibernate ORM core version [^ ]*' "$APP_LOG" | head -1)"
sleep 2
for url in "${PROBE_URLS[@]}"; do
  start=$(wc -l < "$APP_LOG")
  t=$(curl -s -o /dev/null -w '%{http_code}' "localhost:$APP_PORT$url")
  sleep 1
  log ""
  log "== GET $url (http $t) =="
  log "statements: $(tail -n +"$((start + 1))" "$APP_LOG" | grep -c 'org.hibernate.SQL' || true)"
  tail -n +"$((start + 1))" "$APP_LOG" | grep -E 'org\.hibernate\.SQL|org\.hibernate\.orm\.jdbc\.bind' \
    | sed -E 's/.*org\.hibernate\.SQL[^:]*: /SQL  /; s/.*org\.hibernate\.orm\.jdbc\.bind[^:]*: /BIND /' \
    | grep -E -A3 '^SQL .*visits' | tee -a "$REPORT" >/dev/null
done
