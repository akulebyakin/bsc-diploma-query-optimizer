# Replay IT smoke run (2026-11-01)

**This is an integration-test smoke run, not an experiment.** It shows that the `qopt-replay` protocol runs end to end and records its evidence. It does not follow `TEMPLATE.md`: there is no research question, the data are synthetic, and each case is a single verification on a laptop. The numbers must not be cited as speedups of the approach.

## Setup
- **Command:**
  ```bash
  DOCKER_HOST=unix://$HOME/.colima/default/docker.sock TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock ./mvnw verify
  ```
- **Code:** commit `dc6660b` on branch `feat/replay` (PR #39). Two consecutive runs, started 2026-11-01T21:47:54Z and 21:48:48Z.
- **Host:** macOS 26.6.2, Apple M4, colima 0.10.3 (6 CPU, 12 GiB), Docker Engine 29.5.2, Temurin 21.0.5, PostgreSQL JDBC 42.7.14.
- **Snapshot container:** `postgres:18.0@sha256:41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c`.
  - Limits: 2 CPUs and 2 GiB. The cgroup read back `cpu.max = 200000 100000` and `memory.max = 2147483648`.
  - Settings: `jit=off`, `autovacuum=off`, `shared_buffers=512MB`, `fsync=off`, `plan_cache_mode=auto`; `prepareThreshold=5`.
- **Data:** `qopt-replay/src/test/resources/petclinic-shaped.sql`. PetClinic tables and indexes; seeded data with 60,000 owners, 2–4 pets each and 0–6 visits per pet. The data are generated in a throwaway container and dumped with `pg_dump -Fc` (6.5 MB); the tests then use only that file.
- **Protocol:** 3 warm-ups per variant, then calibration to at least 50 ms per run, then 10 measured runs per variant in seeded interleaved pairs, each run inside `BEGIN … ROLLBACK`. Verdict from `qopt-verdict` with ADR 0006 defaults.
- **Cases:**
  - Index: the PetClinic owner search and count, both with prefix `LIKE ? escape ?` on `owners.last_name`. The after variant gets `create index … (last_name text_pattern_ops)`; the before variant has only PetClinic's default btree index, which cannot serve the prefix `LIKE` under `en_US.utf8`. 10 parameter sets, LIKE prefix length 3, offset 0 and page size 5 supplied as fixed values.
  - N+1: pets of one sampled owner (parent statement), then visits per pet (child statement). One parent parameter set, latency 0.2 ms per statement. After variant: `pet_id = any (?)` with an array (default); for comparison, the same with `IN (?, …)`.

## Results
| Case | Run | Verdict | Ratio (after/before) | 95% CI | Baseline CV | Median before / after (ms) | Repetitions | Statements per run before / after |
|---|---|---|---|---|---|---|---|---|
| Index | 1 | INCONCLUSIVE | 0.1489 | [0.1277, 0.1736] | 11.2% | 352.8 / 49.7 | 7 | 140 / 140 |
| Index | 2 | IMPROVES | 0.1549 | [0.1517, 0.1582] | 0.7% | 366.5 / 56.5 | 8 | 160 / 160 |
| N+1, `= any (?)` | 1 | IMPROVES | 0.6847 | [0.6689, 0.7008] | 3.0% | 68.4 / 47.1 | 44 | 132 / 88 |
| N+1, `= any (?)` | 2 | IMPROVES | 0.6811 | [0.6617, 0.7012] | 2.2% | 70.7 / 48.2 | 44 | 132 / 88 |
| N+1, `IN (…)` | 1 | IMPROVES | 0.6758 | [0.6326, 0.7221] | 6.9% | 72.3 / 49.1 | 45 | 135 / 90 |
| N+1, `IN (…)` | 2 | IMPROVES | 0.6836 | [0.6686, 0.6990] | 2.2% | 73.8 / 50.1 | 46 | 138 / 92 |

- **N+1 workload.** Per execution, before: 1 parent and 2 child statements; after: 1 parent and 1 batch statement. Both forms read the same child-id digest and 8 rows.
- **Latency.** The effective per-statement latency (waited time ÷ statements) was 200,059–200,451 ns against 200,000 configured.
- **Evidence notes.** In run 1 the after-variant median was below 50 ms in the index case and in both N+1 cases; in run 2, in the `= any (?)` case. Calibration comes from warm-up runs, and the measured runs were somewhat faster than the warm-ups.
- **Timing.** `ReplayIT` took 26.3 s in both runs; the whole `./mvnw verify` took 53.8 s and 54.9 s.

## Interpretation and limits
- **Robust across runs.** The direction of both effects; statement counts; identical ids in both variants; the index used only in the after plan.
- **Not robust.** The index verdict changed between two consecutive runs (CV 11.2% against 0.7%). Laptop noise alone can move a large, real effect into INCONCLUSIVE under the 10% CV gate of ADR 0006, which is the conservative behaviour the ADR intends.
- **The N+1 effect is mostly the modelled latency.** With 0.2 ms per statement and 3 against 2 statements per execution, a ratio of about 0.68 is close to what the latency model alone gives. It depends on the configured latency and on the 2 pets of the sampled owner.
- **The index effect depends on the data and on synthesis.** Random 6-letter last names and a 3-letter prefix make the prefix very selective.

## Earlier runs (same day, not on a commit of the final code)
These led to protocol changes and are listed for honesty:
- **Commit `3bff738`, 21:29Z.** Index IMPROVES, ratio 0.1722, CV 6.2%. N+1 `IN (…)` IMPROVES, ratio 0.6695, CV 4.6%. Calibration came from one cold execution, and measured medians were below 50 ms (N+1 37.9 / 25.5 ms).
- **Uncommitted versions.**
  - In one run, a protocol that warmed up with one repetition gave an index INCONCLUSIVE at CV 14.4%, with the first before runs at 413–530 ms against about 365 ms later.
  - In another, an N+1 baseline CV of 18.2% gave INCONCLUSIVE.

## Hibernate batch-fetch SQL (input to the ADR 0005 amendment)
- **Command:** `bench/petclinic/batchsize-check.sh`, run with `PETCLINIC_REPO` pointing at a local clone of PetClinic at the same pinned commit.
- **When and what:** 2026-11-01T21:40:50Z. PetClinic `66747e34` with `bench/petclinic/batchsize-visits.patch` (`@BatchSize(size = 20)` on `Pet.visits`), Hibernate ORM 6.6.29.Final, PostgreSQL 18.0, scaled data from `bench/petclinic/scale-data.sql`.
- **Repository state:** the report header names repository commit `3bff738`; the script and patch were not committed yet and were then committed unchanged in `a1e83ed`.
- **Captured SQL** (report `bench/petclinic/results/batchsize-20261101-224050.txt`):
  ```
  select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id = any (?) order by v1_0.visit_date
  binding parameter (1:ARRAY) <- [[76702, 76699, 76700, 76701]]
  ```
- **Statement counts:** `GET /owners?lastName=Abc` and `GET /owners?lastName=&page=3` issued 12 statements each, against 21 and 24 without the fix (`bench/petclinic/README.md`). There was one batch per owner, and the array was not padded.
