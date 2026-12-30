# Collector overhead: effect of the collector on the application (NFR1, NFR6)

- Research question: how much slower does an application get, and how much more CPU does it use, with the collector?
- Hypothesis (NFR1): at 200 requests/s, every request collected: p95 latency up <= 15%; goals: p95 <= 5%, CPU <= 3%.
- **Answer (fifth series, 2026-12-27):** the requirement and the goal for p95 are met, the goal for CPU is not.
  Until 2026-12-27 the 5% and 3% were the limit of NFR1; the texts about the first three series still call them so.
- The application keeps working and no request fails.

| | |
|---|---|
| Method, fixed before the runs | [`PROTOCOL.md`](PROTOCOL.md) |
| Raw data, tables | [`results/`](results/), [`results/summary.md`](results/summary.md) |
| Applications | PetClinic `500158f` (HTTP); [`background-app/`](background-app/) (`@Async`, `@Scheduled`, Kafka, Temporal) |
| Collector | **before**: `0e99362`; **0.10.0**: with the speed-up of PR 407; **third series**: with [ADR 0094](../../decisions/0094-cheaper-collection-and-sampling.md) and ADR 0087; **fourth**: with [ADR 0095](../../decisions/0095-one-library-per-starter.md); **now**: with PR 423 |
| Baseline | the same application without the dependency |
| Machine | 4 virtual cores (Xeon 2.80 GHz), 15 GB, shared cloud host; application on 3 cores; JDK 25, PostgreSQL 18.0 |
| Seeds | fixed per block in the scripts |

## Results now (fifth series)
With a wrapper for connections that uses no reflection (PR 423). Every request collected, 30 blocks, 95% interval in brackets.

| Ordinary pages | Without | With | Change | Requirement | Goal |
|---|---|---|---|---|---|
| p95 | 9.3 ms | 9.6 ms | **+3.5% [2.3; 4.6]** | 15%: met | 5%: met |
| CPU per request | 3.58 ms | 3.71 ms | **+4.2% [3.4; 5.0]** | - | 3%: not met |

The wrapper halved the collector's own code in the profile, but the measured CPU hardly changed: the intervals of the
two series overlap.

![Slowdown before and after](results/overhead.svg)

## Outcomes series: what failed, waited or was tried again
`qopt.run-outcomes` ([ADR 0113](../../decisions/0113-outcomes-of-requests-and-runs.md)) against the same collector without it, 2026-12-29 and 30.

| Work | CPU | Same collector twice | Limit |
|---|---|---|---|
| Ordinary pages, 10 blocks | -1.5% [-3.6; 0.5]; p95 -1.5% [-3.6; 0.6] | - | +1 point: met |
| `@Async`, 16 blocks | -2.2% [-8.5; 4.5] | +0.1% | +5%: met |
| `@Scheduled`, 16 blocks | -3.7% [-12.1; 5.6] | +3.4% | +5%: met |
| Temporal, 8 blocks | +3.7% [-8.1; 17.0] | not run | +5%: met |
| Kafka with its lag, 16 blocks | **+6.4% [-1.7; 15.2]** | +2.5% | +5%: **not met** |

- Live heap +0.1 MB (limit +5 MB). Against no collector: p95 +2.5% [0.0; 5.0], CPU +3.3% [1.5; 5.3].
- So the outcomes are on by default, those of listeners off (`qopt.listener-outcomes`). RabbitMQ and JMS: not measured.
- In the first 8 blocks `@Async` had +8.5% and Kafka -6.4%, but untouched work changed by +7.2%; hence the second run
  with a control.

## Steps series: where the rest arises
Exploratory, 5 variants side by side, 10 blocks, change against the application without the collector.

| Variant | CPU per request | p95 |
|---|---|---|
| The same application, started a second time | +1.5% [0.2; 2.8] | +1.2% [-0.1; 2.6] |
| Starter in the jar, switched off | +1.5% [0.5; 2.5] | +1.5% [0.1; 2.9] |
| Switched on, `qopt.sample-rate=0` | +1.7% [0.4; 3.0] | +1.0% [-0.9; 3.0] |
| All requests collected | +3.3% [2.0; 4.6] | +2.7% [0.7; 4.6] |

- The library itself, the filter and the interceptor cost no more than starting the same application twice.
- Collecting costs about 1.7% (all requests against switched off, [0.0; 3.5]); the profile shows about 1.6%.
- Two starts of the same application should not differ, but did by 1.5%. By chance or by the method: not known; the
  order of the starts does not explain it. So a difference of one or two points cannot be blamed on the collector.
