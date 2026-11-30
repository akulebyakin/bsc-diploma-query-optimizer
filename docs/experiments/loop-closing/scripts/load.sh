#!/usr/bin/env bash
# load.sh <rounds>: the request mix of the manual end-to-end test (docs/testing/e2e-petclinic-2026-11-27/scripts/load.sh):
# per round one empty owner search, owner searches by 3-letter prefixes taken from the data, 10 owner pages, the vets page.
set -euo pipefail
b=http://localhost:9966
prefixes=$(docker exec qopt-loop-petclinic-pg psql -U petclinic -d petclinic -Atc \
  "select distinct left(last_name,3) from owners where id between 20 and 100060 and id % 5000 = 0 order by 1")
owners="1 7 500 1234 5000 25000 50000 75000 99999 100005"
ok=0; fail=0
hit() { if [[ $(curl -s -o /dev/null -w '%{http_code}' "$1") == 200 ]]; then ok=$((ok + 1)); else fail=$((fail + 1)); fi; }
for _ in $(seq "${1:-3}"); do
  hit "$b/owners?lastName="
  for p in $prefixes; do hit "$b/owners?lastName=$p"; done
  for o in $owners; do hit "$b/owners/$o"; done
  hit "$b/vets.html"
done
echo "requests ok=$ok failed=$fail"
