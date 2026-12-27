# Collector overhead: effect of the collector on the application (NFR1, NFR6)

- Research question: how much slower does an application get, and how much more CPU does it use, with the collector?
- Hypothesis (NFR1): at 200 requests/s, every request collected: p95 latency up <= 5%, CPU up <= 3%.
- **Answer (after ADR 0094): NFR1 is not shown to be met.** With every request collected, ordinary pages get about 6% slower
  (p95) and use about 5% more CPU; both intervals contain the limit. Release 0.10.0 had 15% and 18%.
- The application keeps working and no request fails.

| | |
|---|---|
| Method, fixed before the runs | [`PROTOCOL.md`](PROTOCOL.md) |
| Raw data, tables | [`results/`](results/), [`results/summary.md`](results/summary.md) |
| Applications | PetClinic `500158f` (HTTP); [`background-app/`](background-app/) (`@Async`, `@Scheduled`, Kafka, Temporal) |
| Collector | **before**: `0e99362`; **0.10.0**: with the speed-up of PR 407; **now**: with [ADR 0094](../../decisions/0094-cheaper-collection-and-sampling.md) and ADR 0087 |
| Baseline | the same application without the dependency |
| Machine | 4 virtual cores (Xeon 2.80 GHz), 15 GB, shared cloud host; application on 3 cores; JDK 25, PostgreSQL 18.0 |
| Seeds | fixed per block in the scripts |

## Results now (third series)
Change against the application without the collector, 95% interval in brackets, 10 blocks, every request collected.

| Measure | Without | 0.10.0 (first series) | Now | Limit |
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
| Rest of the measured 4.7% | not explained; within the interval | - |

ADR 0095 has made one library of the four since; a fourth series measures it (planned in the protocol).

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
- What is left of the cost on ordinary pages is close to what two starts of the same application differ by (about 5%).

## Limitations
- One HTTP application, whose pages take only a few milliseconds, on a slow shared machine: the percentages are not those of other applications.
- The speed of the machine changes by more than 10% within minutes. Variants therefore ran side by side, but the
  intervals stay wide.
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
python3 analyse.py
```
The variant "after" is the merge commit of PR 407. Date: 2026-12-26.
