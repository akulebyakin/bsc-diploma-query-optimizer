#!/usr/bin/env bash
# run-petclinic.sh <project-json> <log>: starts the built PetClinic on 9966 with the project's access key
set -euo pipefail
log=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
key=$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["key"])' "$1")
cd "${PETCLINIC_DIR:?set PETCLINIC_DIR to the spring-petclinic checkout}"
QOPT_ENABLED=true QOPT_TOKEN="$key" QOPT_COLLECTOR_URL=http://localhost:8090 \
  exec java -jar target/spring-petclinic-4.0.0-SNAPSHOT.jar --spring.profiles.active=postgres \
  --spring.sql.init.mode=never --server.port=9966 > "$log" 2>&1
