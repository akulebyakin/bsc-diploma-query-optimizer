#!/usr/bin/env bash
# Builds the platform database from the scripts in sql/ and runs all checks. For a FRESH PostgreSQL server
# (16 or later), for example: docker run --rm -d -p 55499:5432 -e POSTGRES_PASSWORD=... postgres:18.0
#
# Superuser connection (used ONLY for 01_roles.sql): PGHOST, PGPORT, PGUSER, PGPASSWORD.
# Passwords of the platform roles come from the environment, never from the repository:
#   QOPT_DB_ADMIN_PASSWORD, QOPT_DB_REPORT_PASSWORD, QOPT_DB_API_PASSWORD,
#   QOPT_DB_INGEST_PASSWORD, QOPT_DB_WORKER_PASSWORD, QOPT_DB_KEYCLOAK_PASSWORD
# Option --recreate drops the databases qopt and keycloak and the platform roles first (local test servers only;
# it also drops qopt_app, the login role of the removed qopt-platform, from servers set up before step B11).
set -euo pipefail
cd "$(dirname "$0")/sql"
: "${QOPT_DB_ADMIN_PASSWORD:?set QOPT_DB_ADMIN_PASSWORD}"
: "${QOPT_DB_REPORT_PASSWORD:?set QOPT_DB_REPORT_PASSWORD}"
: "${QOPT_DB_API_PASSWORD:?set QOPT_DB_API_PASSWORD}"
: "${QOPT_DB_INGEST_PASSWORD:?set QOPT_DB_INGEST_PASSWORD}"
: "${QOPT_DB_WORKER_PASSWORD:?set QOPT_DB_WORKER_PASSWORD}"
: "${QOPT_DB_KEYCLOAK_PASSWORD:?set QOPT_DB_KEYCLOAK_PASSWORD}"
PSQL=(psql -X -q -v ON_ERROR_STOP=1)

if [[ "${1:-}" == "--recreate" ]]; then
  "${PSQL[@]}" -d postgres -c "DROP DATABASE IF EXISTS qopt" -c "DROP DATABASE IF EXISTS keycloak" \
    -c "DROP ROLE IF EXISTS qopt_app" -c "DROP ROLE IF EXISTS qopt_report" \
    -c "DROP ROLE IF EXISTS qopt_api" -c "DROP ROLE IF EXISTS qopt_ingest" -c "DROP ROLE IF EXISTS qopt_worker" \
    -c "DROP ROLE IF EXISTS svc_api" -c "DROP ROLE IF EXISTS svc_ingest" -c "DROP ROLE IF EXISTS svc_worker" \
    -c "DROP ROLE IF EXISTS keycloak" \
    -c "DROP ROLE IF EXISTS app_write" -c "DROP ROLE IF EXISTS app_read" -c "DROP ROLE IF EXISTS app_admin"
fi

echo "== 01 roles and database (superuser, once)"
"${PSQL[@]}" -d postgres -v admin_password="$QOPT_DB_ADMIN_PASSWORD" \
  -v report_password="$QOPT_DB_REPORT_PASSWORD" -v api_password="$QOPT_DB_API_PASSWORD" \
  -v ingest_password="$QOPT_DB_INGEST_PASSWORD" -v worker_password="$QOPT_DB_WORKER_PASSWORD" \
  -v keycloak_password="$QOPT_DB_KEYCLOAK_PASSWORD" -f 01_roles.sql

as_admin()  { PGUSER=app_admin   PGPASSWORD="$QOPT_DB_ADMIN_PASSWORD"  "${PSQL[@]}" -d qopt "$@"; }
as_report() { PGUSER=qopt_report PGPASSWORD="$QOPT_DB_REPORT_PASSWORD" "${PSQL[@]}" -d qopt "$@"; }
as_service() { local role="$1" password="$2"; shift 2; PGUSER="$role" PGPASSWORD="$password" "${PSQL[@]}" -d qopt "$@"; }

for f in 02_schema.sql 03_functions_triggers.sql 04_views.sql 05_grants.sql 10_reference_data.sql; do
  echo "== $f (app_admin)"; as_admin -f "$f"
done
echo "== 20_test_data.sql (app_admin, as Flyway loads it with the demo profile)"; as_admin -f 20_test_data.sql > /dev/null
echo "== 21_test_data_checks.sql (app_admin, examples of the check catalog)"; as_admin -f 21_test_data_checks.sql > /dev/null
echo "== 22_test_data_requests.sql (app_admin, request times of the demo projects)"; as_admin -f 22_test_data_requests.sql > /dev/null
echo "== 90 constraint checks (app_admin)";  as_admin -f 90_check_constraints.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
echo "== 91 read-only role checks (qopt_report)"; as_report -f 91_check_read_role.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
echo "== 92 superuser and default privilege checks (app_admin)"; as_admin -f 92_check_admin_and_superuser.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
for service in "qopt_api:$QOPT_DB_API_PASSWORD" "qopt_ingest:$QOPT_DB_INGEST_PASSWORD" \
    "qopt_worker:$QOPT_DB_WORKER_PASSWORD"; do
  echo "== 93 service role checks (${service%%:*})"
  as_service "${service%%:*}" "${service#*:}" -f 93_check_service_roles.sql 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //'
done
echo "== demo dates refresh (app_admin, scripts/demo/refresh-demo-dates.sql)"
as_admin -f ../../../scripts/demo/refresh-demo-dates.sql > /dev/null 2>&1
as_admin -c "DO \$\$ BEGIN IF (SELECT count(*) FROM v_problem_list v JOIN project p ON p.id = v.project_id WHERE p.name = 'petclinic-demo' AND v.status = 'OPEN' AND v.last_detected_at >= now() - interval '24 hours' AND v.last_detected_at <= now()) <> 5 OR EXISTS (SELECT 1 FROM statement_event WHERE started_at > now()) THEN RAISE EXCEPTION 'demo dates refresh: petclinic-demo does not show 5 open problems of the last 24 hours'; END IF; RAISE NOTICE 'ok demo dates refresh'; END \$\$" 2>&1 | grep -E 'ok |ERROR' | sed 's/^psql:[^:]*:[0-9]*: NOTICE:  //;s/^NOTICE:  //'
echo "== row counts"
as_admin -c "SELECT table_name, (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM %I', table_name), false, true, '')))[1]::text::int AS rows FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name"
echo "ALL CHECKS PASSED"
