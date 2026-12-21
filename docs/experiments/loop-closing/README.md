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
