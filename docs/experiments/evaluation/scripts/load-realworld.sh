#!/usr/bin/env bash
# load-realworld.sh <base url> <db container> <db>: seeded request mix of Experiment 1 for RealWorld (3 rounds).
# Registers its own user (the generated users have no usable password) and calls the Conduit API and every endpoint
# of ground-truth/realworld.csv.
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
b=$1; q() { docker exec "$1" psql -U eval -d "$2" -Atc "$3"; }
pw=$(openssl rand -hex 12); me="loadrunner$RANDOM"
curl -s -o /dev/null -X POST "$b/users" -H 'Content-Type: application/json' \
  --data "{\"user\":{\"email\":\"$me@example.org\",\"username\":\"$me\",\"password\":\"$pw\"}}"
login() { curl -s -X POST "$b/users/login" -H 'Content-Type: application/json' \
  --data "{\"user\":{\"email\":\"$me@example.org\",\"password\":\"$pw\"}}" | jq -r .user.token; }
tok=$(login); auth=(-H "Authorization: Token $tok")
slugs=$(q "$2" "$3" "select slug from articles where id in (1500, 40000, 90000) order by id")
users=$(q "$2" "$3" "select name from users where id in (1100, 9000, 19000) order by id")
emails=$(q "$2" "$3" "select upper(email) from users where id in (1200, 9100, 19100) order by id")
article=$(q "$2" "$3" "select max(id) from articles"); author=$(q "$2" "$3" "select min(id) from users")
for round in 1 2 3; do
  tok=$(login); auth=(-H "Authorization: Token $tok"); ok=$((ok + 1))
  for p in 0 20 4000; do hit GET "$b/articles?offset=$p&limit=20&page=$((p / 20))"; done
  for t in tag5 tag77; do hit GET "$b/articles?tag=$t"; done
  for u in $users; do hit GET "$b/profiles/$u"; hit GET "$b/articles?author=$u"; done
  for s in $slugs; do hit GET "$b/articles/$s"; hit GET "$b/articles/$s/comments" "${auth[@]}"; done
  hit GET "$b/tags"
  hit GET "$b/articles/feed" "${auth[@]}"
  hit GET "$b/reports/favorite-counts" "${auth[@]}"
  hit GET "$b/reports/tag-cloud" "${auth[@]}"
  hit POST "$b/reports/comments/import?articleId=$article&authorId=$author&n=20" "${auth[@]}"
  hit POST "$b/reports/views/import?articleId=$article&n=20" "${auth[@]}"
  for d in 2025-06-10T00:00:00Z 2025-06-20T00:00:00Z 2025-07-01T00:00:00Z; do
    hit GET "$b/reports/comments-since?since=$d" "${auth[@]}"; done
  for d in 2021-03-04 2022-07-08 2024-01-02; do hit GET "$b/reports/articles-on?day=$d" "${auth[@]}"; done
  for p in abc 1f2 ffe; do hit GET "$b/reports/articles-containing?part=$p" "${auth[@]}"; done
  for e in $emails; do hit GET "$b/reports/users-by-email?email=$e" "${auth[@]}"; done
  for p in 0 10 3000; do hit GET "$b/reports/comments?page=$p" "${auth[@]}"; done
  for d in 2020-02-01T00:00:00Z 2020-06-01T00:00:00Z; do hit GET "$b/reports/articles-since-count?since=$d" "${auth[@]}"; done
done
echo "requests ok=$ok failed=$fail"
