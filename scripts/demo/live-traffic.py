#!/usr/bin/env python3
"""Synthetic statement batches for the live ingest demonstration (docs/realtime/README.md, section 7).

Posts one collector batch (protocol 1) every QOPT_DEMO_INTERVAL_S seconds to the ingest endpoint of a platform, so
that the Live ingest card of one project shows changing figures while nobody runs a monitored application. The
batches have the shape of Spring PetClinic requests. Every duration is a random number drawn here: nothing is
executed and nothing is measured. Not an experiment and not evidence for the thesis. Standard library only.

Environment:
  QOPT_DEMO_URL         base URL of the platform, e.g. https://qopt.example.org (required)
  QOPT_DEMO_KEY         access key of the demonstration project (required; never printed)
  QOPT_DEMO_INTERVAL_S  seconds between batches (default 10)
  QOPT_DEMO_BATCHES     stop after this many batches (default 0 = run until stopped)
"""
import json
import os
import random
import sys
import time
import urllib.error
import urllib.request

URL = os.environ.get("QOPT_DEMO_URL", "").rstrip("/")
KEY = os.environ.get("QOPT_DEMO_KEY", "")
INTERVAL_S = float(os.environ.get("QOPT_DEMO_INTERVAL_S", "10"))
BATCHES = int(os.environ.get("QOPT_DEMO_BATCHES", "0"))
MAX_PAUSE_S = 300.0

OWNER = "org.springframework.samples.petclinic.owner.OwnerController"
INT = {"index": 1, "jdbcType": "INTEGER", "isNull": False, "length": "NOT_APPLICABLE",
       "leadingWildcard": False, "trailingWildcard": False}
PREFIX = {"index": 1, "jdbcType": "VARCHAR", "isNull": False, "length": "UP_TO_8",
          "leadingWildcard": False, "trailingWildcard": True}

# endpoint, weight, statements of one request: (SQL, parameters, median duration in ms, class, method, line)
REQUESTS = [
    ("GET /owners", 3, [
        ("select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone from owners o1_0"
         " where o1_0.last_name like ? escape '\\' offset ? rows fetch first ? rows only", [PREFIX], 6.0,
         OWNER, "processFindForm", 98)]),
    ("GET /owners/{ownerId}", 4, [
        ("select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone from owners o1_0"
         " where o1_0.id=?", [INT], 0.3, OWNER, "showOwner", 165),
        ("select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,p1_0.type_id from pets p1_0 where p1_0.owner_id=?"
         " order by p1_0.name", [INT], 0.5, OWNER, "showOwner", 165)]),
    ("GET /vets.html", 2, [
        ("select v1_0.id,v1_0.first_name,v1_0.last_name from vets v1_0 offset ? rows fetch first ? rows only", [],
         0.9, "org.springframework.samples.petclinic.vet.VetController", "showVetList", 46)]),
    ("POST /owners/{ownerId}/pets/{petId}/visits/new", 1, [
        ("insert into visits (visit_date,description,pet_id) values (?,?,?)", [], 1.6,
         "org.springframework.samples.petclinic.owner.VisitController", "processNewVisitForm", 96)]),
]


def duration_ns(median_ms):
    """Log-normal around the median; about one statement in twenty is several times slower."""
    return int(random.lognormvariate(0.0, 0.6) * median_ms * 1_000_000)


def batch(number):
    now = int(time.time() * 1000)
    statements = []
    chosen = random.choices(REQUESTS, weights=[r[1] for r in REQUESTS], k=random.randint(2, 4))
    for k, (endpoint, _, queries) in enumerate(chosen):
        for sql, params, median_ms, class_name, method, line in queries:
            statements.append(dict(
                requestId=f"demo-{number}-{k}", endpoint=endpoint, startedAtEpochMillis=now + k,
                durationNanos=duration_ns(median_ms), sql=sql, params=params,
                location={"className": class_name, "methodName": method, "lineNumber": line},
                batchSize=1, success=True))
    return dict(protocolVersion=1, appName="live-demo", collectorVersion="0.1.0", sentAtEpochMillis=now,
                droppedEvents=0, statements=statements)


def post(body):
    request = urllib.request.Request(f"{URL}/api/v1/ingest/batches", data=json.dumps(body).encode(), method="POST",
                                     headers={"Content-Type": "application/json", "Authorization": f"Bearer {KEY}"})
    with urllib.request.urlopen(request, timeout=30) as response:
        return response.status


def main():
    if not URL or not KEY:
        sys.exit("set QOPT_DEMO_URL and QOPT_DEMO_KEY")
    print(f"synthetic batches to {URL} every {INTERVAL_S:g} s", flush=True)
    number, pause, failed = 0, INTERVAL_S, False
    while BATCHES == 0 or number < BATCHES:
        number += 1
        try:
            status = post(batch(number))
            problem = None if status == 202 else f"HTTP {status}"
        except urllib.error.HTTPError as e:
            problem = f"HTTP {e.code}"
        except (urllib.error.URLError, OSError) as e:
            problem = type(e).__name__
        if problem:
            # the platform restarts during a deployment: wait longer, up to MAX_PAUSE_S, and say it once
            if not failed:
                print(f"batch {number} refused: {problem}; retrying with a growing pause", flush=True)
            failed, pause = True, min(pause * 2, MAX_PAUSE_S)
        else:
            if failed or number == 1:
                print(f"batch {number} accepted", flush=True)
            failed, pause = False, INTERVAL_S
        time.sleep(pause)


if __name__ == "__main__":
    main()
