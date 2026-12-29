#!/usr/bin/env python3
"""Stand-in for the ingest service: accepts batches and counts them. sink.py <port> [ok|error|hang]

GET /stats returns the totals and resets them. `error` answers 500, `hang` never answers."""
import json
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

mode = sys.argv[2] if len(sys.argv) > 2 else "ok"
lock = threading.Lock()
EMPTY = {"batches": 0, "statements": 0, "requests": 0, "dropped": 0, "bytes": 0, "outcomes": 0, "waits": 0, "queues": 0,
         "endpoints": {}}
totals = json.loads(json.dumps(EMPTY))


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def answer(self, status, body=b""):
        self.send_response(status)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        global totals
        with lock:
            body, totals = json.dumps(totals).encode(), json.loads(json.dumps(EMPTY))
        self.answer(200, body)

    def do_POST(self):
        raw = self.rfile.read(int(self.headers["Content-Length"]))
        if mode == "hang":
            time.sleep(3600)
        if mode == "error":
            return self.answer(500)
        if self.path.endswith("/batches"):
            batch = json.loads(raw)
            with lock:
                totals["batches"] += 1
                totals["bytes"] += len(raw)
                totals["statements"] += len(batch["statements"])
                totals["requests"] += len(batch.get("requests") or [])
                totals["dropped"] += batch["droppedEvents"]
                totals["queues"] += len(batch.get("queues") or [])
                for r in batch.get("requests") or []:
                    totals["outcomes"] += "outcome" in r
                    totals["waits"] += "waitedNanos" in (r.get("outcome") or {})
                    totals["endpoints"][r["endpoint"]] = totals["endpoints"].get(r["endpoint"], 0) + 1
        self.answer(202)

    def log_message(self, *args):
        pass


ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), Handler).serve_forever()
