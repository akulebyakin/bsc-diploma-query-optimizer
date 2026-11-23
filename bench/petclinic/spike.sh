#!/usr/bin/env bash
# Reruns the Spring PetClinic spike (see README.md in this directory):
#   1. builds PetClinic at a pinned commit,
#   2. creates the scaled data set twice and checks that it is deterministic,
#   3. starts PetClinic on the scaled data and counts SQL statements per request
#      from the Hibernate SQL log (N+1 check),
#   4. shows execution plans for the owner search with and without a
#      text_pattern_ops index (missing-index check).
# Everything runs locally in Docker; the target PostgreSQL container is removed at the end.
# Timings in the report are single runs and are NOT measurements of an effect.
#
# Usage: bench/petclinic/spike.sh            (report written to bench/petclinic/results/)
# Requirements: bash, git, curl, a JDK 17+ (java, jar), a running Docker daemon.
set -euo pipefail

PETCLINIC_REPO="${PETCLINIC_REPO:-https://github.com/spring-projects/spring-petclinic.git}"
PETCLINIC_COMMIT="${PETCLINIC_COMMIT:-66747e344ec6d4ec5fce2c603c1b61eeeadda8ff}"
PG_IMAGE="${PG_IMAGE:-postgres:18.0}"
PG_PORT="${PG_PORT:-55432}"
APP_PORT="${APP_PORT:-18080}"
PROBE_REPEATS="${PROBE_REPEATS:-3}"
PROBE_URLS=("/owners?lastName=Abc" "/owners?lastName=&page=3" "/owners/500")
SEARCH_PREFIX="${SEARCH_PREFIX:-Abc}"

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$HERE/../.." && pwd)"
WORK="${SPIKE_WORK_DIR:-$HERE/target/spike}"
RESULTS="$HERE/results"
STAMP="$(date +%Y%m%d-%H%M%S)"
REPORT="$RESULTS/spike-$STAMP.txt"
CONTAINER="qopt-spike-pg-$STAMP"
APP_LOG="$WORK/app-$STAMP.log"
APP_PID=""

log() { echo "$*" | tee -a "$REPORT"; }
section() { log ""; log "== $* =="; }
psql_db() { local db="$1"; shift; docker exec -i "$CONTAINER" psql -U petclinic -d "$db" -v ON_ERROR_STOP=1 "$@"; }

cleanup() {
  if [[ -n "$APP_PID" ]]; then kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; fi
  docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
}
trap cleanup EXIT

for cmd in git curl java jar docker; do
  command -v "$cmd" >/dev/null || { echo "missing command: $cmd" >&2; exit 1; }
done
docker info >/dev/null 2>&1 || { echo "Docker daemon is not reachable; start it (e.g. 'colima start') and rerun." >&2; exit 1; }
mkdir -p "$WORK" "$RESULTS"
: > "$REPORT"

section "Environment"
log "date:              $(date -u +%Y-%m-%dT%H:%M:%SZ)"
DIRTY="$(git -C "$REPO_ROOT" status --porcelain -- bench/petclinic ':!bench/petclinic/results')"
log "repository commit: $(git -C "$REPO_ROOT" rev-parse HEAD)${DIRTY:+ (bench/petclinic has uncommitted changes)}"
log "petclinic commit:  $PETCLINIC_COMMIT"
log "os:                $(uname -sr) $(uname -m)"
log "java:              $(java -version 2>&1 | sed -n 2p)"
log "docker server:     $(docker info --format '{{.ServerVersion}} ({{.NCPU}} CPU, {{.MemTotal}} bytes)')"

section "Build PetClinic"
if [[ ! -d "$WORK/spring-petclinic/.git" ]]; then
  git clone -q "$PETCLINIC_REPO" "$WORK/spring-petclinic"
fi
git -C "$WORK/spring-petclinic" fetch -q origin
git -C "$WORK/spring-petclinic" checkout -q "$PETCLINIC_COMMIT"
(cd "$WORK/spring-petclinic" && ./mvnw -q -B package -DskipTests -Dcheckstyle.skip)
JARS=("$WORK"/spring-petclinic/target/spring-petclinic-*.jar)
JAR="${JARS[0]}"
[[ -f "$JAR" ]] || { echo "PetClinic jar not found in $WORK/spring-petclinic/target" >&2; exit 1; }
log "jar: $(basename "$JAR") (PetClinic tests skipped)"
SQL_DIR="$WORK/spring-petclinic/src/main/resources/db/postgres"

section "PostgreSQL"
# throwaway container: random password per run, passed to PetClinic as POSTGRES_PASS
PG_PASSWORD="$(openssl rand -hex 16)"
docker run -d --name "$CONTAINER" -e POSTGRES_PASSWORD="$PG_PASSWORD" -e POSTGRES_USER=petclinic \
  -e POSTGRES_DB=petclinic -p "127.0.0.1:$PG_PORT:5432" "$PG_IMAGE" >/dev/null
wait_for_postgres() {
  for _ in $(seq 1 "$1"); do
    docker exec "$CONTAINER" pg_isready -U petclinic -d petclinic >/dev/null 2>&1 && return 0
    sleep 1
  done
  echo "PostgreSQL did not become ready within $1 s; see 'docker logs $CONTAINER'" >&2
  exit 1
}
wait_for_postgres 60
sleep 2 # the official image restarts the server once after initialisation
wait_for_postgres 30
log "image:     $PG_IMAGE"
log "repo digest: $(docker image inspect --format '{{join .RepoDigests " "}}' "$PG_IMAGE")"
log "image id:  $(docker inspect --format '{{.Image}}' "$CONTAINER") (local, platform-specific)"
log "server:    $(psql_db petclinic -Atc 'show server_version')"
log "collation: $(psql_db petclinic -Atc "select datcollate from pg_database where datname = 'petclinic'")"

