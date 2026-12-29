"""Shared parts of the overhead scripts: processes on fixed cores, CPU time of a process, the stand-in platform."""
import json
import os
import pathlib
import re
import signal
import subprocess
import time
import urllib.error
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
RESULTS = HERE.parent / "results"
WORK = pathlib.Path(os.environ.get("OVERHEAD_WORK", HERE.parents[3] / "private" / "overhead"))
APP_CORES, LOAD_CORE = "0-2", "3"  # core 3 also runs PostgreSQL and the stand-in platform, see setup.sh
SINK_PORT = 18090
TICK = os.sysconf("SC_CLK_TCK")
CLEAN_ENV = {k: v for k, v in os.environ.items() if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS")}
JAVA = os.path.join(os.environ["JAVA_HOME"], "bin", "java") if "JAVA_HOME" in os.environ else "java"


def spawn(cores, args, log):
    return subprocess.Popen(["taskset", "-c", cores, *map(str, args)], env=CLEAN_ENV, stdout=open(log, "w"),
                            stderr=subprocess.STDOUT)


def stop(process, wait=20):
    if process and process.poll() is None:
        process.send_signal(signal.SIGTERM)
        try:
            process.wait(wait)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()


def http(url):
    with urllib.request.urlopen(url, timeout=5) as r:
        return r.status, r.read()


def wait_http(url, process, seconds=90):
    for _ in range(seconds * 10):
        if process.poll() is not None:
            raise RuntimeError(f"process ended with {process.returncode} before {url} answered")
        try:
            return http(url)
        except urllib.error.HTTPError as e:
            return e.code, b""
        except OSError:
            time.sleep(0.1)
    raise RuntimeError(f"no answer from {url}")


def cpu(pid):
    """CPU seconds of a process so far: all threads, the collector's sender thread, and the JIT compiler threads."""
    def seconds(path):
        fields = open(path).read().rsplit(")", 1)[1].split()
        return (int(fields[11]) + int(fields[12])) / TICK
    sender = compiler = 0.0
    for task in os.listdir(f"/proc/{pid}/task"):
        try:
            name = open(f"/proc/{pid}/task/{task}/comm").read().strip()
            if name == "qopt-sender":
                sender += seconds(f"/proc/{pid}/task/{task}/stat")
            elif "Compiler" in name:
                compiler += seconds(f"/proc/{pid}/task/{task}/stat")
        except OSError:
            pass
    return seconds(f"/proc/{pid}/stat"), sender, compiler


def live_heap(pid):
    """Megabytes in use on the heap after a full collection."""
    jcmd = JAVA[:-len("java")] + "jcmd"
    subprocess.run([jcmd, str(pid), "GC.run"], check=True, capture_output=True, env=CLEAN_ENV)
    time.sleep(1)
    text = subprocess.run([jcmd, str(pid), "GC.heap_info"], check=True, capture_output=True, text=True, env=CLEAN_ENV).stdout
    return round(int(re.search(r"used (\d+)K", text).group(1)) / 1024, 1)


def start_sink(mode="ok", port=SINK_PORT):
    sink = spawn(LOAD_CORE, ["python3", HERE / "sink.py", port, mode], WORK / f"sink-{port}.log")
    wait_http(f"http://127.0.0.1:{port}/stats", sink)
    return sink


def sink_stats(port=SINK_PORT):
    return json.loads(http(f"http://127.0.0.1:{port}/stats")[1])


def append(name, row):
    with open(RESULTS / name, "a") as f:
        f.write(json.dumps(row) + "\n")


def rows(name):
    path = RESULTS / name
    return [json.loads(line) for line in open(path)] if path.exists() else []
