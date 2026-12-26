# Collector overhead: effect of the collector on the application (NFR1, NFR6)

- Research question: how much slower does an application get, and how much more CPU does it use, with the collector?
- Hypothesis (NFR1): at 200 requests/s, every request collected: p95 latency up <= 5%, CPU up <= 3%.
- **Answer: NFR1 is not met.** The application keeps working and no request fails, but ordinary pages get about 15% slower and
  use about 18% more CPU.

| | |
|---|---|
| Method, fixed before the runs | [`PROTOCOL.md`](PROTOCOL.md) |
| Raw data, tables | [`results/`](results/), [`results/summary.md`](results/summary.md) |
| Applications | PetClinic `500158f` (HTTP); [`background-app/`](background-app/) (`@Async`, `@Scheduled`, Kafka, Temporal) |
| Collector | **before**: `0e99362`; **after**: with the speed-up of PR 407 (release 0.10.0); default settings |
| Baseline | the same application without the dependency |
| Machine | 4 virtual cores (Xeon 2.80 GHz), 15 GB, shared cloud host; application on 3 cores; JDK 25, PostgreSQL 18.0 |
| Seeds | fixed per block in the scripts |

## Results
Change against the application without the collector, 95% interval in brackets.

| Measure | Without | Before the speed-up | After | Limit |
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
- The cost is per statement, request and row, not a share of the work: about 0.1 to 0.15 ms of CPU per statement here.
  Many short statements feel it most; long statements and Temporal activities hardly.
- The speed-up roughly halved the cost: the SQL text is normalized once, and the code location is found with less work.
- Until requests can be sampled by a property (US1.3), the collector suits test and staging systems better than a
  loaded production system. Background work can already be sampled: `qopt.background-sample-rate`.

## Limitations
- One HTTP application, whose pages take only a few milliseconds, on a slow shared machine: the percentages are not those of other applications.
- The speed of the machine changes by more than 10% within minutes. Variants therefore ran side by side, but the
  intervals stay wide.
- A stand-in received the batches, not the real platform.
- Collector changes after PR 407 (connection use and repeated rows, ADR 0087) are not covered.
- Part D has only 2 blocks.
- Not measured: the effect of sampling, Spring Boot 3, long runs (hours).

## Reproducibility
```bash
# work tree of 0e99362 as the variant "before"; this checkout is "after"
docs/experiments/collector-overhead/scripts/setup.sh ../before
cd docs/experiments/collector-overhead/scripts
python3 run_http.py 10                   # A, B: about 2 h
python3 run_background.py 8              # C
python3 run_http.py 2 none error hang    # D: about 35 min
python3 analyse.py
```
The variant "after" is the merge commit of PR 407. Date: 2026-12-26.
