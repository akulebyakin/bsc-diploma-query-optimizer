#!/usr/bin/env python3
"""run_http.py <blocks> [variant ...]: HTTP overhead on PetClinic. Appends one line per variant and block to
results/http.jsonl; with named variants to results/failures.jsonl (error, hang) or results/http-second.jsonl;
"none cheaper" alone is the third series: twice the warm-up, results/http-third.jsonl; "none onejar" the fourth and
"none ownconn" the fifth: part A only, results/http-fourth.jsonl, http-fifth.jsonl; "none same off
idle ownconn" shows where the cost arises, results/http-steps.jsonl; "none today outcomes" is the outcomes series
(ADR 0113), results/http-outcomes.jsonl.

A block starts a new JVM of every variant, warms all of them up, and then sends the load to one of them at a time, in
short windows of changing order, so that a slower or faster minute of the machine meets every variant. Finished blocks
are skipped. Variants: none = application without the dependency, before / after = with the collector before and after
the speed-up, error / hang = the collector (after) while the platform answers 500 / does not answer, cheaper = with
the changes of ADR 0094, sampled = the same with one request in five collected. Without named variants every block has
none and after, and every third one also before."""
import json
import random
import re
import subprocess
import sys
import time

from common import (APP_CORES, JAVA, LOAD_CORE, WORK, append, cpu, live_heap, rows, sink_stats, spawn, start_sink, stop,
                    wait_http)

VARIANTS = ["none", "before", "after", "error", "hang", "cheaper", "sampled", "main", "onejar", "ownconn", "same", "off", "idle", "today", "outcomes"]
WITHOUT_PLATFORM = ("none", "same", "off", "hang")  # nothing arrives
WARM_UP = [("mix", 130), ("many-statements", 10)]  # seconds per variant of the block, as fast as it answers
SCENARIOS = [("mix", 200, 8, 10), ("many-statements", 20, 6, 10)]  # name, requests/s, windows per variant, seconds
MIN_WARM_UP_REQUESTS = 20_000
THIRD = sys.argv[2:] == ["none", "cheaper"]
FOURTH = sys.argv[2:] == ["none", "onejar"]
FIFTH = sys.argv[2:] == ["none", "ownconn"]
STEPS = sys.argv[2:] == ["none", "same", "off", "idle", "ownconn"]
OUTCOMES = sys.argv[2:] == ["none", "today", "outcomes"]
if THIRD or FOURTH or FIFTH or STEPS or OUTCOMES:
    WARM_UP[0] = ("mix", 260)
if FOURTH or FIFTH or STEPS or OUTCOMES:
    del WARM_UP[1], SCENARIOS[1]


def port(variant):
    return 19960 + VARIANTS.index(variant)


def sink_port(variant):
    return 18090 + VARIANTS.index(variant)


def targets(variants):
    """The same 12,000 requests for every variant: 50% owner page, 30% search, 10% vets, 10% new visit."""
    pairs = subprocess.run(["docker", "exec", "oh-pg", "psql", "-U", "eval", "-d", "petclinic", "-Atc",
                            "select p.owner_id, p.id, left(o.last_name, 3) from pets p join owners o on o.id = p.owner_id"
                            " where p.id % 97 = 0 order by p.id"], capture_output=True, text=True, check=True).stdout
    pairs = [line.split("|") for line in pairs.split()]
    (WORK / "visit.txt").write_text("date=2030-01-01&description=overhead")
    for variant in variants:
        base, rnd, mix = f"http://127.0.0.1:{port(variant)}", random.Random(42), []
        for _ in range(12_000):
            owner, pet, prefix = rnd.choice(pairs)
            kind = rnd.random()
            if kind < 0.5:
                mix.append(f"GET {base}/owners/{owner}\n")
            elif kind < 0.8:
                mix.append(f"GET {base}/owners?lastName={prefix}\n")
            elif kind < 0.9:
                mix.append(f"GET {base}/vets.html\n")
            else:
                mix.append(f"POST {base}/owners/{owner}/pets/{pet}/visits/new\n"
                           f"Content-Type: application/x-www-form-urlencoded\n@{WORK}/visit.txt\n")
        (WORK / f"mix-{variant}.txt").write_text("\n".join(mix))
        (WORK / f"many-statements-{variant}.txt").write_text(f"GET {base}/reports/recent-visits\n")


def attack(variant, scenario, seconds, output, *load):
    return subprocess.Popen(["taskset", "-c", LOAD_CORE, "vegeta", "attack",
                             f"-targets={WORK}/{scenario}-{variant}.txt", f"-duration={seconds}s", "-redirects=-1",
                             f"-output={output}", *load])


def finish(process):
    if process.wait():
        raise RuntimeError("vegeta failed")


def report(files):
    return json.loads(subprocess.run(["vegeta", "report", "-type=json", *files], capture_output=True,
                                     check=True).stdout)


