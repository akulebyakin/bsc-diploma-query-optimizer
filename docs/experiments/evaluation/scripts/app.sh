#!/usr/bin/env bash
# app.sh <app> prepare|db|start <access key>|stop|dump <file>|sql <statement>|load
# The three target applications of Experiments 1-3 (PROTOCOL.md): pinned commit, the starter, the injected defects.
# <app> = petclinic | realworld | jhipster. Sources go to $EVAL_WORK/<app> (git-ignored), logs to $EVAL_WORK/logs.
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
app=${1:?app}; cmd=${2:?command}
src=$work/$app
container=eval-$app-pg
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}java
starter_dep='io.github.akulebyakin.qopt:qopt-spring-boot4-starter:0.1.0-SNAPSHOT'

case $app in
  petclinic) url=https://github.com/spring-projects/spring-petclinic.git; commit=500158f732419217507c7656904b8e6aa1bcc0d6
             port=55441; http=9966; db=petclinic ;;
  realworld) url=https://github.com/raeperd/realworld-springboot-java.git; commit=bd896254f33c85809bc199666380308911861b50
             port=55442; http=9967; db=realworld ;;
  jhipster)  url=https://github.com/jhipster/jhipster-sample-app.git; commit=cd6f935f6733d51b7051d1f50d418263ebc0dcd2
             port=55443; http=9968; db=jhipster ;;
  *) echo "unknown app $app" >&2; exit 2 ;;
esac
base=http://localhost:$http

psql_app() { docker exec -i "$container" psql -U eval -d "$db" -v ON_ERROR_STOP=1 -q "$@"; }

add_maven_deps() { # add the starter and the PostgreSQL driver to the first <dependencies> of a pom.xml
  python3 - "$1" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
dep = """    <dependency>
      <groupId>io.github.akulebyakin.qopt</groupId>
      <artifactId>qopt-spring-boot4-starter</artifactId>
      <version>0.1.0-SNAPSHOT</version>
    </dependency>
    <dependency>
      <groupId>org.postgresql</groupId>
      <artifactId>postgresql</artifactId>
    </dependency>
"""
if "qopt-spring-boot4-starter" not in s:
    i = s.index("<dependencies>", s.index("</dependencyManagement>") if "</dependencyManagement>" in s else 0)
    s = s[:i] + "<dependencies>\n" + dep + s[i + len("<dependencies>"):]
open(p, "w").write(s)
PY
}

