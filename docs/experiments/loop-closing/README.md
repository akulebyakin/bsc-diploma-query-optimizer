# Experiment T4: closing the loop on Spring PetClinic

- **Research question.** Does the platform close the loop for each problem type on a real application? The loop is:
  detect the problem, suggest a fix, verify the fix by replay, decide, apply the fix in the application, and let the
  next analysis report the problem as NOT_DETECTED. Where the loop does not close, why not?
- **Hypothesis.** For a full table scan and for an N+1 load, the suggested fix is verified IMPROVES, accepted, and the
  problem is NOT_DETECTED after the fix is applied.
- **Setup.**
  - **Application.** Spring PetClinic `500158f` (Spring Boot 4.1.0, Hibernate 7.4.1), the commit of the manual
    end-to-end test (`docs/testing/e2e-petclinic-2026-11-27`). The only change is the dependency
    `qopt-spring-boot4-starter` 0.1.0-SNAPSHOT.
  - **Application data.** `postgres:18.0` with PetClinic's schema and data plus `bench/petclinic/scale-data.sql`
    (seeded): 100,010 owners, 299,899 pets, 901,592 visits.
  - **Platform.**
    - Code: commit `ffe6ec9` of branch `feat/loop-closing-evidence`. It contains T1, the N+1 replay (ADR 0035); the
      analysis window (ADR 0036); and the scripts-account fix (ADR 0037).
    - Processes: the services run as jars on the host, against `docker-compose.yml` infrastructure (PostgreSQL 18.0,
      Kafka 4.1.1, Redis 8.2.2, Keycloak 26.8.2).
    - Worker settings: analysis window 2 minutes (`QOPT_ANALYSIS_WINDOW=2m`), defaults otherwise.
  - **Machine.** Cloud container with 4 CPUs and 15 GiB RAM, Linux 6.18, Docker 29.9.3, Java 25.0.5.1. The replay
    container is limited to 2 CPUs and 1 GB, as on the production VM.
  - **Load.** `scripts/load.sh 3`, the request mix of the manual test: 96 HTTP requests per load, all answered 200 in
    every run.
  - **Steps.** `scripts/loop.sh` runs every step through the web API with the bearer token of `qopt-scripts` (section
    "Reproduce").
- **Variables.**
  - Problem type: N+1 or full scan.
  - Per-statement latency added in the N+1 replay: 0 ms (default) or 0.2 ms. 0.2 ms is the value of `ReplayIT`; it is
    a modelling assumption, not a measured network latency (ADR 0005, ADR 0035).
  - Measured runs per variant: 20, and 40 for a second attempt after INCONCLUSIVE, as the result page suggests.
- **Metrics.**
  - Verdict and its inputs: ratio of geometric means after/before with 95% interval, baseline coefficient of
    variation with its limit of 10% (ADR 0006).
  - Queries per replayed request before and after.
  - Problem status after the second analysis.
- **Baseline.** The application without the fix (the before-variant of each verification). This is a functional end-to-end
  check of the platform, not a comparison with B1-B3; it does not measure detection accuracy (Exp. 1) or the speedup
  distribution (Exp. 2).

## Results
Raw responses are in `results/<case>/<start time>/`, one JSON file per step. Times are UTC, all on 2026-11-30.

