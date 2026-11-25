#!/usr/bin/env bash
# Load test of the main read endpoints (issue #121, docs/testing/README.md). RETIRED: its system under test, the
# qopt-platform jar with HTTP Basic sign-in, was removed in step B11. Step B17 of docs/backend/implementation-plan.md
# replaces it with a load and stress test of the deployed services; read-endpoints.js is kept as its starting point.
# The results of 2026-11-24 in docs/testing/load/ were measured with this script on the removed platform.
echo "run.sh: qopt-platform was removed in step B11; the load test is rewritten for the services in step B17" >&2
exit 2