jar() { ls "$src"/target/*.jar "$src"/build/libs/*.jar 2>/dev/null | grep -v -e plain -e sources -e original | head -1; }

prepare() {
  (cd "$repo" && ./mvnw -q -B -ntp -pl qopt-spring-boot4-starter -am install -DskipTests -Djacoco.skip=true)
  [[ -d $src/.git ]] || git clone -q "$url" "$src"
  git -C "$src" fetch -q origin "$commit" 2>/dev/null || true
  git -C "$src" checkout -q -f "$commit"
  git -C "$src" clean -qfd
  cp -r "$eval_dir/apps/$app/inject/src" "$src/"
  case $app in
    petclinic)
      add_maven_deps "$src/pom.xml"
      (cd "$src" && ./mvnw -q -B -ntp package -DskipTests -Dcheckstyle.skip -Dspring-javaformat.skip=true) ;;
    realworld)
      python3 - "$src/build.gradle" "$starter_dep" <<'PY'
import sys
p, dep = sys.argv[1], sys.argv[2]; s = open(p).read()
import re
# the image and editorconfig plugins are not needed to run the app, and their plugin portal downloads are refused here
s = s.replace("    id 'com.google.cloud.tools.jib' version '3.5.5'\n", "").replace('    id "org.ec4j.editorconfig" version "0.1.0"\n', "")
s = re.sub(r"\njib \{.*\Z", "\n", s, flags=re.S)
if "qopt-spring-boot4-starter" not in s:
    s = s.replace("repositories {\n    mavenCentral()", "repositories {\n    mavenLocal()\n    mavenCentral()", 1)
    s = s.replace("    runtimeOnly 'com.h2database:h2'",
                  "    runtimeOnly 'com.h2database:h2'\n    runtimeOnly 'org.postgresql:postgresql'\n    implementation '" + dep + "'", 1)
open(p, "w").write(s)
PY
      (cd "$src" && ./gradlew -q bootJar -x test --no-daemon) ;;
    jhipster)
      add_maven_deps "$src/pom.xml"
      (cd "$src" && ./mvnw -q -B -ntp -Pdev package -DskipTests -Dcheckstyle.skip -Dmodernizer.skip -Djacoco.skip=true \
        -Dspotless.check.skip=true -Denforcer.skip) ;;
  esac
  ls -la "$(jar)"
}

start_db() {
  docker rm -f "$container" > /dev/null 2>&1 || true
  docker run -d --name "$container" -e POSTGRES_USER=eval -e POSTGRES_PASSWORD=eval -e POSTGRES_DB="$db" \
    -p "127.0.0.1:$port:5432" postgres:18.0 > /dev/null
  until docker exec "$container" pg_isready -U eval -d "$db" > /dev/null 2>&1; do sleep 1; done
  sleep 2
}

# exec: the recorded pid is the application itself, not a wrapping shell that would leave it running
run_app() { # run_app <extra env...>: starts the app in the background with the collector settings of the caller
  local jdbc=jdbc:postgresql://localhost:$port/$db
  if curl -s -o /dev/null "$base/"; then echo "port $http is in use: stop the old $app first" >&2; return 1; fi
  case $app in
    petclinic) exec env "$@" POSTGRES_URL=$jdbc POSTGRES_USER=eval POSTGRES_PASS=eval nohup "$java_bin" -jar "$(jar)" \
                 --spring.profiles.active=postgres --spring.sql.init.mode=never --server.port=$http ;;
    realworld) exec env "$@" nohup "$java_bin" -jar "$(jar)" --spring.datasource.url=$jdbc --spring.datasource.username=eval \
                 --spring.datasource.password=eval --spring.sql.init.mode=never --server.port=$http \
                 --logging.level.sql=INFO ;;
    jhipster)  exec env "$@" nohup "$java_bin" -jar "$(jar)" --spring.profiles.active=dev --spring.datasource.url=$jdbc \
                 --spring.datasource.username=eval --spring.datasource.password=eval --spring.liquibase.contexts=dev \
                 --spring.docker.compose.enabled=false --server.port=$http ;;
  esac > "$work/logs/$app.log" 2>&1 &
  echo $! > "$work/pids/$app"
  for _ in $(seq 180); do curl -s -o /dev/null "$base/" && return 0; sleep 1; done
  echo "$app did not start, see $work/logs/$app.log" >&2; return 1
}

stop_app() {
  if [[ -f $work/pids/$app ]]; then
    local pid; pid=$(cat "$work/pids/$app"); kill "$pid" 2>/dev/null || true; rm -f "$work/pids/$app"
    for _ in $(seq 30); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
    kill -9 "$pid" 2>/dev/null || true
  fi
  sleep 2
}

case $cmd in
  prepare) prepare ;;
  db)
    start_db
    case $app in
      petclinic)
        psql_app < "$src/src/main/resources/db/postgres/schema.sql"
        psql_app < "$src/src/main/resources/db/postgres/data.sql"
        psql_app < "$repo/bench/petclinic/scale-data.sql" ;;
      realworld)
        psql_app < "$src/src/main/resources/schema.sql"
        psql_app < "$eval_dir/apps/realworld/scale-data.sql" ;;
      jhipster)
        # Liquibase creates the schema at the first start (no collector), then the data are generated
        run_app QOPT_ENABLED=false
        until [[ $(psql_app -Atc "select to_regclass('public.rel_operation__label') is not null") == t ]]; do sleep 2; done
        stop_app
        psql_app < "$eval_dir/apps/jhipster/scale-data.sql" ;;
    esac
    psql_app < "$eval_dir/apps/$app/inject-schema.sql"
    psql_app -c "select pg_size_pretty(pg_database_size(current_database()))" ;;
  start) run_app QOPT_ENABLED=true QOPT_TOKEN="${3:?access key}" QOPT_COLLECTOR_URL=http://localhost:8090 ;;
  stop) stop_app ;;
  dump) docker exec "$container" pg_dump -U eval -Fc "$db" > "${3:?file}" ;;
  sql) psql_app -Atc "${3:?statement}" ;;
  load) "$here/load-$app.sh" "$base" "$container" "$db" ;;
  *) echo "usage: $0 <app> prepare|db|start <key>|stop|dump <file>|sql <statement>|load" >&2; exit 2 ;;
esac
