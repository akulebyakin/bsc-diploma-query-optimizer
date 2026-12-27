#!/usr/bin/env python3
"""Opens pages of the monitored PetClinic, so that it has something to do (docs/realtime/README.md, section 7).

Chance decides which page is opened and when. No time is made up here: PetClinic executes every request on its
database, and the collector inside it measures them. Standard library only.

Environment:
  PETCLINIC_URL  base URL of the application (required)
  PAUSE_S        mean pause between two pages in seconds (default 3)
"""
import os
import random
import re
import string
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

URL = os.environ.get("PETCLINIC_URL", "").rstrip("/")
PAUSE_S = float(os.environ.get("PAUSE_S", "3"))
OWNERS = 100_010  # bench/petclinic/scale-data.sql


def open_page(path, form=None):
    data = None if form is None else urllib.parse.urlencode(form).encode()
    with urllib.request.urlopen(URL + path, data=data, timeout=30) as response:
        return response.read().decode()


def search():
    """By the first two or three letters of the last name; one search in ten lists all owners."""
    letters = 0 if random.random() < 0.1 else random.choice((2, 3))
    name = "".join(random.choices(string.ascii_lowercase, k=letters)).capitalize()
    return open_page("/owners?" + urllib.parse.urlencode({"page": 1, "lastName": name}))


def owner():
    return open_page(f"/owners/{random.randint(1, OWNERS)}")


def vets():
    return open_page(f"/vets.html?page={random.randint(1, 2)}")


def visit():
    """Opens an owner, then books a visit for one of the pets."""
    links = re.findall(r'href="(?:/owners/)?(\d+)/pets/(\d+)/visits/new"', owner())
    if links:
        owner_id, pet_id = random.choice(links)
        path = f"/owners/{owner_id}/pets/{pet_id}/visits/new"
        open_page(path)
        open_page(path, {"date": time.strftime("%Y-%m-%d"), "description": "check-up"})


def main():
    if not URL:
        sys.exit("set PETCLINIC_URL")
    print(f"opening pages of {URL}, one every {PAUSE_S:g} s on average", flush=True)
    failures = 0
    while True:
        try:
            random.choices((search, owner, vets, visit), weights=(4, 4, 2, 1))[0]()
            failures = 0
        except (urllib.error.URLError, OSError) as e:
            failures += 1
            if failures == 1:
                print(f"page not opened: {e}", flush=True)
        # like independent visitors; after failures the pause grows to 5 minutes
        time.sleep(min(300.0, random.expovariate(1 / PAUSE_S) + 5 * failures))


if __name__ == "__main__":
    main()
