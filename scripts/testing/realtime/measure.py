#!/usr/bin/env python3
"""Delay from an accepted ingest batch to the live telemetry event (docs/realtime/README.md, section "Latency").

Opens CLIENTS Server-Sent Events streams of one project (operation streamLiveIngest), waits for the first snapshot
on each, then POSTs SAMPLES real collector batches to the ingest endpoint, one every INTERVAL_MS. For each batch it
records, per stream, the time from the moment the ingest service answered 202 (the batch is committed) to the
moment the stream delivered the `batch` event whose lastBatchId is that batch. Clocks: one monotonic clock of this
process; the server clocks are not used. Standard library only.

With RATE > 0 the batches are sent at that constant rate for DURATION_S instead, whether or not the events of the
earlier ones have arrived (load). A stream that is closed is opened again, as the page does; a batch counts as
delivered with the first event that includes it (lastBatchId is not older).

Environment (set by measure.sh): BASE_URL, API_TOKEN (bearer of the client qopt-scripts), PROJECT_ID, PROJECT_KEY
(ingest key; never printed), SAMPLES, CLIENTS, INTERVAL_MS, EVENT_TIMEOUT_S, RATE, DURATION_S, REQUESTS_PER_BATCH,
OUT_DIR.
"""
import concurrent.futures
import http.client
import json
import os
import statistics
import sys
import threading
import time
import urllib.parse
import urllib.request

BASE_URL = os.environ["BASE_URL"].rstrip("/")
TOKEN = os.environ["API_TOKEN"]
PROJECT_ID = int(os.environ["PROJECT_ID"])
PROJECT_KEY = os.environ["PROJECT_KEY"]
SAMPLES = int(os.environ.get("SAMPLES", "50"))
CLIENTS = int(os.environ.get("CLIENTS", "5"))
INTERVAL_MS = int(os.environ.get("INTERVAL_MS", "1000"))
EVENT_TIMEOUT_S = float(os.environ.get("EVENT_TIMEOUT_S", "10"))
RATE = float(os.environ.get("RATE", "0"))
DURATION_S = float(os.environ.get("DURATION_S", "60"))
REQUESTS_PER_BATCH = int(os.environ.get("REQUESTS_PER_BATCH", "1"))
OUT_DIR = os.environ["OUT_DIR"]

VISITS_SQL = ("select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=?"
              " order by v1_0.visit_date")
OWNER_SQL = ("select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone from owners o1_0"
             " where o1_0.id=?")
SHOW_OWNER = {"className": "org.springframework.samples.petclinic.owner.OwnerController",
              "methodName": "showOwner", "lineNumber": 165}
INT_1 = {"index": 1, "jdbcType": "INTEGER", "isNull": False, "length": "NOT_APPLICABLE",
         "leadingWildcard": False, "trailingWildcard": False}


def batch(i):
    """REQUESTS_PER_BATCH owner pages of the PetClinic shape, each the owner and 6 visits queries (7 statements)."""
    now = int(time.time() * 1000)
    statements = [s for n in range(REQUESTS_PER_BATCH) for s in page(f"realtime-{os.getpid()}-{i}-{n}", now)]
    return dict(protocolVersion=1, appName="petclinic", collectorVersion="0.1.0", sentAtEpochMillis=now,
                droppedEvents=0, statements=statements)


def page(request, now):
    statements = [dict(requestId=request, endpoint="GET /owners/{ownerId}", startedAtEpochMillis=now,
                       durationNanos=300000, sql=OWNER_SQL, params=[INT_1], location=SHOW_OWNER, batchSize=1,
                       success=True)]
    statements += [dict(requestId=request, endpoint="GET /owners/{ownerId}", startedAtEpochMillis=now + k,
                        durationNanos=80000, sql=VISITS_SQL, params=[INT_1], location=SHOW_OWNER, batchSize=1,
                        success=True) for k in range(1, 7)]
    return statements