- The goal of 3% is therefore neither shown to be met nor clearly out of reach. By the rule fixed before the runs it
  counts as not met. Removing more would mean collecting less.

## Fourth series
One library instead of four ([ADR 0095](../../decisions/0095-one-library-per-starter.md)), 30 blocks.

| Ordinary pages | Without | With | Change |
|---|---|---|---|
| p95 | 10.0 ms | 10.4 ms | +2.7% [1.2; 4.2] |
| CPU per request | 4.04 ms | 4.27 ms | +4.5% [3.5; 5.6] |

Where the CPU went (profiles of two pairs of JVMs, a rough split):

| Part | Share of the application's CPU |
|---|---|
| Connections: reflection of datasource-proxy | 0.7% |
| Sending: JSON and HTTP | 0.7% |
| Walking the call stack | 0.3% |
| Rest of the collector's code | 0.5% |
| JIT compiler | 0.2 to 0.7% |
| Not in the collector's code: driver, Hibernate and library lookups run a little slower | the rest |

## Third series
Change against the application without the collector, 95% interval in brackets, 10 blocks, every request collected.

| Measure | Without | 0.10.0 (first series) | Third series | Limit |
|---|---|---|---|---|
| Ordinary pages, p95 | 12.8 ms | +15.2% [8.8; 22.0] | **+5.6% [1.1; 10.2]** | 5%: undecided |
| Ordinary pages, CPU per request | 5.18 ms | +17.6% [14.3; 20.9] | **+4.7% [1.8; 7.7]** | 3%: undecided |
| Page with 51 statements, p95 | 23.2 ms | +38.1% [34.1; 42.2] | +4.7% [-1.9; 11.9] | - |
| CPU per statement, same page | - | +148 µs | +20 µs | - |

Where the CPU goes on ordinary pages (profile with async-profiler, one JVM each, so only a rough split):

| Part | Share of CPU | Depends on `qopt.sample-rate` |
|---|---|---|
| Code of the collector and its JDBC wrappers | 1.9% (0.10.0 with ADR 0087: 11.4%) | yes |
| Four more libraries in the jar | about 1.2% | no |
| Rest of the measured 4.7% | not explained here; see the split above | - |

PetClinic looks for its style sheets in every library of its jar, on every page: 45% of its CPU. One lookup takes 66 µs
with 93 libraries and 68 µs with the 4 of the collector (`scripts/ResourceLookup.java`, median of 6 runs).

## Second series: sampling, background work
An earlier state of ADR 0094, with reflection for prepared statements and half the warm-up.

| Measure | Without | 0.10.0 (first series) | All requests | One in five | Limit |
|---|---|---|---|---|---|
| Ordinary pages, p95 | 23.5 ms | +15.2% [8.8; 22.0] | +7.6% [3.4; 12.0] | +9.7% [2.8; 17.1] | 5%: undecided |
| Ordinary pages, CPU per request | 7.68 ms | +17.6% [14.3; 20.9] | +4.5% [2.8; 6.3] | +4.1% [0.9; 7.4] | 3%: undecided |
| Page with 51 statements, p95 | 30.7 ms | +38.1% [34.1; 42.2] | +14.1% [10.3; 18.0] | +4.9% [1.1; 8.9] | - |
| CPU per statement, same page | - | +148 µs | +45 µs | +13 µs | - |

Background work, one transaction with 5 short statements, everything collected, 8 blocks:

| Kind | CPU added in 0.10.0 | CPU added, second series | Time in 0.10.0 | Time, second series |
|---|---|---|---|---|
| `@Async` | 514 µs | 267 µs | +34.7% [20.8; 50.2] | +29.4% [16.1; 44.3] |
| `@Scheduled` | 666 µs | 109 µs | +37.9% [15.7; 64.3] | +2.7% [-7.1; 13.6] |
| Kafka listener | 621 µs | 98 µs | +53.1% [30.6; 79.3] | +10.0% [-10.0; 34.3] |
| Temporal activity | not measurable | not measurable | -3.7% [-15.2; 9.3] | +5.3% [-3.7; 15.2] |

What sampling costs ([`results/places.md`](results/places.md), 12,000 requests):

| Collected | Statements | Kinds of statement | N+1 found |
|---|---|---|---|
| all requests | 55,882 | 21 | 1 of 1 |
| one in five | 11,440 | 18; not seen: those executed once | 1 of 1 |

No statement was reported at another place than when the stack is walked every time (PetClinic itself runs one more update in some runs).

## Results of the first series

