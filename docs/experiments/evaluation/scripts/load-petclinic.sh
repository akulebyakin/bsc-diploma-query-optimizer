#!/usr/bin/env bash
# load-petclinic.sh <base url> <db container> <db>: seeded request mix of Experiment 1 for PetClinic (3 rounds).
# Ordinary pages as in the loop-closing experiment plus every endpoint of ground-truth/petclinic.csv.
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
b=$1; q() { docker exec "$1" psql -U eval -d "$2" -Atc "$3"; }
prefixes=$(q "$2" "$3" "select distinct left(last_name,3) from owners where id between 20 and 100060 and id % 10000 = 0 order by 1")
names=$(q "$2" "$3" "select lower(last_name) from owners where id in (777, 33333, 66666) order by id")
phones=$(q "$2" "$3" "select telephone from owners where id in (1234, 45678, 90000) order by id")
visit=$(q "$2" "$3" "select max(id) from visits")
for round in 1 2 3; do
  hit GET "$b/owners?lastName="
  for p in $prefixes; do hit GET "$b/owners?lastName=$p"; done
  for o in 1 7 500 25000 75000 99999; do hit GET "$b/owners/$o"; done
  hit GET "$b/vets.html"
  hit GET "$b/reports/recent-visits"
  for p in 0 7 300; do hit GET "$b/reports/owner-pet-counts?page=$p"; done
  for t in $phones; do hit GET "$b/reports/owners-by-phone?telephone=$t"; done
  for d in 2020-02-01 2020-06-01; do hit GET "$b/reports/visits-since-count?from=$d"; done
  hit GET "$b/reports/dashboard"
  hit POST "$b/reports/visits/import?petId=$((100 + round))&n=20"
  hit POST "$b/reports/notes/import?visitId=$visit&n=20"
  for p in 0 10 2000; do hit GET "$b/reports/visits?page=$p"; done
  for d in 2025-06-10 2025-06-15 2025-06-20; do hit GET "$b/reports/visits-after?from=$d"; done
  for p in abc xyz qwe; do hit GET "$b/reports/owners-containing?part=$p"; done
  for n in $names; do hit GET "$b/reports/owners-by-name?lastName=$n"; done
done
echo "requests ok=$ok failed=$fail"