def start(variant):
    jar = {"none": "none", "before": "before", "main": "main", "cheaper": "cheaper", "sampled": "cheaper", "onejar": "onejar", "ownconn": "ownconn",
           "same": "none", "off": "ownconn", "idle": "ownconn",
           "today": "outcomes", "outcomes": "outcomes"}.get(variant, "after")
    jar = WORK / "jars" / f"petclinic-{jar}.jar"
    args = [JAVA, "-Xms512m", "-Xmx512m", "-jar", jar, "--spring.profiles.active=postgres",
            "--spring.sql.init.mode=never", f"--server.port={port(variant)}",
            "--spring.datasource.url=jdbc:postgresql://127.0.0.1:55451/petclinic",
            "--spring.datasource.username=eval", "--spring.datasource.password=eval"]
    if variant not in ("none", "same", "off"):
        args += ["--qopt.enabled=true", "--qopt.token=overhead",
                 f"--qopt.collector-url=http://127.0.0.1:{sink_port(variant)}",
                 f"--qopt.run-outcomes={str(variant == 'outcomes').lower()}"]
    if variant == "sampled":
        args.append("--qopt.sample-rate=0.2")
    if variant == "idle":
        args.append("--qopt.sample-rate=0")
    log = WORK / f"petclinic-{variant}.log"
    app = spawn(APP_CORES, args, log)
    wait_http(f"http://127.0.0.1:{port(variant)}/vets.html", app)
    while not (started := re.search(r"Started PetClinicApplication in ([\d.]+)", log.read_text())):
        time.sleep(0.1)  # the server answers a moment before the line is written
    return app, float(started.group(1))


def measure(apps, scenario, rate, windows, seconds, rnd):
    """Sends the load window by window; returns the figures of every variant."""
    time.sleep(6)  # one flush interval: events of the load before are sent
    for v in apps:
        if v not in WITHOUT_PLATFORM:
            sink_stats(sink_port(v))
    before = {v: cpu(app.pid) for v, app in apps.items()}
    files = {v: [] for v in apps}
    for w in range(windows):
        order = list(apps)
        rnd.shuffle(order)
        for v in order:
            files[v].append(WORK / f"window-{v}-{w}.bin")
            finish(attack(v, scenario, seconds, files[v][-1], f"-rate={rate}", "-workers=20", "-max-workers=400"))
    time.sleep(6)
    figures = {}
    for v, app in apps.items():
        total, sender, jit = (a - b for a, b in zip(cpu(app.pid), before[v]))
        r = report(files[v])
        n = r["requests"]
        figures[v] = {
            "requests": n, "ok": sum(c for s, c in r["status_codes"].items() if s[0] in "23"),
            **{k: r["latencies"][name] / 1e6 for k, name in
               {"meanMs": "mean", "p50Ms": "50th", "p95Ms": "95th", "p99Ms": "99th"}.items()},
            "cpuMsPerRequest": total * 1000 / n, "senderCpuMsPerRequest": sender * 1000 / n,
            "jitCpuMsPerRequest": jit * 1000 / n,
            "sink": sink_stats(sink_port(v)) if v not in WITHOUT_PLATFORM else None}
    return figures


def run(block, variants, out):
    rnd = random.Random(block)
    rnd.shuffle(variants)
    sinks, apps, result = [], {}, {}
    try:
        for v in variants:
            if v not in ("none", "same", "off"):
                sinks.append(start_sink(v if v in ("error", "hang") else "ok", sink_port(v)))
            result[v] = {"block": block, "variant": v, "at": int(time.time())}
            apps[v], result[v]["startSeconds"] = start(v)
        for scenario, seconds in WARM_UP:
            warm = {v: attack(v, scenario, seconds * len(apps), WORK / f"warm-{v}.bin", "-rate=0", "-max-workers=3") for v in apps}
            for process in warm.values():
                finish(process)
            if scenario == "mix":
                for v in apps:
                    result[v]["warmUpRequests"] = report([WORK / f"warm-{v}.bin"])["requests"]
                    if result[v]["warmUpRequests"] < MIN_WARM_UP_REQUESTS:
                        raise RuntimeError(f"{v} is not warm: {result[v]['warmUpRequests']} requests")
        for scenario, rate, windows, seconds in SCENARIOS:
            for v, figures in measure(apps, scenario, rate, windows, seconds, rnd).items():
                result[v][scenario] = figures
        for v, app in apps.items():
            text = (WORK / f"petclinic-{v}.log").read_text()
            result[v]["rssMb"] = int(re.search(r"VmRSS:\s+(\d+)", open(f"/proc/{app.pid}/status").read()).group(1)) // 1024
            result[v]["liveHeapMb"] = live_heap(app.pid)
            result[v]["errorsInLog"] = len(re.findall(r" ERROR ", text))
            result[v]["qoptWarnings"] = len(re.findall(r" WARN .*qopt", text))
    finally:
        for app in apps.values():
            stop(app)
        for sink in sinks:
            stop(sink, 2)
    for row in result.values():
        append(out, row)
        print({k: ({a: round(b, 2) for a, b in v.items() if isinstance(b, float)} if isinstance(v, dict) else v)
               for k, v in row.items()}, flush=True)


if __name__ == "__main__":
    named = sys.argv[2:]
    out = "failures.jsonl" if {"error", "hang"} & set(named) else "http-third.jsonl" if THIRD else "http-fourth.jsonl" if FOURTH else "http-fifth.jsonl" if FIFTH else "http-steps.jsonl" if STEPS else "http-outcomes.jsonl" if OUTCOMES else "http-second.jsonl" if named else "http.jsonl"
    targets(VARIANTS)
    for block in range(1, int(sys.argv[1]) + 1):
        chosen = named or ["none", "after"] + ["before"] * (block % 3 == 1)
        if not any(r["block"] == block and r["variant"] in chosen for r in rows(out)):
            if FOURTH or FIFTH or STEPS or OUTCOMES:  # the visits that the load has added would make the pages longer from block to block
                subprocess.run(["docker", "exec", "oh-pg", "psql", "-U", "eval", "-d", "petclinic", "-qc",
                                "delete from visits where description = 'overhead'", "-c", "vacuum analyze visits"], check=True)
            run(block, chosen[:], out)