class Stream(threading.Thread):
    """One SSE client; records the arrival time of each `batch` event by lastBatchId."""

    def __init__(self, index):
        super().__init__(daemon=True, name=f"sse-{index}")
        self.index = index
        self.arrivals = {}
        self.ready = threading.Event()
        self.error = None
        self.reconnects = 0
        self.failures = 0
        self.lock = threading.Lock()

    def run(self):
        self.read()
        while RATE > 0:  # only under load: a lost stream is opened again after 1 s, 2 s, 4 s ... as the page does
            time.sleep(min(30, 2 ** self.failures))
            self.failures += 1
            self.reconnects += 1
            self.read()

    def read(self):
        url = urllib.parse.urlsplit(BASE_URL)
        conn_type = http.client.HTTPSConnection if url.scheme == "https" else http.client.HTTPConnection
        conn = conn_type(url.hostname, url.port, timeout=5)  # the first snapshot comes at once
        try:
            conn.request("GET", f"{url.path}/api/v1/projects/{PROJECT_ID}/live/stream",
                         headers={"Accept": "text/event-stream", "Authorization": f"Bearer {TOKEN}"})
            response = conn.getresponse()
            if response.status != 200:
                raise RuntimeError(f"stream answered {response.status}")
            conn.sock.settimeout(35)  # two missing snapshots: the stream is dead
            name, data = None, []
            while True:
                raw = response.readline()
                if not raw:
                    raise RuntimeError("stream closed")
                line = raw.decode("utf-8").rstrip("\r\n")
                if line == "":
                    if name == "batch" and data:
                        arrived = time.monotonic()
                        body = json.loads("\n".join(data))
                        with self.lock:
                            self.arrivals.setdefault(body.get("lastBatchId"), arrived)
                    elif name == "snapshot":
                        self.failures = 0
                        self.ready.set()
                    name, data = None, []
                elif line.startswith("event:"):
                    name = line[6:].strip()
                elif line.startswith("data:"):
                    data.append(line[5:].lstrip())
        except Exception as e:  # noqa: BLE001 - reported in the results
            self.error = f"{type(e).__name__}: {e}"
            self.ready.set()

    def arrival(self, batch_id):
        with self.lock:
            return self.arrivals.get(batch_id)

    def first_event_with(self, batch_ids):
        """Arrival of the first event that includes each of the batches; None for one that no event included."""
        with self.lock:
            events = sorted((arrived, batch) for batch, arrived in self.arrivals.items() if batch is not None)
        found, newest, k = {}, 0, 0
        for batch_id in sorted(batch_ids):
            while newest < batch_id and k < len(events):
                newest = max(newest, events[k][1])
                k += 1
            found[batch_id] = events[k - 1][0] if k and newest >= batch_id else None
        return found


def post(i):
    body = json.dumps(batch(i)).encode()
    request = urllib.request.Request(f"{BASE_URL}/api/v1/ingest/batches", data=body, method="POST",
                                     headers={"Content-Type": "application/json",
                                              "Authorization": f"Bearer {PROJECT_KEY}"})
    sent = time.monotonic()
    with urllib.request.urlopen(request, timeout=30) as response:
        accepted = time.monotonic()
        if response.status != 202:
            raise RuntimeError(f"ingest answered {response.status}")
        return json.loads(response.read())["batchId"], sent, accepted


