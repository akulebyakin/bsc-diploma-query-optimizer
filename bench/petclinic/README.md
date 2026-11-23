# Spring PetClinic - target application for the MVP

Spike done on 2026-10-28 (PLAN.md Phase 2a, step 2). Purpose: check whether PetClinic on PostgreSQL contains a natural N+1 problem and a natural missing-index candidate, so that the MVP does not need injected defects. No platform code was involved; observations come from Hibernate SQL logging and `EXPLAIN`.

## Pinned version
- Repository: https://github.com/spring-projects/spring-petclinic (license: Apache-2.0, `LICENSE.txt`)
- Commit: `66747e344ec6d4ec5fce2c603c1b61eeeadda8ff` (2025-10-14), the last commit on the first-parent history of `main` that uses **Spring Boot 3.5.6**. Hibernate ORM reported at start-up: 6.6.29.Final.
- Why not the current `main`: at the time of the spike `main` (`500158f7`, 2026-09-29) uses Spring Boot 4.1.0. CONTEXT.md and ADR 0003 assume Spring Boot 3.x / Hibernate 6.x. Decision (2026-10-28): Spring Boot 4 / Hibernate 7 is out of MVP scope and recorded as a limitation and future work (ADR 0004).
- PostgreSQL image: `postgres:18.0` (the image named in the pinned commit's `docker-compose.yml`), digest `sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c`. Database collation `en_US.utf8`.

## Environment
macOS 26.6.2, Apple M4; colima 0.10.3 (6 CPU, 12 GiB), Docker Engine 29.5.2; Temurin 21.0.5 (PetClinic compiled with `--release 17`); PetClinic's own Maven wrapper.

## Rerun the spike
```bash
bench/petclinic/spike.sh
```
The script builds PetClinic at the pinned commit (its tests are skipped), starts a fresh `postgres:18.0` container, creates the scaled data set twice and compares fingerprints, starts PetClinic on it, sends each probe request 3 times and counts the statements per request from the Hibernate SQL log, then runs `EXPLAIN ANALYZE` for the owner search with and without a `text_pattern_ops` index. The container is removed at the end. The report goes to `results/spike-<timestamp>.txt` with date, repository commit, PetClinic commit, image digest and versions; the build and the app log stay in `target/spike/` (not committed). Settings can be overridden through environment variables at the top of the script.

Reference run: `results/spike-20261029-215711.txt` (2026-10-29, repository commit `8a006f0`). It reproduces the manual findings below: same data fingerprint, 21 / 24 / 8 statements per request with 14 / 17 / 6 repeated `visits` statements, Seq Scan without and Index Scan with the `text_pattern_ops` index.

Independent reproduction (2026-10-29, Linux, manual and scripted): [repro-2026-10-29.md](repro-2026-10-29.md), raw logs and plans in `raw/2026-10-29-linux/`. All counts, fingerprints and plan shapes match.

Limits of the method: statement counts come from the Hibernate log, not from the platform collector; all timings are single runs on a warm cache and are not measurements of an effect.

## Commands (manual spike of 2026-10-28)
```bash
git clone https://github.com/spring-projects/spring-petclinic.git
cd spring-petclinic && git checkout 66747e344ec6d4ec5fce2c603c1b61eeeadda8ff
export PG_PASSWORD="$(openssl rand -hex 16)"   # throwaway local container
docker run -d --name qopt-spike-pg -e POSTGRES_PASSWORD="$PG_PASSWORD" -e POSTGRES_USER=petclinic \
  -e POSTGRES_DB=petclinic -p 55432:5432 postgres:18.0
./mvnw -q -B package -DskipTests -Dcheckstyle.skip
# fresh database: PetClinic schema + data, then the seeded scaler from this directory
docker exec qopt-spike-pg psql -U petclinic -d postgres -c "create database scale_test"
cat src/main/resources/db/postgres/schema.sql src/main/resources/db/postgres/data.sql \
  | docker exec -i qopt-spike-pg psql -U petclinic -d scale_test -v ON_ERROR_STOP=1
docker exec -i qopt-spike-pg psql -U petclinic -d scale_test -v ON_ERROR_STOP=1 < scale-data.sql
POSTGRES_PASS="$PG_PASSWORD" POSTGRES_URL=jdbc:postgresql://localhost:55432/scale_test java -jar target/spring-petclinic-3.5.0-SNAPSHOT.jar \
  --spring.profiles.active=postgres --server.port=18080 --logging.level.org.hibernate.SQL=debug
```
Statements per request were counted from the `org.hibernate.SQL` log lines between two requests.

## Data scaler (`scale-data.sql`)
Seeded (`setseed(0.42)`) generator on top of PetClinic's data: 100,000 owners with random 6-letter last names, 2-4 pets per owner, 0-6 visits per pet. Result: 100,010 owners, 299,899 pets, 901,592 visits. Two runs on fresh databases gave identical counts and the same md5 of all last names (`5f9ee09bf60cb25dbcacee253686e264`), so the data set is reproducible. The data are synthetic; random last names make a 3-letter prefix very selective, which favours an index. This is a property of the generated data, not of PetClinic.

## Findings

### 1. N+1: present naturally
`Owner.pets` and `Pet.visits` are `@OneToMany(fetch = FetchType.EAGER)`. For a page of owners (`OwnerRepository.findByLastNameStartingWith`, page size 5) Hibernate issues one `pets` query per owner and one `visits` query per pet:

| Request (scaled data) | Statements | Repeated `visits ... where pet_id = ?` | Repeated `pets ... where owner_id = ?` |
|---|---|---|---|
| `GET /owners?lastName=Abc` | 21 | 14 | 5 |
| `GET /owners?lastName=&page=3` | 24 | 17 | 5 |
| `GET /owners/500` | 8 | 6 | 0 |

- The `visits` N+1 reaches the US2.1 threshold of 10 on the owner list page.
- The `pets` N+1 is capped at 5 by the fixed page size, so it stays below the threshold of 10. Decision (2026-10-28): the threshold stays at 10; this is recorded as a **known detector miss** (a real N+1 not reported by US2.1) and counted as a false negative in Exp.1.
- On the original 10-owner data set the `visits` repeat count is below 10, so scaled data are needed for detection too.

### 2. Missing index: present naturally (with scaled data)
The schema has a btree index on `owners.last_name`, but the search uses `last_name LIKE ? ESCAPE '\'` with a prefix pattern. Under the `en_US.utf8` collation a default btree index cannot serve `LIKE 'prefix%'`, so PostgreSQL scans the table:

- `select count(o1_0.id) from owners o1_0 where o1_0.last_name like 'Abc%' escape '\'`: `Seq Scan on owners`, rows removed by filter 100,003, execution 3.48 ms (single `EXPLAIN ANALYZE`, warm cache).
- With `CREATE INDEX ON owners (last_name text_pattern_ops)` the same statement uses an index scan, execution 0.041 ms (single run). The index was dropped afterwards.
- For an empty search (`LIKE '%'`, which is the default owner list) the plan stays a sequential scan with or without the index.

These are single plan checks, not verification results. The real verdict depends on the workload mix (selective prefixes vs empty search); a mix dominated by empty searches could be `neutral` or `inconclusive`. That is a useful demonstration of why the gate is needed.

### 3. Other observations
- PetClinic runs `schema.sql` on every start (`spring.sql.init.mode=always`), and the pinned schema uses `CREATE INDEX ON ...` without a name or `IF NOT EXISTS`, so every restart adds another duplicate index (`owners_last_name_idx1`, ...). Snapshots must be taken from a database initialised exactly once, or the app must run with `spring.sql.init.mode=never` against the scaled database.
- `GET /owners?lastName=&page=3` took 3.7 s end to end, while its SQL is small. The cause is probably rendering pagination for about 20,000 pages (UNVERIFIED, not investigated). It is outside the database and must not be attributed to SQL.

## Conclusion
No injected defect is needed for the MVP: one natural N+1 (`Pet.visits`, EAGER) and one natural missing-index candidate (`owners.last_name` prefix search, `text_pattern_ops`) exist at the pinned commit with the seeded scaled data. Both observations are tied to the generated data volume and to the `en_US.utf8` collation; both conditions are recorded with every result.
