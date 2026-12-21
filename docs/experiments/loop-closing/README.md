# Experiment T4: closing the loop on Spring PetClinic

```mermaid
flowchart LR
    D[detect] --> S[suggest] --> V[verify by replay] --> C[decide] --> A[apply in the app] --> R[next analysis:<br/>NOT_DETECTED]
```

| Item | Value |
|---|---|
| Question | Does the platform close this loop for each problem type on a real application? Where not, why? |
| Hypothesis | for a full scan and an N+1 load the fix is verified IMPROVES, accepted, and the problem is NOT_DETECTED after applying it |
| Application | Spring PetClinic `500158f` (Boot 4.1.0, Hibernate 7.4.1) + `qopt-spring-boot4-starter` only |
| Data | `postgres:18.0`, PetClinic data + `bench/petclinic/scale-data.sql`: 100,010 owners, 299,899 pets, 901,592 visits |
| Platform | commit `ffe6ec9` (N+1 replay ADR 0035, analysis window ADR 0036, scripts account ADR 0037); jars on the host against `docker-compose.yml` infrastructure; `QOPT_ANALYSIS_WINDOW=2m` |
| Machine | cloud container, 4 CPUs, 15 GiB, Docker 29.9.3, Java 25.0.5.1; replay container 2 CPUs, 1 GB (as production) |
| Load | `scripts/load.sh 3`: 96 requests per load, all 200 |
| Steps | `scripts/loop.sh` through the web API with the `qopt-scripts` token |
| Variables | problem type; N+1 per-statement latency 0 or 0.2 ms (a model value from `ReplayIT`, not measured, ADR 0005, 0035); runs per variant 20, then 40 after INCONCLUSIVE |
| Metrics | verdict, ratio after/before with 95 % interval, baseline CV vs 10 % limit (ADR 0006); queries per replayed request; status after the second analysis |
| Baseline | the application without the fix (before-variant). A functional end-to-end check, not Exp. 1 (accuracy) or Exp. 2 (speedups) |

## Results
Raw responses are in `results/<case>/<start time>/`, one JSON file per step. Times are UTC, all on 2026-11-30.

| Case, start | Detected | Suggestion | Verification (runs per variant) | Ratio after/before (95% interval) | Baseline variation | Queries per request | Decision | After the fix |
|---|---|---|---|---|---|---|---|---|
| Full scan, 08:56 | 2 full scans of `owners` (page and count query), about 100,010 rows | 1 index, `owners (last_name text_pattern_ops)`, for both problems | IMPROVES (20) | 0.0187 (0.0172-0.0203) | 5.3% | 1 / 1 | accepted | both problems NOT_DETECTED |
| N+1, latency 0, 08:53 | "Repeated queries on visits", 19 per request | `@BatchSize(size = 32)` on pets -> visits.pet_id | INCONCLUSIVE (20) | 0.615 (0.547-0.692) | 13.7% | 4.3 / 2.0 | not decided | fix not applied |
| N+1, latency 0, 08:54 | the same, 19 per request | the same | INCONCLUSIVE (20), INCONCLUSIVE (40) | 0.712 (0.612-0.828); 0.680 (0.546-0.847) | 22.1%; 42.2% | 3.8 / 2.0; 3.9 / 2.0 | not decided | fix not applied |
| N+1, latency 0.2 ms, 09:00 | the same, 18 per request | the same | IMPROVES (20) | 0.562 (0.524-0.601) | 9.2% | 4.0 / 2.0 | accepted | NOT_DETECTED |

| Detail | |
|---|---|
| Full scan | median run 2,774 ms → 53 ms. Index created, new copy registered; second analysis: no full scan, OPEN → NOT_DETECTED; suggestion UNVERIFIED → VERIFIED → ACCEPTED |
| N+1, 0.2 ms | median 119 ms → 67 ms. Fix applied as `hibernate.default_batch_fetch_size=32` (the suggestion's second, equivalent option, no source change). Second analysis read 363 statements (first: 1,546) |
| Statement counts | first analysis: 1,561 statements at latency 0, 1,546 at 0.2 ms, for the same 96 requests |

## Interpretation
| Finding | |
|---|---|
| Full scan | the loop closes in one pass; the effect (about 50x) dwarfs the noise |
| N+1 effect | stable: all four ratios 0.52-0.85, intervals included; 2 statements per request instead of about 4 |
| N+1 verdict | at latency 0 the rule refused three times (baseline CV 13.7-42.2 % on 4 shared CPUs); at 0.2 ms runs are longer, CV 9.2 %, IMPROVES. The verdict depends on the latency model and machine noise; the gate gave no verdict rather than a wrong one |
| Platform changes found | analysis window (ADR 0036): every analysis read all history, so a fixed N+1 never became NOT_DETECTED; scripts account (ADR 0037): documented setup returned 401 |

## Limitations and failure cases
| Limitation | |
|---|---|
| Latency is a model | 0.2 ms not measured on the deployment; latency 0 is the conservative case |
| One machine, one run per configuration | shared container; noise differs on a laptop and the VM; verdict variation unknown |
| SQL-level N+1 replay | one parent execution stands for a request (ADR 0035); PetClinic runs the pets statement once per owner on a page |
| 2-minute window | default is 24 h: NOT_DETECTED up to a day after the fix |
| Script applies the fix | DDL as suggested; N+1 via the global setting, no new build with `@BatchSize` |
| Coverage | no `JOIN FETCH` case; two of three problem types |

## Reproduce
From the repository root, with Docker, JDK 25 and the local images of `docker-compose.yml`. State goes to
`private/loop-closing/` (git-ignored); the `.env` there is generated with random secrets.

```bash
export JAVA_HOME=/opt/jdk25            # any JDK 25
S=docs/experiments/loop-closing/scripts
$S/petclinic.sh prepare
$S/petclinic.sh db
LOOP_ANALYSIS_WINDOW=2m $S/platform.sh up
$S/loop.sh setup
$S/loop.sh full-scan
LOOP_ANALYSIS_WINDOW=2m $S/loop.sh n-plus-one
LOOP_LATENCY_MS=0.2 $S/platform.sh restart-api loop-runner@example.org
LOOP_ANALYSIS_WINDOW=2m $S/loop.sh n-plus-one
$S/platform.sh down
```

- `full-scan` leaves the index in the PetClinic database; run `petclinic.sh db` again for a clean start.
- `loop.sh` stops a case at a verdict other than IMPROVES and does not apply the fix.
- The access key of each project stays in `private/loop-closing/`; the result files contain ids, statuses and numbers
  only.

Commit of the scripts and results: see `git log -- docs/experiments/loop-closing`. Date: 2026-11-30.
