#!/usr/bin/env bash
# Runs a PostgreSQL client tool (psql, pg_isready, ...) from the postgres image, for hosts without the client and
# without root, such as the self-hosted CI runner. Call it through a link named after the tool
# (ln -s .../pg-client-docker.sh bin/psql) or as `pg-client-docker.sh TOOL [ARGS...]`.
# The container shares the host network, runs as the calling user, sees the current directory at its own path and
# gets the PG* and QOPT_* variables. PG_CLIENT_IMAGE overrides the image (default postgres:18.0, the CI server).
set -euo pipefail

tool="$(basename "$0")"
if [[ "$tool" == pg-client-docker.sh ]]; then tool="$1"; shift; fi
ENV_ARGS=()
while IFS='=' read -r name _; do
  ENV_ARGS+=(-e "$name")
done < <(env | grep -E '^(PG[A-Z]+|QOPT_[A-Z0-9_]+)=' || true)

exec docker run --rm -i --network host --user "$(id -u):$(id -g)" "${ENV_ARGS[@]}" \
  -v "$PWD":"$PWD" -w "$PWD" "${PG_CLIENT_IMAGE:-postgres:18.0}" "$tool" "$@"
