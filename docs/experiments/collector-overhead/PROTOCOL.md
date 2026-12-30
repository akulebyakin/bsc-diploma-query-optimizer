# Protocol: effect of the collector on the application (NFR1, NFR6)

Fixed on 2026-12-26 before the measured runs. Before it, smoke tests and a profile (Java Flight Recorder) had shown an
avoidable cost per statement; it was removed first, so both versions are measured. Later changes are listed at the end.

| Item | Value |
|---|---|
| Question | How much slower does an application get, and how much more CPU does it use, with the collector? |
| Hypothesis (NFR1) | At 200 requests/s and default sampling (every request): p95 latency up <= 5%, CPU up <= 3% |
| Collector | **before**: the version planned for release (`0e99362`, ADR 0076 and 0084); **after**: the same with the speed-up; default settings |
| Baseline | the same application **without the dependency** |
| Platform | a stand-in that accepts and counts batches (`scripts/sink.py`); its CPU is not the application's |

## Parts
| Part | Application | Load | Runs |
|---|---|---|---|
| A. Ordinary pages | PetClinic `500158f`, 100,010 owners | 200 requests/s, 8 windows of 10 s: 50% owner page, 30% search, 10% vets, 10% new visit; fixed seed | 10 (before: 4) |
| B. Many statements | same JVM: a page with 51 short statements (N+1) | 20 requests/s, 6 windows of 10 s | 10 (before: 4) |
| C. Background work | `background-app/`: a transaction of 5 short statements as `@Async`, `@Scheduled`, Kafka listener, Temporal activity, and in a plain thread pool | a fixed backlog, last of 3 rounds | 8 (before: 4) |
| D. Platform fails | as A and B, the platform answers 500 or never answers | as A and B | 2 per failure |

B and C are the expensive cases: the cost of the collector is per statement, and the statements are short.
NFR1 is judged on part A of **after**; B and C have no limit in it; they are reported, not judged.

## Method
- Each run is a new JVM. In A, B and D a block starts one JVM per variant, warms all up together (100 s per JVM, in D 130 s, at least 20,000 requests each), and gives the load to
  one at a time, in windows of random order. In C the variants run one after the other in random order. Four cores: application on 0-2; PostgreSQL,
  load generator, stand-in and Kafka on core 3.
- Load at a constant arrival rate (vegeta), so a slow answer does not reduce the load.
- CPU: user and system time of the application process (`/proc`), per request.
- Effect: ratio to the baseline of the same block; geometric mean with a 95% t interval on the logs.
- NFR1 read strictly, both limits as relative change: **met** if the interval ends at or below the limit, **not met** if it starts
  above it, otherwise **undecided**.
- A run counts only if every request succeeded and, with a working platform, all events arrived and none was dropped.

## Changes
- 2026-12-26, after the first 3 runs: they were stopped and discarded. A look at CPU over time showed that the JIT compiler
  was still busy after 100 s, and longer with the collector than without it. The warm-up is now 150 s, and the CPU time
  of the compiler threads is recorded separately.
- 2026-12-26, after 6 more runs (`results/http-one-jvm-at-a-time.jsonl`, not used): the speed of the machine changed by more
  than 10% between two runs, so a comparison of runs minutes apart could not decide a limit of 3 to 5%. The variants of a
  block now run side by side and take turns in windows of 10 s.
- 2026-12-26: one block of A and B did not reach 20,000 warm-up requests in one JVM (19,660) and was repeated. The first
  series of part D failed the same check (19,944), so part D ran with 130 s of warm-up per JVM; A and B had 100 s.
- 2026-12-26: part D also got the variant without the collector side by side, and 2 blocks.

## Second series (after ADR 0094)
Planned after the profile and before its runs, on 2026-12-26. Same question, limits, load and rule for "met".

| Item | Value |
|---|---|
| Collector | this version: ADR 0094, and the changes of ADR 0087 that the first series did not cover |
| Variants of A and B | **without**; **all requests**; **one in five** (`qopt.sample-rate=0.2`) |
| Variants of C | without; everything collected |
| Runs | A and B: 10 blocks, warm-up 130 s per JVM; C: 8 blocks |
| Judged | NFR1 for all requests and for one in five separately |
| Places in the code | `scripts/check_places.py`: the same 12,000 requests to the version before and after; statements and places compared |

Change on 2026-12-26: the series was stopped after 5 blocks (`results/http-second-stopped.jsonl`, not used), because
they showed that the version was still too expensive: p95 about +8%, CPU about +6% with all requests. The rest of
ADR 0094 was built (one check of a place per second, written-out `ResultSet`), and the series started again from block 1.

