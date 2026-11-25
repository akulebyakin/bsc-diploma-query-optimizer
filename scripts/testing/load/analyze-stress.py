#!/usr/bin/env python3
"""Break point of a stress phase (step B17, docs/testing/load/README.md) from the k6 time series (--out csv).

Usage: analyze-stress.py <phase-series.csv.gz> <step seconds>

Splits the run into windows of one load step each (the profile adds virtual users every <step seconds>), and prints a
Markdown table per window: virtual users, requests, requests per second, error rate, median, p95 and max of
http_req_duration (token requests excluded). The guard breaks in the first window whose error rate is >= 1 % or whose
p95 is >= 1000 ms (the guards of lib.js); k6's own thresholds are cumulative over the whole run and therefore abort
later. Only the measured values are printed; nothing is extrapolated.
"""
import csv
import gzip
import math
import sys
from collections import defaultdict

GUARD_ERROR_RATE = 0.01
GUARD_P95_MS = 1000.0


def percentile(values, p):
    if not values:
        return float("nan")
    ordered = sorted(values)
    k = max(0, math.ceil(p / 100.0 * len(ordered)) - 1)
    return ordered[k]


def tags(row):
    extra = row.get("extra_tags") or ""
    return dict(part.split("=", 1) for part in extra.split("&") if "=" in part)


def main(path, step):
    durations = defaultdict(list)
    failed = defaultdict(lambda: [0, 0])
    vus = defaultdict(int)
    rows = []
    start = None
    with gzip.open(path, "rt", newline="") as handle:
        for row in csv.DictReader(handle):
            ts = float(row["timestamp"])
            if ts > 1e11:  # milliseconds
                ts /= 1000.0
            start = ts if start is None else min(start, ts)
            metric = row["metric_name"]
            if metric in ("http_req_duration", "http_req_failed", "vus"):
                rows.append((metric, ts, float(row["metric_value"]), tags(row).get("endpoint", "")))
    for metric, ts, value, endpoint in rows:
        window = int((ts - start) // step)
        if metric == "vus":
            vus[window] = max(vus[window], int(value))
        elif endpoint == "token":
            continue
        elif metric == "http_req_duration":
            durations[window].append(value)
        else:
            failed[window][0] += int(value)
            failed[window][1] += 1

    print(f"| Window (s) | VUs | Requests | Requests/s | Error rate | Median (ms) | p95 (ms) | Max (ms) |")
    print("|---|---|---|---|---|---|---|---|")
    broken = None
    for window in sorted(set(durations) | set(failed)):
        d = durations[window]
        errors, total = failed[window]
        rate = errors / total if total else 0.0
        p95 = percentile(d, 95)
        mark = ""
        if broken is None and total and (rate >= GUARD_ERROR_RATE or p95 >= GUARD_P95_MS):
            broken = (window, vus[window], rate, p95)
            mark = " **guard broken**"
        print(f"| {window * step}-{(window + 1) * step} | {vus[window]} | {total} | {total / step:.1f} | "
              f"{rate * 100:.2f}% | {percentile(d, 50):.1f} | {p95:.1f} | {max(d) if d else float('nan'):.1f} |{mark}")
    print()
    if broken is None:
        print("Guard not broken in any window (error rate < 1 % and p95 < 1000 ms throughout).")
    else:
        window, users, rate, p95 = broken
        print(f"Guard first broken in window {window * step}-{(window + 1) * step} s at {users} virtual users: "
              f"error rate {rate * 100:.2f}%, p95 {p95:.1f} ms.")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], int(sys.argv[2]))
