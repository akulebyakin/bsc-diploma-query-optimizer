# Spring PetClinic: target application for the MVP

Spike of 2026-10-28 (PLAN.md Phase 2a, step 2). Question: does PetClinic on PostgreSQL have a natural N+1 and a natural missing index, so the MVP needs no injected defects? Answer: **yes, both**, with the seeded scaled data. Sources: Hibernate SQL log and `EXPLAIN`, no platform code.

## Setup

| Item | Value |
|---|---|
| PetClinic | https://github.com/spring-projects/spring-petclinic (Apache-2.0), commit `66747e344ec6d4ec5fce2c603c1b61eeeadda8ff` (2025-10-14) |
| Why this commit | last `main` commit on Spring Boot 3.5.6 (Hibernate 6.6.29.Final). `main` moved to Boot 4.1; Boot 4 / Hibernate 7 is out of MVP scope (ADR 0004) |
| PostgreSQL | `postgres:18.0`, digest `sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c`, collation `en_US.utf8` |
| Machine | macOS 26.6.2, Apple M4; colima 0.10.3 (6 CPU, 12 GiB), Docker 29.5.2; Temurin 21.0.5 (`--release 17`) |
| Data (`scale-data.sql`) | `setseed(0.42)`: 100,010 owners (random 6-letter last names), 299,899 pets, 901,592 visits; md5 of all last names `5f9ee09bf60cb25dbcacee253686e264`, same on two fresh databases |

## Rerun

```bash
bench/petclinic/spike.sh
```

```mermaid
flowchart LR
  B[Build PetClinic<br/>pinned commit] --> D[Fresh postgres:18.0<br/>scaled data x2, compare md5]
  D --> A[Start app, 3 requests per probe<br/>count statements in Hibernate log]
  A --> E[EXPLAIN ANALYZE<br/>with / without index]
  E --> R[results/spike-&lt;ts&gt;.txt]
```

Settings: environment variables at the top of the script. Build and app log stay in `target/spike/` (not committed). Reference run: [`results/spike-20261029-215711.txt`](results/spike-20261029-215711.txt) (repo commit `8a006f0`). Independent Linux reproduction: [repro-2026-10-29.md](repro-2026-10-29.md), all counts and plans match.

<details><summary>Manual commands (2026-10-28)</summary>

```bash
git clone https://github.com/spring-projects/spring-petclinic.git
cd spring-petclinic && git checkout 66747e344ec6d4ec5fce2c603c1b61eeeadda8ff
export PG_PASSWORD="$(openssl rand -hex 16)"   # throwaway local container
docker run -d --name qopt-spike-pg -e POSTGRES_PASSWORD="$PG_PASSWORD" -e POSTGRES_USER=petclinic \
  -e POSTGRES_DB=petclinic -p 55432:5432 postgres:18.0
./mvnw -q -B package -DskipTests -Dcheckstyle.skip
docker exec qopt-spike-pg psql -U petclinic -d postgres -c "create database scale_test"
cat src/main/resources/db/postgres/schema.sql src/main/resources/db/postgres/data.sql \
  | docker exec -i qopt-spike-pg psql -U petclinic -d scale_test -v ON_ERROR_STOP=1
docker exec -i qopt-spike-pg psql -U petclinic -d scale_test -v ON_ERROR_STOP=1 < scale-data.sql
POSTGRES_PASS="$PG_PASSWORD" POSTGRES_URL=jdbc:postgresql://localhost:55432/scale_test java -jar target/spring-petclinic-3.5.0-SNAPSHOT.jar \
  --spring.profiles.active=postgres --server.port=18080 --logging.level.org.hibernate.SQL=debug
```
Statements per request = `org.hibernate.SQL` lines between two requests.
</details>

## Finding 1: N+1 (natural)
`Owner.pets` and `Pet.visits` are `@OneToMany(fetch = EAGER)`. A page of owners (page size 5) runs one `pets` query per owner and one `visits` query per pet.

| Request | Statements | Repeated `visits` | Repeated `pets` |
|---|---|---|---|
| `GET /owners?lastName=Abc` | 21 | 14 | 5 |
| `GET /owners?lastName=&page=3` | 24 | 17 | 5 |
| `GET /owners/500` | 8 | 6 | 0 |

| Pattern | Reaches US2.1 threshold 10? | Decision |
|---|---|---|
| `visits` on the list page | yes | detected |
| `pets` (capped at 5 by page size) | no | threshold stays 10; **known detector miss**, false negative in Exp.1 |
| original 10-owner data | no | scaled data needed |

## Finding 2: missing index (natural, scaled data)
Search uses `last_name LIKE 'prefix%'`. Under `en_US.utf8` the default btree index on `owners.last_name` cannot serve it.

| Query | Index | Plan | Time (single run, warm) |
|---|---|---|---|
| `LIKE 'Abc%'` | default btree | Seq Scan, 100,003 rows removed | 3.48 ms |
| `LIKE 'Abc%'` | `text_pattern_ops` | Index Scan | 0.041 ms |
| `LIKE '%'` (default list) | either | Seq Scan | - |

Single plan checks, not verification results. A workload dominated by empty searches may give `neutral` or `inconclusive`: this is why the gate exists. Random last names make a 3-letter prefix very selective; that is a property of the generated data.

## Other observations

| Observation | Consequence |
|---|---|
| `spring.sql.init.mode=always` + unnamed `CREATE INDEX` add a duplicate index on every restart | take snapshots from a database initialised once, or run with `spring.sql.init.mode=never` |
| `GET /owners?lastName=&page=3` takes 3.7 s, SQL is small | probably pagination of ~20,000 pages (UNVERIFIED); not SQL, must not be attributed to it |

Limits: counts come from the Hibernate log, not the platform collector; timings are single runs. Both findings depend on the data volume and the collation, which are recorded with every result.