| Case, start | Detected | Suggestion | Verification (runs per variant) | Ratio after/before (95% interval) | Baseline variation | Queries per request | Decision | After the fix |
|---|---|---|---|---|---|---|---|---|
| Full scan, 08:56 | 2 full scans of `owners` (page and count query), about 100,010 rows | 1 index, `owners (last_name text_pattern_ops)`, for both problems | IMPROVES (20) | 0.0187 (0.0172-0.0203) | 5.3% | 1 / 1 | accepted | both problems NOT_DETECTED |
| N+1, latency 0, 08:53 | "Repeated queries on visits", 19 per request | `@BatchSize(size = 32)` on pets -> visits.pet_id | INCONCLUSIVE (20) | 0.615 (0.547-0.692) | 13.7% | 4.3 / 2.0 | not decided | fix not applied |
| N+1, latency 0, 08:54 | the same, 19 per request | the same | INCONCLUSIVE (20), INCONCLUSIVE (40) | 0.712 (0.612-0.828); 0.680 (0.546-0.847) | 22.1%; 42.2% | 3.8 / 2.0; 3.9 / 2.0 | not decided | fix not applied |
| N+1, latency 0.2 ms, 09:00 | the same, 18 per request | the same | IMPROVES (20) | 0.562 (0.524-0.601) | 9.2% | 4.0 / 2.0 | accepted | NOT_DETECTED |

Details:
- **Full scan.** Median run 2,774 ms before and 53 ms after. After the index was created in the PetClinic database
  and a new copy was registered, the second analysis planned the same statements on the new copy: no full scan, and
  the problems went OPEN → NOT_DETECTED. The suggestion went UNVERIFIED → VERIFIED → ACCEPTED (`decision.json`).
- **N+1 with 0.2 ms.** Median run 119 ms before and 67 ms after.
  - The fix was applied by starting PetClinic with `hibernate.default_batch_fetch_size=32`, the batch size of the
    suggestion. The first suggested change is `@BatchSize(size = 32)` on the association; the global setting is the
    second, equivalent option of the same suggestion and needs no source change.
  - After the 2-minute window, the second analysis read only the 363 statements of the fixed application; the first
    read 1,546.
  - The PetClinic index of the full-scan case was still in place, so this project had no full-scan problem.
- **Statement counts of the N+1 runs.** In both runs at latency 0, the first analysis read 1,561 statements for the
  same 96 requests; at 0.2 ms it read 1,546.

## Interpretation
- **Full scan.** The loop closes in one pass. The effect (about 50 times faster per run) is far larger than the noise
  of this machine.
- **N+1.** The effect itself is stable: all four measurements put the ratio between 0.52 and 0.85, intervals
  included, and one replayed request needs 2 statements instead of about 4.
  - At latency 0 the verdict rule refused to decide three times. The baseline varied by 13.7-42.2%, more than the
    10% limit, on a machine whose 4 CPUs the replay shared with Kafka, Keycloak and the four Java processes.
  - With the 0.2 ms model the measured runs are longer and less noisy relative to their length; variation was 9.2%
    and the verdict IMPROVES.
  - So whether an N+1 fix gets a verdict depends on the latency model and on the noise of the machine, not only on
    the fix. The gate behaved as designed: on noisy measurements it gave no verdict instead of a wrong one.
- **The loop needed two platform changes**, found by this experiment:
  - **Analysis window (ADR 0036).** Every analysis read every statement the project ever recorded, so a fixed N+1
    could never become NOT_DETECTED.
  - **Scripts account (ADR 0037).** The documented setup of the scripts account was refused with 401.

## Limitations and failure cases
- **Not a measurement of real network latency.** 0.2 ms is a model value; the owner's deployment has not been
  measured. The N+1 verdict at latency 0 is the conservative one and was INCONCLUSIVE here.
- **One machine, one run per configuration.** A shared cloud container; noise differs on a laptop (the manual test
  needed 30-40 runs for an index) and on the VM. No repeated series, so the variation of the verdict itself is unknown.
- **SQL-level replay of the N+1 fix.** One parent execution (the pets of one owner) stands for one request (ADR 0035).
  PetClinic's real request runs the pets statement once per owner of the page, so the application's own saving is not
  what was measured.
- **Window of 2 minutes instead of the default 24 h.** It makes the experiment finish in minutes, and the script waits
  for it. With the default, the N+1 would turn NOT_DETECTED up to a day after the fix.
- **Applying the fix is done by the script.** The index DDL is executed as suggested; the N+1 fix uses the global batch
  setting. A developer applying `@BatchSize` in code would deploy a new build, which was not done here.
