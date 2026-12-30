#!/usr/bin/env python3
"""analyse.py: checks the runs and writes results/summary.md (method: ../PROTOCOL.md). Standard library only."""
import math
import statistics

from common import RESULTS, rows

# two-sided 95% quantile of Student's t by degrees of freedom
T = {1: 12.706, 2: 4.303, 3: 3.182, 4: 2.776, 5: 2.571, 6: 2.447, 7: 2.365, 8: 2.306, 9: 2.262, 10: 2.228, 11: 2.201,
     12: 2.179, 13: 2.160, 14: 2.145, 15: 2.131, 29: 2.045}
STATEMENTS = {"mix": None, "many-statements": 51}


def paired(data, variant, value, against="none"):
    """Ratio to the baseline of the same block: geometric mean, 95% interval, n; and the mean difference."""
    base = {r["block"]: value(r) for r in data if r["variant"] == against}
    pairs = [(value(r), base[r["block"]]) for r in data if r["variant"] == variant and r["block"] in base]
    logs = [math.log(a / b) for a, b in pairs]
    n = len(logs)
    if n < 2:
        return None
    mean, half = statistics.mean(logs), T[n - 1] * statistics.stdev(logs) / math.sqrt(n)
    return {"ratio": math.exp(mean), "low": math.exp(mean - half), "high": math.exp(mean + half), "n": n,
            "diff": statistics.mean(a - b for a, b in pairs)}


def percent(p):
    return f"{(p['ratio'] - 1) * 100:+.1f}% [{(p['low'] - 1) * 100:+.1f}; {(p['high'] - 1) * 100:+.1f}]"


def verdict(p, limit):
    return "met" if p["high"] <= limit else "not met" if p["low"] > limit else "undecided"


def median(data, variant, value):
    return statistics.median(value(r) for r in data if r["variant"] == variant)


def check(data):
    problems = []
    for r in data:
        for s in STATEMENTS:
            if s not in r:
                continue
            m, name = r[s], f"block {r['block']} {r['variant']} {s}"
            if m["ok"] != m["requests"]:
                problems.append(f"{name}: {m['requests'] - m['ok']} requests failed")
            sink = m["sink"]
            if sink and r["variant"] in ("before", "after", "cheaper", "onejar", "ownconn", "today", "outcomes"):
                if sink["dropped"] or sink["requests"] != m["requests"]:
                    problems.append(f"{name}: {sink['requests']} of {m['requests']} requests arrived, "
                                    f"{sink['dropped']} events dropped")
    return problems


