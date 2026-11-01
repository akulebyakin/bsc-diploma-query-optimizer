# Recorded execution plans

`EXPLAIN (GENERIC_PLAN, FORMAT JSON)` output used by `PlanParserTest`. Recorded on 2026-11-01 with `postgres:18.0`
(`sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c`, PostgreSQL 18.0, aarch64), database
collation `en_US.utf8`, on `../petclinic/schema.sql` plus `../petclinic/scale-data.sql` (20,000 owners, 60,163 pets,
180,316 visits after `ANALYZE`).

| File | Statement (`?` written as `$n`) |
|---|---|
| `owners-count-like.json` | `select count(o1_0.id) from owners o1_0 where o1_0.last_name like $1 escape $2` |
| `pets-by-owner.json` | `select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name from pets p1_0 left join types t1_0 on t1_0.id=p1_0.type_id where p1_0.owner_id=$1 order by p1_0.name` |
| `owners-count-prefix-verbose.json` | `EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON)` of `select count(o1_0.id) from owners o1_0 where o1_0.last_name like 'a%' escape E'\\'` (the planning SQL with the prefix literal) |
| `owners-join-pets.json` | `select o.id from owners o join pets p on p.owner_id=o.id where o.city = $1 and p.name like $2` |

Command (per statement; the VERBOSE fixture through a psql script file, to keep the backslash): `psql -Atc "EXPLAIN (GENERIC_PLAN, FORMAT JSON) <statement>"`.
