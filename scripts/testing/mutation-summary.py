#!/usr/bin/env python3
"""Mutation score per module from the PIT XML reports (qopt-*/target/pit-reports/mutations.xml) as a Markdown table.
Score = killed / all mutations (PIT counts TIMED_OUT and MEMORY_ERROR as killed); test strength = killed / mutations
with coverage. Modules without a report are not listed."""
import glob
import os
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
KILLED = {"KILLED", "TIMED_OUT", "MEMORY_ERROR"}


def main():
    rows = ["| Module | Mutations | Killed | Survived | No coverage | Mutation score | Test strength |",
            "|---|---|---|---|---|---|---|"]
    for path in sorted(glob.glob(os.path.join(ROOT, "qopt-*", "target", "pit-reports", "mutations.xml"))):
        module = os.path.relpath(path, ROOT).split(os.sep)[0]
        statuses = [m.get("status") for m in ET.parse(path).getroot().iter("mutation")]
        total = len(statuses)
        killed = sum(s in KILLED for s in statuses)
        survived = statuses.count("SURVIVED")
        no_cov = statuses.count("NO_COVERAGE")
        covered = total - no_cov
        rows.append(f"| {module} | {total} | {killed} | {survived} | {no_cov} | "
                    f"{100 * killed / total if total else 0:.1f}% | {100 * killed / covered if covered else 0:.1f}% |")
    if len(rows) == 2:
        rows.append("| no PIT report found | | | | | | |")
    print("\n".join(rows))
    return 0


if __name__ == "__main__":
    sys.exit(main())