| Measure | Without | Before the speed-up | 0.10.0 | Limit |
|---|---|---|---|---|
| Ordinary pages, p95 | 16.5 ms | +34.7% [14.6; 58.3] | **+15.2% [8.8; 22.0]** | 5%: not met |
| Ordinary pages, CPU per request | 6.27 ms | +30.6% [24.6; 36.9] | **+17.6% [14.3; 20.9]** | 3%: not met |
| Page with 51 statements, p95 | 27.4 ms | +96.1% [85.3; 107.5] | +38.1% [34.1; 42.2] | - |
| CPU per statement, same page | - | +355 µs | +148 µs | - |
| Memory (RSS) | 715 MB | 740 MB | 737 MB | - |
| Start | 9.5 s | 10.2 s | 9.7 s | - |

Background work, one transaction with 5 short statements, after the speed-up:

| Kind | CPU without | CPU added | Time |
|---|---|---|---|
| `@Async` | 285 µs | 514 µs | +34.7% [20.8; 50.2] |
| `@Scheduled` | 442 µs | 666 µs | +37.9% [15.7; 64.3] |
| Kafka listener | 552 µs | 621 µs | +53.1% [30.6; 79.3] |
| Temporal activity | 16.8 ms | not measurable | -3.7% [-15.2; 9.3] |

Platform fails, 2 blocks, each side by side with the application without the collector:

| Platform | Failed requests | Errors in the log | Ordinary pages, p95 | Memory (RSS) |
|---|---|---|---|---|
| answers 500 | 0 | 0 | +25%, +25% | +15 MB, -14 MB |
| never answers | 0 | 0 | +16%, +52% | +63 MB, +67 MB |

The application keeps working (fail-safe part of NFR6) and the collector writes 2 warnings; events are dropped. Whether
a failing platform makes the application slower than a working one cannot be told from 2 blocks.

## Interpretation
- The cost is per statement, request and row, not a share of the work: about 0.02 ms of CPU per statement here (0.15 ms in
  0.10.0). Many short statements feel it most; long statements and Temporal activities hardly.
- The speed-up roughly halved the cost: the SQL text is normalized once, and the code location is found with less work.
- Sampling (`qopt.sample-rate`) helps pages with many statements. On ordinary pages it showed no gain over collecting
  everything: part of the cost does not depend on it (table above), and the JVM was still warming up. In 5 of 10 blocks
  the slowest 1% of requests got clearly slower; the cause is not known, and sampling was not measured again.
- What is left of the cost on ordinary pages is less than what two starts of the same application differ by (about 5%);
  only many blocks show it.

## Limitations
- One HTTP application, whose pages take only a few milliseconds, on a slow shared machine (two of them in the fourth series): the percentages are not those of other applications.
- The speed of the machine changes by more than 10% within minutes. Variants therefore ran side by side, but the
  intervals stay wide.
- The same application started twice differed by 1.5% in CPU and 1.2% in p95 (steps series); the intervals of the other
  series do not contain an error of that kind.
- A stand-in received the batches, not the real platform.
- Part D has only 2 blocks.
- The series ran on different hours of a machine whose speed changes; compare the changes, not the milliseconds.
- Not measured: Spring Boot 3, long runs (hours).

## Reproducibility
```bash
# work tree of 0e99362 as the variant "before"; this checkout is "after"
docs/experiments/collector-overhead/scripts/setup.sh ../before
cd docs/experiments/collector-overhead/scripts
python3 run_http.py 10                   # A, B: about 2 h
python3 run_background.py 8              # C
python3 run_http.py 2 none error hang    # D: about 35 min
# second series: jars of dd58c7f6 (branch of PR 416) as "cheaper", of 71d423ea as "main"; third series: of this checkout
python3 check_places.py                          # places in the code: 5 min
python3 run_http.py 10 none cheaper sampled      # about 2.5 h
python3 run_background.py 8 none cheaper         # about 30 min
python3 run_http.py 10 none cheaper              # third series: about 2.5 h
python3 run_http.py 30 none onejar               # fourth series: about 6 h, jar of PR 419
python3 run_http.py 30 none ownconn              # fifth series: about 6 h, jar of PR 423
python3 run_http.py 10 none same off idle ownconn  # steps series: about 5 h
python3 run_http.py 10 none today outcomes         # outcomes series: about 2.5 h
python3 run_background.py 16 today outcomes control  # the same with a control
python3 analyse.py; python3 chart.py en ../results/overhead.svg
```
The variant "after" is the merge commit of PR 407. Dates: 2026-12-26 and 2026-12-27; outcomes 2026-12-29 and 30.
