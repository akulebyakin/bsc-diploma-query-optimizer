#!/usr/bin/env bash
# load.sh <rounds>: the same seeded request mix each time (owner search by 3-letter prefix, owner page, vets)
set -euo pipefail
B=http://localhost:9966
rounds=${1:-3}
prefixes=$(docker exec petclinic-pg psql -U petclinic -d petclinic -Atc \
  "select distinct left(last_name,3) from owners where id between 20 and 100060 and id % 5000 = 0 order by 1")
owners="1 7 500 1234 5000 25000 50000 75000 99999 100005"
for r in $(seq "$rounds"); do
  curl -s -o /dev/null -w "%{http_code} %{time_total}s /owners?lastName=\n" "$B/owners?lastName="
  for p in $prefixes; do curl -s -o /dev/null -w "%{http_code} %{time_total}s /owners?lastName=$p\n" "$B/owners?lastName=$p"; done
  for o in $owners; do curl -s -o /dev/null -w "%{http_code} %{time_total}s /owners/$o\n" "$B/owners/$o"; done
  curl -s -o /dev/null -w "%{http_code} %{time_total}s /vets.html\n" "$B/vets.html"
done