- **No "JOIN FETCH" case.** Only one of the three suggested ORM changes was applied.
- **Two of three problem types.** The platform detects only N+1 and full scans; there is no third type to close.

## Rerun on 2026-12-21
Same scripts, PetClinic `500158f`, a fresh cloud container of the same size (4 CPUs, 15 GiB); platform at commit
`5f6f267` of `main`. Raw responses in `results/full-scan/2026-12-21T0505/` and `results/n-plus-one/2026-12-21T0509/`.

| Case | Verification (runs per variant) | Ratio after/before (95% interval) | Baseline variation | Median before / after | Decision | After the fix |
|---|---|---|---|---|---|---|
| Full scan | INCONCLUSIVE (20), INCONCLUSIVE (40) | 0.0181 (0.0165-0.0198); 0.0182 (0.0169-0.0196) | 11.7%; 12.4% | 3,180 / 58 ms; 2,680 / 48 ms | not decided | fix not applied |
| N+1, latency 0 | IMPROVES (20) | 0.672 (0.632-0.715) | 8.1% | 113 / 74 ms | accepted | NOT_DETECTED (378 statements read instead of 1,561) |

- **Full scan.** The effect is the same as on 2026-11-30 (ratio 0.019 then, 0.018 now), but the baseline varied by
  11.7% and 12.4%, above the 10% limit, so the rule gave no verdict twice. The loop did not close in this run. The
  ratio is about 50 times below 1, so the refusal is caused by the variation rule alone, not by doubt about the
  direction of the effect. This is a cost of the rule: on a noisy machine it also blocks very large effects.
- **N+1 at latency 0.** On 2026-11-30 the same case was INCONCLUSIVE three times (variation 13.7-42.2%); this time the
  variation was 8.1% and the verdict IMPROVES with the same ratio range (0.67 now, 0.62-0.71 then). Whether an N+1
  fix at latency 0 is accepted therefore depends on the noise of the run, as the interpretation above says.
- Both configurations that were repeated changed their verdict between the two days (full scan IMPROVES ->
  INCONCLUSIVE, N+1 at latency 0 INCONCLUSIVE -> IMPROVES), while the ratios stayed in the same range; the 0.2 ms
  case was not repeated. A series of at least 10 runs per case is
  needed for a rate; it was not done.

## Reproduce
From the repository root, with Docker, JDK 25 and the local images of `docker-compose.yml`. State goes to
`private/loop-closing/` (git-ignored); the `.env` there is generated with random secrets.

```bash
export JAVA_HOME=/opt/jdk25            # any JDK 25
```

```bash
docs/experiments/loop-closing/scripts/petclinic.sh prepare
```

```bash
docs/experiments/loop-closing/scripts/petclinic.sh db
```

```bash
LOOP_ANALYSIS_WINDOW=2m docs/experiments/loop-closing/scripts/platform.sh up
```

```bash
docs/experiments/loop-closing/scripts/loop.sh setup
```

```bash
docs/experiments/loop-closing/scripts/loop.sh full-scan
```

```bash
LOOP_ANALYSIS_WINDOW=2m docs/experiments/loop-closing/scripts/loop.sh n-plus-one
```

```bash
LOOP_LATENCY_MS=0.2 docs/experiments/loop-closing/scripts/platform.sh restart-api loop-runner@example.org
```

```bash
LOOP_ANALYSIS_WINDOW=2m docs/experiments/loop-closing/scripts/loop.sh n-plus-one
```

```bash
docs/experiments/loop-closing/scripts/platform.sh down
```

- `full-scan` leaves the index in the PetClinic database; run `petclinic.sh db` again for a clean start.
- `loop.sh` stops a case at a verdict other than IMPROVES and does not apply the fix.
- The access key of each project stays in `private/loop-closing/`; the result files contain ids, statuses and numbers
  only.

Commit of the scripts and results: see `git log -- docs/experiments/loop-closing`. Date: 2026-11-30.