def second_series(out, measures):
    """After ADR 0094: everything collected, and one request in five."""
    http = rows("http-second.jsonl")
    if http:
        out += ["## Second series: after ADR 0094", "", "| Part, measure | Without (median) | All requests | Change |"
                " One in five | Change |", "|---|---|---|---|---|---|"]
        for scenario, part in (("mix", "A"), ("many-statements", "B")):
            for label, key in measures:
                def value(r, scenario=scenario, key=key):
                    return r[scenario][key]
                cells = [f"{median(http, v, value):.2f} | {percent(paired(http, v, value))}" for v in ("cheaper", "sampled")]
                out.append(f"| {part}, {label} | {median(http, 'none', value):.2f} | {' | '.join(cells)} |")
        out.append("")
        for v, name in (("cheaper", "all requests"), ("sampled", "one in five")):
            p95 = paired(http, v, lambda r: r["mix"]["p95Ms"])
            cpu = paired(http, v, lambda r: r["mix"]["cpuMsPerRequest"])
            added = paired(http, v, lambda r: r["many-statements"]["cpuMsPerRequest"])["diff"] * 1000 / 51
            out.append(f"- NFR1, {name}: p95 at most +5%: **{verdict(p95, 1.05)}**; CPU at most +3%: "
                       f"**{verdict(cpu, 1.03)}** (n = {cpu['n']}). Part B: {added:.0f} µs of CPU per statement.")
        out.append("")
    third = rows("http-third.jsonl")
    if third:
        out += ["## Third series: longer warm-up, all requests", "",
                "| Part, measure | Without (median) | With (median) | Change |", "|---|---|---|---|"]
        for scenario, part in (("mix", "A"), ("many-statements", "B")):
            for label, key in measures:
                def figure(r, scenario=scenario, key=key):
                    return r[scenario][key]
                out.append(f"| {part}, {label} | {median(third, 'none', figure):.2f} | {median(third, 'cheaper', figure):.2f}"
                           f" | {percent(paired(third, 'cheaper', figure))} |")
        p95 = paired(third, "cheaper", lambda r: r["mix"]["p95Ms"])
        cpu = paired(third, "cheaper", lambda r: r["mix"]["cpuMsPerRequest"])
        added = paired(third, "cheaper", lambda r: r["many-statements"]["cpuMsPerRequest"])["diff"] * 1000 / 51
        out += ["", f"NFR1: p95 at most +5%: **{verdict(p95, 1.05)}**; CPU at most +3%: **{verdict(cpu, 1.03)}**"
                    f" (n = {cpu['n']}). Part B: {added:.0f} µs of CPU per statement.", ""]
    for file, variant, title in (("http-fourth.jsonl", "onejar", "Fourth series: one library, 30 blocks, all requests"),
                                 ("http-fifth.jsonl", "ownconn", "Fifth series: own wrapper for connections, 30 blocks, all requests")):
        data = rows(file)
        if not data:
            continue
        out += [f"## {title}", "", "| Measure | Without (median) | With (median) | Change |", "|---|---|---|---|"]
        for label, key in measures:
            def value(r, key=key):
                return r["mix"][key]
            out.append(f"| {label} | {median(data, 'none', value):.2f} | {median(data, variant, value):.2f}"
                       f" | {percent(paired(data, variant, value))} |")
        p95 = paired(data, variant, lambda r: r["mix"]["p95Ms"])
        cpu = paired(data, variant, lambda r: r["mix"]["cpuMsPerRequest"])
        out += ["", "| Limit | Verdict |", "|---|---|", f"| NFR1: p95 at most +15% | **{verdict(p95, 1.15)}** |",
                f"| goal: p95 at most +5% | **{verdict(p95, 1.05)}** |",
                f"| goal: CPU at most +3% | **{verdict(cpu, 1.03)}** |", "", f"n = {cpu['n']}", ""]
    steps = rows("http-steps.jsonl")
    if steps:
        out += ["## Steps series: where the cost arises, 10 blocks", "",
                "| Variant | CPU against without | p95 against without |", "|---|---|---|"]
        for variant, name in (("same", "the same jar again"), ("off", "starter in the jar, switched off"),
                              ("idle", "switched on, `qopt.sample-rate=0`"), ("ownconn", "all requests collected")):
            cells = [percent(paired(steps, variant, lambda r, key=key: r["mix"][key])) for key in ("cpuMsPerRequest", "p95Ms")]
            out.append(f"| {name} | {' | '.join(cells)} |")
        out.append("")
    background = rows("background-second.jsonl")
    if background:
        out += ["Background work, everything collected:", "", "| Kind | CPU without, µs | CPU with, µs | CPU added, µs |"
                " Time change |", "|---|---|---|---|---|"]
        for kind in background[0]["kinds"]:
            def cpu_us(r, kind=kind):
                return r["kinds"][kind]["cpuUs"]

            def wall_us(r, kind=kind):
                return r["kinds"][kind]["wallUs"]
            out.append(f"| {kind} | {median(background, 'none', cpu_us):.0f} | {median(background, 'cheaper', cpu_us):.0f} | "
                       f"{paired(background, 'cheaper', cpu_us)['diff']:.0f} | "
                       f"{percent(paired(background, 'cheaper', wall_us))} |")
        out += ["", f"Events dropped: {sum(r['sink']['dropped'] for r in background if r['sink'])}; errors in the"
                f" application log: {sum(r['errorsInLog'] for r in background)}.", ""]


