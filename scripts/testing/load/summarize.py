#!/usr/bin/env python3
"""Markdown tables from the k6 summaries of one run of run.sh (step B17, docs/testing/load/README.md).

Usage: summarize.py <results folder> [<results folder> ...]

For every <phase>-summary.json (k6 --summary-export) one table: per endpoint the number of requests, median, p90,
p95, p99 and max of http_req_duration and the error rate (http_req_failed); then all endpoints together with the
request rate over the whole phase. With several folders (e.g. virtual threads on and off) the tables are printed one
after the other with the folder name.
"""
import json
import re
import sys
from pathlib import Path

PHASES = ["reads", "ingest", "stress-reads", "stress-ingest"]


def ms(value):
    return f"{value:.2f}"


def table(summary):
    metrics = summary["metrics"]
    rows = []
    endpoints = sorted({m.group(1) for k in metrics for m in [re.match(r"http_req_duration\{endpoint:(\w+)\}", k)] if m})
    for name in endpoints + [None]:
        key = f"{{endpoint:{name}}}" if name else ""
        trend = metrics.get(f"http_req_duration{key}")
        failed = metrics.get(f"http_req_failed{key}")
        if not trend or not failed:
            continue
        total = failed.get("passes", 0) + failed.get("fails", 0)
        label = name or "all"
        if name is None:
            reqs = metrics["http_reqs"]
            label = f"all ({reqs['rate']:.1f} req/s)"
            # the token requests of the API phases are in "all"; they are listed separately in the k6 output
        rows.append(f"| {label} | {total} | {ms(trend['med'])} | {ms(trend['p(90)'])} | {ms(trend['p(95)'])} | "
                    f"{ms(trend['p(99)'])} | {ms(trend['max'])} | {failed['value'] * 100:.2f}% |")
    head = ["| Endpoint | Requests | Median (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Error rate |",
            "|---|---|---|---|---|---|---|---|"]
    return "\n".join(head + rows)


def main(folders):
    for folder in map(Path, folders):
        if len(folders) > 1:
            print(f"## {folder.name}\n")
        for phase in PHASES:
            path = folder / f"{phase}-summary.json"
            if path.exists():
                print(f"### {phase}\n")
                print(table(json.loads(path.read_text())))
                print()


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