section "Scaled data set (scale-data.sql), created twice to check determinism"
FINGERPRINT_SQL="select (select count(*) from owners) || ' owners, ' || (select count(*) from pets) || ' pets, '
  || (select count(*) from visits) || ' visits, md5(last names) ' || md5(string_agg(last_name, ',' order by id)) from owners"
for db in scale_a scale_b; do
  psql_db postgres -qc "create database $db" >/dev/null
  cat "$SQL_DIR/schema.sql" "$SQL_DIR/data.sql" | psql_db "$db" -q >/dev/null
  psql_db "$db" -q < "$HERE/scale-data.sql" >/dev/null
  log "$db: $(psql_db "$db" -Atc "$FINGERPRINT_SQL")"
done
if [[ "$(psql_db scale_a -Atc "$FINGERPRINT_SQL")" == "$(psql_db scale_b -Atc "$FINGERPRINT_SQL")" ]]; then
  log "result: identical (deterministic)"
else
  log "result: DIFFERENT (not deterministic)"
fi
psql_db postgres -qc "drop database scale_b" >/dev/null
log "database size: $(psql_db scale_a -Atc "select pg_size_pretty(pg_database_size('scale_a'))")"

OWNER_INDEXES_SQL="select count(*) || ' (' || string_agg(indexname, ', ' order by indexname) || ')' from pg_indexes where tablename = 'owners'"
log "indexes on owners before app start: $(psql_db scale_a -Atc "$OWNER_INDEXES_SQL")"

section "N+1 check: SQL statements per request (Hibernate SQL log)"
POSTGRES_PASS="$PG_PASSWORD" POSTGRES_URL="jdbc:postgresql://localhost:$PG_PORT/scale_a" java -jar "$JAR" --spring.profiles.active=postgres \
  --server.port="$APP_PORT" --logging.level.org.hibernate.SQL=debug > "$APP_LOG" 2>&1 &
APP_PID=$!
for _ in $(seq 1 120); do
  curl -s -o /dev/null "localhost:$APP_PORT/" && break
  kill -0 "$APP_PID" 2>/dev/null || { echo "PetClinic exited, see $APP_LOG" >&2; exit 1; }
  sleep 1
done
log "hibernate: $(grep -o 'Hibernate ORM core version [^ ]*' "$APP_LOG" | head -1)"
log "spring boot: $(jar tf "$JAR" | grep -o 'spring-boot-[0-9][^/]*\.jar' | head -1)"
log "indexes on owners after app start: $(psql_db scale_a -Atc "$OWNER_INDEXES_SQL")"
log "method: count 'org.hibernate.SQL' log lines before and after one curl request; the app receives no other traffic."
log "        Response times are single requests, not measurements."
sql_lines() { grep -c 'org.hibernate.SQL' "$APP_LOG" || true; }
sleep 2
for url in "${PROBE_URLS[@]}"; do
  for i in $(seq 1 "$PROBE_REPEATS"); do
    before=$(sql_lines)
    t=$(curl -s -o /dev/null -w '%{http_code} %{time_total}s' "localhost:$APP_PORT$url")
    sleep 1
    after=$(sql_lines)
    log ""
    log "GET $url (repeat $i/$PROBE_REPEATS): http/time $t, statements $((after - before))"
    grep 'org.hibernate.SQL' "$APP_LOG" | tail -n "$((after - before))" | sed -E 's/.*org\.hibernate\.SQL[^:]*: //' \
      | sort | uniq -c | sort -rn \
      | awk '{n=$1; $1=""; t="?"; for (i=2;i<=NF;i++) if ($i=="from") {t=$(i+1); break}; printf "  %4d x %-8s %.110s\n", n, t, substr($0,2)}' \
      | tee -a "$REPORT"
  done
done
kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; APP_PID=""

section "Missing-index check: owner search (single EXPLAIN ANALYZE runs, warm cache)"
SEARCH_SQL="select count(o1_0.id) from owners o1_0 where o1_0.last_name like '$SEARCH_PREFIX%' escape '\\'"
EMPTY_SQL="select count(o1_0.id) from owners o1_0 where o1_0.last_name like '%' escape '\\'"
psql_db scale_a -qc "analyze owners" >/dev/null
log "statement: $SEARCH_SQL"
log "-- without additional index"
psql_db scale_a -Atc "explain (analyze, buffers off) $SEARCH_SQL" | tee -a "$REPORT"
psql_db scale_a -qc "create index spike_owners_last_name_pattern on owners (last_name text_pattern_ops)" -c "analyze owners" >/dev/null
log "-- with: create index on owners (last_name text_pattern_ops)"
psql_db scale_a -Atc "explain (analyze, buffers off) $SEARCH_SQL" | tee -a "$REPORT"
log "-- empty search with the index: $EMPTY_SQL"
psql_db scale_a -Atc "explain $EMPTY_SQL" | tee -a "$REPORT"
psql_db scale_a -qc "drop index spike_owners_last_name_pattern" >/dev/null

section "Done"
log "report: ${REPORT#"$REPO_ROOT"/}"
log "app log: ${APP_LOG#"$REPO_ROOT"/} (not committed)"
