#!/usr/bin/env bash
# Runs once, on an empty data volume, as the container superuser (docker-entrypoint-initdb.d). Creates the roles
# app_read, app_write, app_admin, qopt_app, qopt_report and the database qopt owned by app_admin, using the single
# reference script docs/database/sql/01_roles.sql (mounted read-only). Passwords come from environment variables
# and are passed as psql variables; they are never written to a file. The superuser is not used after this script.
set -euo pipefail
: "${QOPT_DB_ADMIN_PASSWORD:?set QOPT_DB_ADMIN_PASSWORD in .env}"
: "${QOPT_DB_APP_PASSWORD:?set QOPT_DB_APP_PASSWORD in .env}"
: "${QOPT_DB_REPORT_PASSWORD:?set QOPT_DB_REPORT_PASSWORD in .env}"
psql -X -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v admin_password="$QOPT_DB_ADMIN_PASSWORD" \
  -v app_password="$QOPT_DB_APP_PASSWORD" \
  -v report_password="$QOPT_DB_REPORT_PASSWORD" \
  -f /qopt-sql/01_roles.sql
