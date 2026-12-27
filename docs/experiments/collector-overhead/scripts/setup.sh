#!/usr/bin/env bash
# setup.sh <before checkout>: databases, Kafka and the application jars of the overhead experiment (../PROTOCOL.md).
# <before checkout> is a worktree of the commit before the speed-up; the variant "after" is this checkout.
# Needs JDK 25 (JAVA_HOME), Maven, Docker, vegeta 12.12 (go install github.com/tsenart/vegeta/v12@v12.12.0) and four cores.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); repo=$(cd "$here/../../../.." && pwd)
work=${OVERHEAD_WORK:-$repo/private/overhead}; mvn=${MVN:-$repo/mvnw}
inject=$repo/docs/experiments/evaluation/apps/petclinic
before=${1:?worktree of the commit before the speed-up}
mkdir -p "$work/jars"

install_collector() { # install_collector <checkout>
  "$mvn" -q -B -ntp -f "$1/pom.xml" -pl qopt-spring-boot4-starter,qopt-temporal -am install -DskipTests -DskipITs \
    -Djacoco.skip=true
}

src=$work/petclinic
[[ -d $src/.git ]] || git clone -q https://github.com/spring-projects/spring-petclinic.git "$src"
git -C "$src" checkout -q -f 500158f732419217507c7656904b8e6aa1bcc0d6
cp -r "$inject/inject/src" "$src/"
python3 - "$src" <<'PY'
import sys
src = sys.argv[1]; s = open(src + "/pom.xml").read(); i = s.index("<dependencies>") + len("<dependencies>")
driver = "<dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId></dependency>"
starter = ("<dependency><groupId>io.github.akulebyakin.qopt</groupId><artifactId>qopt-spring-boot4-starter</artifactId>"
           "<version>0.1.0-SNAPSHOT</version></dependency>")
open(src + "/pom-none.xml", "w").write(s[:i] + driver + s[i:])
open(src + "/pom-collector.xml", "w").write(s[:i] + driver + starter + s[i:])
PY
for v in none before after; do
  pom=collector; profile=-Pcollector
  case $v in
    none) pom=none; profile= ;;
    before) install_collector "$before" ;;
    after) install_collector "$repo" ;;
  esac
  "$mvn" -q -B -ntp -f "$src/pom-$pom.xml" clean package -DskipTests -Dcheckstyle.skip -Dspring-javaformat.skip=true
  cp "$src"/target/*.jar "$work/jars/petclinic-$v.jar"
  "$mvn" -q -B -ntp -f "$here/../background-app/pom.xml" clean package $profile
  cp "$here/../background-app/target/background-app-1.jar" "$work/jars/background-$v.jar"
done

docker rm -f oh-pg oh-kafka > /dev/null 2>&1 || true
docker run -d --name oh-pg --cpuset-cpus 3 -p 127.0.0.1:55451:5432 -e POSTGRES_USER=eval -e POSTGRES_PASSWORD=eval \
  -e POSTGRES_DB=petclinic postgres:18.0 -c shared_buffers=512MB -c autovacuum=off > /dev/null
docker run -d --name oh-kafka --cpuset-cpus 3 --network host -e KAFKA_NODE_ID=1 -e KAFKA_PROCESS_ROLES=broker,controller \
  -e KAFKA_LISTENERS=PLAINTEXT://127.0.0.1:59092,CONTROLLER://127.0.0.1:59093 \
  -e KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://127.0.0.1:59092 -e KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER \
  -e KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT \
  -e KAFKA_CONTROLLER_QUORUM_VOTERS=1@127.0.0.1:59093 -e KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 \
  -e KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS=0 apache/kafka:4.1.0 > /dev/null
until docker exec oh-pg psql -h 127.0.0.1 -U eval -d petclinic -c 'select 1' > /dev/null 2>&1; do sleep 1; done
sql() { docker exec -i oh-pg psql -U eval -v ON_ERROR_STOP=1 -q "$@" > /dev/null; }
for f in "$src/src/main/resources/db/postgres/schema.sql" "$src/src/main/resources/db/postgres/data.sql" \
         "$repo/bench/petclinic/scale-data.sql" "$inject/inject-schema.sql"; do sql -d petclinic < "$f"; done
sql -d petclinic -c "create index owners_last_name_pattern on owners (last_name text_pattern_ops)" \
  -c "create database bench"
sql -d petclinic -c "vacuum analyze"
sql -d bench -c "create table item (id int primary key, name text, hits int not null default 0)" \
  -c "insert into item select i, 'item ' || i from generate_series(1, 10000) i" -c "analyze item"
