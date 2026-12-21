#!/usr/bin/env bash
# load-jhipster.sh <base url> <db container> <db>: seeded request mix of Experiment 1 for the JHipster sample (3 rounds).
# Signs in as the sample's admin account (Liquibase context dev) and calls the generated API and every endpoint of
# ground-truth/jhipster.csv.
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
b=$1; q() { docker exec "$1" psql -U eval -d "$2" -Atc "$3"; }
login() { curl -s -X POST "$b/api/authenticate" -H 'Content-Type: application/json' \
  --data '{"username":"admin","password":"admin","rememberMe":false}' | jq -r .id_token; }
descs=$(q "$2" "$3" "select replace(description, ' ', '%20') from operation where id in (1001234, 1250000, 1499999) order by id")
account=$(q "$2" "$3" "select min(id) from bank_account where id >= 100000")
for round in 1 2 3; do
  tok=$(login); auth=(-H "Authorization: Bearer $tok")
  for p in 0 5 9000; do hit GET "$b/api/operations?page=$p&size=20" "${auth[@]}"; done
  hit GET "$b/api/bank-accounts" "${auth[@]}"
  hit GET "$b/api/labels" "${auth[@]}"
  for id in 1000500 1300000; do hit GET "$b/api/operations/$id" "${auth[@]}"; done
  hit GET "$b/api/bank-accounts/$account" "${auth[@]}"
  hit GET "$b/api/reports/recent-operations" "${auth[@]}"
  hit GET "$b/api/reports/label-panel" "${auth[@]}"
  hit POST "$b/api/reports/operations/import?accountId=$account&n=20" "${auth[@]}"
  hit POST "$b/api/reports/transfer-log/import?accountId=$account&n=20" "${auth[@]}"
  for d in 2025-06-10T00:00:00Z 2025-06-15T00:00:00Z 2025-06-20T00:00:00Z; do
    hit GET "$b/api/reports/operations-since?since=$d" "${auth[@]}"; done
  for d in $descs; do hit GET "$b/api/reports/operations-by-description?description=$d" "${auth[@]}"; done
  for p in abc 1f2 ffe; do hit GET "$b/api/reports/accounts-containing?part=$p" "${auth[@]}"; done
  for d in $descs; do hit GET "$b/api/reports/operations-by-description-ci?description=${d^^}" "${auth[@]}"; done
  for p in 0 10 900; do hit GET "$b/api/reports/accounts?page=$p" "${auth[@]}"; done
  for d in 2020-02-01T00:00:00Z 2020-06-01T00:00:00Z; do hit GET "$b/api/reports/operations-since-count?since=$d" "${auth[@]}"; done
done
echo "requests ok=$ok failed=$fail"
