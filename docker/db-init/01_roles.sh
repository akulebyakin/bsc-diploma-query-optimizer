#!/usr/bin/env bash
# Runs once, on an empty data volume, as the container superuser (docker-entrypoint-initdb.d). Creates the group
# roles app_read, app_write, svc_api, svc_ingest, svc_worker, the login roles app_admin, qopt_app, qopt_report,
# qopt_api, qopt_ingest, qopt_worker and keycloak, the monitoring role qopt_monitor when POSTGRES_EXPORTER_PASSWORD is
# set (postgres_exporter, ADR 0023), the database qopt owned by app_admin and the database keycloak
# owned by keycloak, using the single reference script docs/database/sql/01_roles.sql (mounted read-only).
# Passwords come from environment variables and are passed as psql variables; they are never written to a file.
# The superuser is not used after this script.
set -euo pipefail
: "${QOPT_DB_ADMIN_PASSWORD:?set QOPT_DB_ADMIN_PASSWORD in .env}"
: "${QOPT_DB_APP_PASSWORD:?set QOPT_DB_APP_PASSWORD in .env}"
: "${QOPT_DB_REPORT_PASSWORD:?set QOPT_DB_REPORT_PASSWORD in .env}"
: "${QOPT_DB_API_PASSWORD:?set QOPT_DB_API_PASSWORD in .env}"
: "${QOPT_DB_INGEST_PASSWORD:?set QOPT_DB_INGEST_PASSWORD in .env}"
: "${QOPT_DB_WORKER_PASSWORD:?set QOPT_DB_WORKER_PASSWORD in .env}"
: "${QOPT_DB_KEYCLOAK_PASSWORD:?set QOPT_DB_KEYCLOAK_PASSWORD in .env}"
# Optional: the same value as the exporter's POSTGRES_EXPORTER_PASSWORD (deploy/compose.observability.yml).
monitor=()
if [ -n "${POSTGRES_EXPORTER_PASSWORD:-}" ]; then
  monitor=(-v monitor_password="$POSTGRES_EXPORTER_PASSWORD")
else
  echo "01_roles.sh: POSTGRES_EXPORTER_PASSWORD not set, the monitoring role qopt_monitor is not created" >&2
fi
psql -X -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v admin_password="$QOPT_DB_ADMIN_PASSWORD" \
  -v app_password="$QOPT_DB_APP_PASSWORD" \
  -v report_password="$QOPT_DB_REPORT_PASSWORD" \
  -v api_password="$QOPT_DB_API_PASSWORD" \
  -v ingest_password="$QOPT_DB_INGEST_PASSWORD" \
  -v worker_password="$QOPT_DB_WORKER_PASSWORD" \
  -v keycloak_password="$QOPT_DB_KEYCLOAK_PASSWORD" \
  "${monitor[@]}" \
  -f /qopt-sql/01_roles.sql
