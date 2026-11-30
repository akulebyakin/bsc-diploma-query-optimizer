#!/usr/bin/env bash
# petclinic.sh prepare|db|start <access key> <batch fetch size>|stop|dump <file>|sql <statement>
# Spring PetClinic for the loop-closing experiment: the pinned commit of the manual end-to-end test
# (docs/testing/e2e-petclinic-2026-11-27, section 2) with qopt-spring-boot4-starter added as a dependency and nothing
# else changed; database postgres:18.0 with PetClinic's schema and data plus bench/petclinic/scale-data.sql.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../../.." && pwd)
work=${LOOP_WORK:-$repo/private/loop-closing}
app=$work/spring-petclinic
commit=500158f732419217507c7656904b8e6aa1bcc0d6
container=qopt-loop-petclinic-pg
port=${LOOP_PETCLINIC_DB_PORT:-55432}
mkdir -p "$work/logs" "$work/pids"

psql_app() { docker exec -i "$container" psql -U petclinic -d petclinic -v ON_ERROR_STOP=1 -q "$@"; }

case ${1:-} in
  prepare)
    (cd "$repo" && ./mvnw -q -B -ntp -pl qopt-spring-boot4-starter -am install -DskipTests -Djacoco.skip=true)
    [[ -d $app ]] || git clone -q https://github.com/spring-projects/spring-petclinic.git "$app"
    git -C "$app" checkout -q -f "$commit"
    # the only change to PetClinic: the starter as a dependency (US1.1: no source change)
    python3 - "$app/pom.xml" <<'PY'
import sys
p = sys.argv[1]
s = open(p).read()
dep = """    <dependency>
      <groupId>io.github.akulebyakin.qopt</groupId>
      <artifactId>qopt-spring-boot4-starter</artifactId>
      <version>0.1.0-SNAPSHOT</version>
    </dependency>
"""
if "qopt-spring-boot4-starter" not in s:
    s = s.replace("  <dependencies>\n", "  <dependencies>\n" + dep, 1)
open(p, "w").write(s)
PY
    (cd "$app" && ./mvnw -q -B -ntp package -DskipTests -Dcheckstyle.skip -Dspring-javaformat.skip=true)
    ;;
  db)
    docker rm -f "$container" > /dev/null 2>&1 || true
    docker run -d --name "$container" -e POSTGRES_USER=petclinic -e POSTGRES_PASSWORD=petclinic -e POSTGRES_DB=petclinic \
      -p "127.0.0.1:$port:5432" postgres:18.0 > /dev/null
    until docker exec "$container" pg_isready -U petclinic -d petclinic > /dev/null 2>&1; do sleep 1; done
    sleep 2
    psql_app < "$app/src/main/resources/db/postgres/schema.sql"
    psql_app < "$app/src/main/resources/db/postgres/data.sql"
    psql_app < "$repo/bench/petclinic/scale-data.sql"
    psql_app -c "analyze"
    ;;
  start)
    key=${2:?access key}; batch=${3:?batch fetch size}
    jar=$(ls "$app"/target/spring-petclinic-*.jar | grep -v plain | head -1)
    # batch fetch size: PetClinic ships 16; 1 turns batch fetching off (the N+1 of run D1); the access key is passed
    # in the environment, never on the command line
    QOPT_ENABLED=true QOPT_TOKEN="$key" QOPT_COLLECTOR_URL=http://localhost:8090 \
      POSTGRES_URL="jdbc:postgresql://localhost:$port/petclinic" nohup "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar" \
      --spring.profiles.active=postgres --spring.sql.init.mode=never --server.port=9966 \
      --spring.jpa.properties.hibernate.default_batch_fetch_size="$batch" > "$work/logs/petclinic.log" 2>&1 &
    echo $! > "$work/pids/petclinic"
    for _ in $(seq 120); do curl -s -o /dev/null http://localhost:9966/ && exit 0; sleep 1; done
    echo "PetClinic did not start, see $work/logs/petclinic.log" >&2; exit 1
    ;;
  stop)
    if [[ -f $work/pids/petclinic ]]; then kill "$(cat "$work/pids/petclinic")" 2>/dev/null || true; rm -f "$work/pids/petclinic"; fi
    sleep 3
    ;;
  dump)
    docker exec "$container" pg_dump -U petclinic -Fc petclinic > "${2:?file}"
    ;;
  sql)
    psql_app -c "${2:?statement}"
    ;;
  *) echo "usage: $0 prepare|db|start <key> <batch size>|stop|dump <file>|sql <statement>" >&2; exit 2 ;;
esac