def outcomes_series(out, measures):
    """`qopt.run-outcomes` (ADR 0113) against the collector without it."""
    http, background = rows("http-outcomes.jsonl"), rows("background-outcomes.jsonl")
    if http:
        out += ["## Outcomes series: `qopt.run-outcomes`", "",
                "| Measure | Without the collector | Today | With outcomes | Outcomes against today |"
                " Outcomes against without |", "|---|---|---|---|---|---|"]
        measured = [(label, lambda r, key=key: r["mix"][key]) for label, key in measures]
        measured += [("live heap, MB", lambda r: r["liveHeapMb"]), ("RSS, MB", lambda r: r["rssMb"])]
        for label, value in measured:
            medians = " | ".join(f"{median(http, v, value):.2f}" for v in ("none", "today", "outcomes"))
            out.append(f"| {label} | {medians} | {percent(paired(http, 'outcomes', value, 'today'))} |"
                       f" {percent(paired(http, 'outcomes', value))} |")
        heap = paired(http, "outcomes", lambda r: r["liveHeapMb"], "today")["diff"]
        out += ["", f"n = {paired(http, 'outcomes', measured[0][1])['n']}; live heap added by outcomes: {heap:+.1f} MB.", ""]
    if background:
        out += ["| Background work | CPU without, µs | CPU today, µs | CPU with outcomes, µs | Outcomes against today |",
                "|---|---|---|---|---|"]
        for kind in background[0]["kinds"]:
            def cpu_us(r, kind=kind):
                return r["kinds"][kind]["cpuUs"]
            medians = " | ".join(f"{median(background, v, cpu_us):.0f}" for v in ("none", "today", "outcomes"))
            out.append(f"| {kind} | {medians} | {percent(paired(background, 'outcomes', cpu_us, 'today'))} |")
        out += ["", f"Events dropped: {sum(r['sink']['dropped'] for r in background if r['sink'])}; errors in the"
                f" application log: {sum(r['errorsInLog'] for r in background)}.", ""]
    again = rows("background-control.jsonl")
    if again:
        out += ["Again, with a control (`today` a second time):", "", "| Background work | CPU today, µs |"
                " Outcomes against today | Control against today | Limit +5% |", "|---|---|---|---|---|"]
        for kind in again[0]["kinds"]:
            def cpu(r, kind=kind):
                return r["kinds"][kind]["cpuUs"]
            changed, control = paired(again, "outcomes", cpu, "today"), paired(again, "control", cpu, "today")
            answer = "undecided" if abs(control["ratio"] - 1) > 0.05 else "met" if changed["ratio"] <= 1.05 else "not met"
            out.append(f"| {kind} | {median(again, 'today', cpu):.0f} | {percent(changed)} | {percent(control)} | **{answer}** |")
        out += ["", f"Events dropped: {sum(r['sink']['dropped'] for r in again if r['sink'])}; errors in the"
                f" application log: {sum(r['errorsInLog'] for r in again)}.", ""]


