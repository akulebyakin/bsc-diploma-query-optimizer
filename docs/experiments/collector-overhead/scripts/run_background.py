#!/usr/bin/env python3
"""run_background.py <blocks> [variant ...]: overhead on background work (../background-app). Appends to
results/background.jsonl, with named variants (none, cheaper) to results/background-second.jsonl, or (none, today,
outcomes; ADR 0113) to results/background-outcomes.jsonl; (today, outcomes, control)
leaves out temporal, runs four times as much work and appends to results/background-control.jsonl.

A block runs the variants none and after once, every second block also before, in random order, each in a new JVM;
finished runs are skipped. One run of work is one
transaction with five short statements. Kinds: async, scheduled, kafka, temporal, unnamed (a plain thread pool, whose
work the collector has to name from the call stack). async runs twice, the first time only to warm the JVM up."""
import random
import re
import sys
import time

from common import (APP_CORES, JAVA, LOAD_CORE, SINK_PORT, WORK, append, rows, sink_stats, spawn, start_sink, stop)

NAMED = sys.argv[2:]
CONTROL = "control" in NAMED
OUT = "background-control.jsonl" if CONTROL else "background-outcomes.jsonl" if "outcomes" in NAMED else "background-second.jsonl" if NAMED else "background.jsonl"


def run(variant, block):
    jar = WORK / "jars" / f"background-{'outcomes' if variant in ('today', 'control') else variant}.jar"
    sink = start_sink()
    server = spawn(LOAD_CORE, [JAVA, "-Xmx512m", "-Dloader.main=bench.TemporalServer", "-cp", jar,
                               "org.springframework.boot.loader.launch.PropertiesLauncher", "57233"], WORK / "temporal.log")
    args = [JAVA, "-Xms512m", "-Xmx512m", "-jar", jar, "--bench.kinds=async,async,scheduled,kafka,temporal,unnamed"]
    if CONTROL:
        args[-1] = "--bench.kinds=async,async,scheduled,kafka"
        args.append("--bench.runs=12000")
    if variant != "none":
        args += ["--qopt.enabled=true", "--qopt.token=overhead", f"--qopt.collector-url=http://127.0.0.1:{SINK_PORT}"]
    if variant == "outcomes":
        args += ["--qopt.run-outcomes=true", "--qopt.listener-outcomes=true"]
    elif variant != "none":
        args.append("--qopt.run-outcomes=false")  # on by default since the outcomes series
    log = WORK / "background.log"
    time.sleep(4)
    app = spawn(APP_CORES, args, log)
    try:
        app.wait(400)
        text = log.read_text()
        kinds = {k: {"wallUs": float(w), "cpuUs": float(c)} for k, w, c in
                 re.findall(r"RESULT (\S+) (\S+) (\S+)", text)}
        if app.returncode or not kinds:
            raise RuntimeError(f"application ended with {app.returncode}, see {log}")
        row = {"block": block, "variant": variant, "at": int(time.time()), "kinds": kinds,
               "errorsInLog": len(re.findall(r" ERROR ", text)), "sink": sink_stats() if variant != "none" else None}
    finally:
        stop(app)
        stop(server, 3)
        stop(sink, 2)
    append(OUT, row)
    print(row, flush=True)


if __name__ == "__main__":
    for block in range(1, int(sys.argv[1]) + 1):
        order = NAMED[:] or ["none", "after"] + ["before"] * (block % 2)
        random.Random(block).shuffle(order)
        for variant in order:
            if not any(r["block"] == block and r["variant"] == variant for r in rows(OUT)):
                run(variant, block)