## Third series
Fixed on 2026-12-26 after the second series and before its runs. Same question, limits, load and rule for "met"; NFR1 is judged on it.

| Item | Value |
|---|---|
| Why | the CPU per request still fell by 10% in the 8 minutes after the warm-up of the second series, with and without the collector; and the wrapper of prepared statements became cheaper |
| Variants of A and B | without; all requests (default) |
| Runs | 10 blocks, warm-up 260 s per JVM instead of 130 s |

## Fourth series
Fixed on 2026-12-27 before its runs. Same load, warm-up and rule for "met" as in the third series.

| Item | Value |
|---|---|
| Why | the starter is one library instead of four (ADR 0095), and with 10 blocks the interval is wider than the goal itself |
| Variants | without; all requests (default) |
| Part | A only: the limits are about ordinary pages |
| Runs | 30 blocks, evaluated once, after the last one |
| Expected width | about +-2.4 points for p95, +-1.6 for CPU (spread of the third series) |
| Data | the visits added by the load are deleted before every block, so that the pages stay equally long over 30 blocks |
| Judged | requirement p95 <= 15%; goals p95 <= 5% and CPU <= 3% |

Change on 2026-12-27: after block 12 the cloud machine restarted, on another processor (2.10 instead of 2.80 GHz). Block
13 had not finished and started again; both variants of a block always ran on the same machine.

## Fifth series
Fixed on 2026-12-27 before its runs, after the result of the fourth. Same method as the fourth series.

| Item | Value |
|---|---|
| Why | the goal for CPU was missed; connections got their own wrapper and settled places are checked every 10 s (ADR 0094) |
| Variants | without; all requests (default) |
| Runs | 30 new blocks, evaluated once, after the last one; blocks of the fourth series are not added |
| Judged | requirement p95 <= 15%; goals p95 <= 5% and CPU <= 3% |

## Steps series
Fixed on 2026-12-27 before its runs. Exploratory: it looks for the cause of the cost, it does not judge NFR1.

| Item | Value |
|---|---|
| Why | the CPU stayed at +4.2% after the collector's own code was halved; a profile shows only about 1.6% in that code and in sending |
| Variants, side by side | without; the same jar a second time (`same`: must show no difference); starter in the jar, switched off (`off`); switched on, `qopt.sample-rate=0` (`idle`); all requests (`ownconn`) |
| Runs | part A, 10 blocks, evaluated once, after the last one |
| Read as | cost of the library in the jar, of filter and interceptor, of collecting |

## Outcomes series
Fixed on 2026-12-29 before its runs. Decides whether `qopt.run-outcomes` ([ADR 0113](../../decisions/0113-outcomes-of-requests-and-runs.md)) is worth its cost.

| Item | Value |
|---|---|
| Variants, side by side, one jar | without the collector (`none`); collector as today (`today`); the same with `qopt.run-outcomes=true` (`outcomes`) |
| HTTP | part A, 10 blocks, warm-up 260 s per JVM, evaluated once, after the last one |
| Background work | part C, 8 blocks: Kafka with its lag, Temporal with wait and attempt, `@Scheduled`, `@Async` |
| Memory | live heap after a full collection and RSS, at the end of a block |
| Kept if | the change from `today` to `outcomes` is at most +1 point (point estimate) in p95 and in CPU per request, at most +5% CPU per run for each kind of background work, at most +5 MB live heap; and `outcomes` against `none` still meets p95 <= 5% |
| Not claimed | with 10 blocks the interval is about +-2 points, so a cost below that cannot be ruled out |

### Background work again, with a control
Added on 2026-12-29 after the 8 blocks of background work and before the runs of this part. The first runs stay in the
results.

| Item | Value |
|---|---|
| Why | `@Async` changed by +8.5% [-1.4; +19.3], over the limit of +5%; but work without a name, which the switch does not touch, changed by +7.2%, so the noise is as large as the limit |
| Variants | `today`, `outcomes`, and `control`: `today` a second time, which must show no difference |
| Runs | 16 blocks; `async`, `scheduled` and `kafka` with four times as many runs of work each; Temporal is left out, its test server takes most of the time |
| Judged | as before: at most +5% CPU per run (point estimate) for each kind; if `control` differs by more than 5% itself, that kind is reported as undecided |

Result: [README](README.md#outcomes-series-what-failed-waited-or-was-tried-again). Since then the switch for listeners is
`qopt.listener-outcomes`; the variant `outcomes` sets both.