def main():
    out = ["# Results", "", "Generated by `scripts/analyse.py`. Change against the application without the collector,"
           " 95% interval in brackets.", ""]
    http = rows("http.jsonl")
    measures = [("p50 latency, ms", "p50Ms"), ("p95 latency, ms", "p95Ms"), ("p99 latency, ms", "p99Ms"),
                ("CPU per request, ms", "cpuMsPerRequest")]
    for scenario, title in (("mix", "A. Ordinary pages, 200 requests/s"),
                            ("many-statements", "B. A page with 51 statements, 20 requests/s")):
        out += [f"## {title}", "", "| Measure | Without (median) | Before (median) | Change before | After (median) |"
                " Change after |", "|---|---|---|---|---|---|"]
        for label, key in measures:
            def value(r, key=key):
                return r[scenario][key]
            out.append(f"| {label} | {median(http, 'none', value):.2f} | {median(http, 'before', value):.2f} | "
                       f"{percent(paired(http, 'before', value))} | {median(http, 'after', value):.2f} | "
                       f"{percent(paired(http, 'after', value))} |")
        out.append("")
        if scenario == "mix":
            p95 = paired(http, "after", lambda r: r["mix"]["p95Ms"])
            cpu = paired(http, "after", lambda r: r["mix"]["cpuMsPerRequest"])
            out += [f"NFR1, collector after: p95 at most +5%: **{verdict(p95, 1.05)}**; CPU at most +3%: "
                    f"**{verdict(cpu, 1.03)}** (n = {cpu['n']}).", ""]
        else:
            for v in ("before", "after"):
                d = paired(http, v, lambda r: r[scenario]["cpuMsPerRequest"])["diff"]
                out.append(f"- CPU per statement, {v}: {d * 1000 / 51:.0f} µs")
            out.append("")
    out += ["## Other", "", "| Variant | Runs | Start, s | Memory (RSS), MB | Compiler CPU per request, ms |"
            " Sender CPU per request, ms |", "|---|---|---|---|---|---|"]
    for v in ("none", "before", "after"):
        out.append(f"| {v} | {sum(r['variant'] == v for r in http)} | {median(http, v, lambda r: r['startSeconds']):.1f} | "
                   f"{median(http, v, lambda r: r['rssMb']):.0f} | "
                   f"{median(http, v, lambda r: r['mix']['jitCpuMsPerRequest']):.2f} | "
                   f"{median(http, v, lambda r: r['mix']['senderCpuMsPerRequest']):.2f} |")
    out.append("")

    background = rows("background.jsonl")
    if background:
        out += ["## C. Background work: one transaction with 5 statements", "",
                "| Kind | CPU without, µs | CPU before, µs | CPU after, µs | CPU added by after, µs | Time change after |",
                "|---|---|---|---|---|---|"]
        for kind in background[0]["kinds"]:
            def cpu_us(r, kind=kind):
                return r["kinds"][kind]["cpuUs"]

            def wall_us(r, kind=kind):
                return r["kinds"][kind]["wallUs"]
            out.append(f"| {kind} | {median(background, 'none', cpu_us):.0f} | {median(background, 'before', cpu_us):.0f} | "
                       f"{median(background, 'after', cpu_us):.0f} | {paired(background, 'after', cpu_us)['diff']:.0f} | "
                       f"{percent(paired(background, 'after', wall_us))} |")
        out += ["", f"Runs: {sum(r['variant'] == 'none' for r in background)} without, "
                f"{sum(r['variant'] == 'before' for r in background)} before, "
                f"{sum(r['variant'] == 'after' for r in background)} after; events dropped: "
                f"{sum(r['sink']['dropped'] for r in background if r['sink'])}; "
                f"errors in the application log: {sum(r['errorsInLog'] for r in background)}.", ""]

    failures = rows("failures.jsonl")
    if failures:
        out += ["## D. The platform fails (collector after)", "",
                "| Block | Platform | Failed requests | p95 A, ms | p95 B, ms | CPU per request A, ms | Memory, MB |"
                " Errors in the log | Collector warnings |", "|---|---|---|---|---|---|---|---|---|"]
        names = {"none": "no collector", "error": "answers 500", "hang": "never answers"}
        for r in sorted(failures, key=lambda r: (r["block"], list(names).index(r["variant"]))):
            lost = sum(r[s]["requests"] - r[s]["ok"] for s in STATEMENTS)
            out.append(f"| {r['block']} | {names[r['variant']]} | {lost} | {r['mix']['p95Ms']:.1f} | "
                       f"{r['many-statements']['p95Ms']:.1f} | {r['mix']['cpuMsPerRequest']:.2f} | {r['rssMb']} | "
                       f"{r['errorsInLog']} | {r['qoptWarnings']} |")
        out.append("")
    second_series(out, measures)
    outcomes_series(out, measures)
    problems = check(http + rows("http-second.jsonl") + rows("http-third.jsonl") + rows("http-fourth.jsonl")
                     + rows("http-fifth.jsonl") + rows("http-steps.jsonl") + rows("http-outcomes.jsonl"))
    passed = "A and B: every request succeeded, every event arrived, none was dropped"
    out += ["## Checks", "", *(f"- {p}" for p in problems or [passed])]
    (RESULTS / "summary.md").write_text("\n".join(out) + "\n")
    print("\n".join(out))


if __name__ == "__main__":
    main()
