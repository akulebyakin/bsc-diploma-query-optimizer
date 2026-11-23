#!/usr/bin/env bash
# Builds the platform database from the scripts in sql/ and runs all checks. For a FRESH PostgreSQL server
# (16 or later), for example: docker run --rm -d -p 55499:5432 -e POSTGRES_PASSWORD=... postgres:18.0
#
# Superuser connection (used ONLY for 01_roles.sql): PGHOST, PGPORT, PGUSER, PGPASSWORD.
# Passwords of the platform roles come from the environment, never from the repository:
#   QOPT_DB_ADMIN_PASSWORD, QOPT_DB_APP_PASSWORD, QOPT_DB_REPORT_PASSWORD
# Option --recreate drops the database qopt and the platform roles first (local test servers only).
set -euo pipefail
cd "$(dirname "$0")/sql"
: "${QOPT_DB_ADMIN_PASSWORD:?set QOPT_DB_ADMIN_PASSWORD}"
: "${QOPT_DB_APP_PASSWORD:?set QOPT_DB_APP_PASSWORD}"
: "${QOPT_DB_REPORT_PASSWORD:?set QOPT_DB_REPORT_PASSWORD}"
PSQL=(psql -X -q -v ON_ERROR_STOP=1)

if [[ "${1:-}" == "--recreate" ]]; then
  "${PSQL[@]}" -d postgres -c "DROP DATABASE IF EXISTS qopt" \
    -c "DROP ROLE IF EXISTS qopt_app" -c "DROP ROLE IF EXISTS qopt_report" \
    -c "DROP ROLE IF EXISTS app_write" -c "DROP ROLE IF EXISTS app_read" -c "DROP ROLE IF EXISTS app_admin"
fi

echo "== 01 roles and database (superuser, once)"
"${PSQL[@]}" -d postgres -v admin_password="$QOPT_DB_ADMIN_PASSWORD" -v app_password="$QOPT_DB_APP_PASSWORD" \
  -v report_password="$QOPT_DB_REPORT_PASSWORD" -f 01_roles.sql

as_admin()  { PGUSER=app_admin   PGPASSWORD="$QOPT_DB_ADMIN_PASSWORD"  "${PSQL[@]}" -d qopt "$@"; }
as_app()    { PGUSER=qopt_app    PGPASSWORD="$QOPT_DB_APP_PASSWORD"    "${PSQL[@]}" -d qopt "$@"; }
as_report() { PGUSER=qopt_report PGPASSWORD="$QOPT_DB_REPORT_PASSWORD" "${PSQL[@]}" -d qopt "$@"; }

for f in 02_schema.sql 03_functions_triggers.sql 04_views.sql 05_grants.sql 10_reference_data.sql; do
  echo "== $f (app_admin)"; as_admin -f "$f"
done
echo "== 20_test_data.sql (qopt_app, the application account)"; as_app -f 20_test_data.sql > /dev/null
echo "== 90 constraint checks (qopt_app)";  as_app -f 90_check_constraints.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
echo "== 91 read-only role checks (qopt_report)"; as_report -f 91_check_read_role.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
echo "== 92 superuser and default privilege checks (app_admin)"; as_admin -f 92_check_admin_and_superuser.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
echo "== row counts"
as_admin -c "SELECT table_name, (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM %I', table_name), false, true, '')))[1]::text::int AS rows FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name"
echo "ALL CHECKS PASSED"