def quantile(values, q):
    """Nearest-rank quantile."""
    ordered = sorted(values)
    rank = max(1, -(-len(ordered) * q // 1))
    return ordered[int(rank) - 1]


def describe(values):
    if not values:
        return {"n": 0}
    return {"n": len(values), "median_ms": round(statistics.median(values), 1),
            "p95_ms": round(quantile(values, 0.95), 1), "min_ms": round(min(values), 1),
            "max_ms": round(max(values), 1)}


def main():
    streams = [Stream(i) for i in range(CLIENTS)]
    for s in streams:
        s.start()
    for s in streams:
        if not s.ready.wait(30) or s.error:
            sys.exit(f"stream {s.index} did not open: {s.error or 'no snapshot within 30 s'}")
    rows, load = send_at_rate(streams) if RATE > 0 else (send_one_by_one(streams), None)
    report(streams, rows, load)


def send_at_rate(streams):
    """RATE batches per second for DURATION_S; the clock, not the answers, decides when the next one is sent."""
    start, due = time.monotonic(), []
    with concurrent.futures.ThreadPoolExecutor(64) as pool:
        for i in range(int(RATE * DURATION_S)):
            time.sleep(max(0.0, start + i / RATE - time.monotonic()))
            due.append(pool.submit(post, i))
    sent, refused = [], 0
    for future in due:
        try:
            sent.append(future.result())
        except (OSError, RuntimeError):
            refused += 1
    time.sleep(EVENT_TIMEOUT_S)
    rows = []
    for s in streams:
        arrivals = s.first_event_with([b for b, _, _ in sent])
        for i, (batch_id, posted, accepted) in enumerate(sent):
            arrived = arrivals[batch_id]
            # the event may overtake the answer of the ingest service: then the delay is 0
            rows.append({"sample": i, "batch_id": batch_id, "client": s.index,
                         "post_ms": round((accepted - posted) * 1000, 1), "accept_to_event_ms":
                             None if arrived is None else round(max(0.0, arrived - accepted) * 1000, 1)})
    return rows, {"rate_per_s": RATE, "duration_s": DURATION_S, "statements_per_batch": 7 * REQUESTS_PER_BATCH,
                  "batches_accepted": len(sent), "batches_refused": refused,
                  "events_per_stream": round(statistics.mean(len(s.arrivals) for s in streams)),
                  "streams_opened_again": sum(s.reconnects for s in streams)}


def send_one_by_one(streams):
    rows = []
    for i in range(SAMPLES):
        batch_id, sent, accepted = post(i)
        deadline = accepted + EVENT_TIMEOUT_S
        pending = set(range(CLIENTS))
        while pending and time.monotonic() < deadline:
            for s in streams:
                if s.index in pending and s.arrival(batch_id) is not None:
                    pending.discard(s.index)
            time.sleep(0.002)
        for s in streams:
            arrived = s.arrival(batch_id)
            rows.append({"sample": i, "batch_id": batch_id, "client": s.index,
                         "post_ms": round((accepted - sent) * 1000, 1),
                         "accept_to_event_ms": None if arrived is None else round((arrived - accepted) * 1000, 1)})
        time.sleep(max(0.0, INTERVAL_MS / 1000 - (time.monotonic() - accepted)))
    return rows


def report(streams, rows, load):
    delays = [r["accept_to_event_ms"] for r in rows if r["accept_to_event_ms"] is not None]
    first_client = [r["accept_to_event_ms"] for r in rows if r["client"] == 0 and r["accept_to_event_ms"] is not None]
    posts = [r["post_ms"] for r in rows if r["client"] == 0]
    how = load or {"samples": SAMPLES, "interval_ms": INTERVAL_MS}
    summary = {**how, "clients": CLIENTS,
               "events_expected": len(rows), "events_missing": len(rows) - len(delays),
               "stream_errors": [s.error for s in streams if s.error],
               "accept_to_event_all_clients": describe(delays),
               "accept_to_event_client_0": describe(first_client),
               "ingest_post_round_trip": describe(posts)}
    with open(os.path.join(OUT_DIR, "samples.csv"), "w", encoding="utf-8") as f:
        f.write("sample,batch_id,client,post_ms,accept_to_event_ms\n")
        for r in rows:
            f.write(f"{r['sample']},{r['batch_id']},{r['client']},{r['post_ms']},"
                    f"{'' if r['accept_to_event_ms'] is None else r['accept_to_event_ms']}\n")
    with open(os.path.join(OUT_DIR, "summary.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2)
        f.write("\n")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
