#!/usr/bin/env python3
"""Counts of the Java test reports (Surefire: *Test, Failsafe: *IT) per module as a Markdown table, for the CI job
summary and docs/testing. Reads target/surefire-reports and target/failsafe-reports; prints failing tests by name."""
import glob
import os
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def count(pattern):
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    failed = []
    for path in glob.glob(pattern):
        suite = ET.parse(path).getroot()
        for key in totals:
            totals[key] += int(suite.get(key, 0))
        for case in suite.iter("testcase"):
            if case.find("failure") is not None or case.find("error") is not None:
                failed.append(f"{case.get('classname')}.{case.get('name')}")
    return totals, failed


def main():
    rows = ["| Module | Unit tests (*Test) | Integration tests (*IT) | Failed | Skipped |", "|---|---|---|---|---|"]
    all_failed = []
    grand = [0, 0, 0, 0]
    for module in sorted(d for d in os.listdir(ROOT) if d.startswith("qopt-") and os.path.isdir(os.path.join(ROOT, d))):
        unit, f1 = count(os.path.join(ROOT, module, "target", "surefire-reports", "TEST-*.xml"))
        it, f2 = count(os.path.join(ROOT, module, "target", "failsafe-reports", "TEST-*.xml"))
        if unit["tests"] + it["tests"] == 0:
            continue
        bad = unit["failures"] + unit["errors"] + it["failures"] + it["errors"]
        skipped = unit["skipped"] + it["skipped"]
        grand = [grand[0] + unit["tests"], grand[1] + it["tests"], grand[2] + bad, grand[3] + skipped]
        rows.append(f"| {module} | {unit['tests']} | {it['tests']} | {bad} | {skipped} |")
        all_failed += f1 + f2
    rows.append(f"| **Total** | **{grand[0]}** | **{grand[1]}** | **{grand[2]}** | **{grand[3]}** |")
    print("\n".join(rows))
    if all_failed:
        print("\nFailed tests:\n" + "\n".join(f"- `{name}`" for name in all_failed))
    return 0


if __name__ == "__main__":
    sys.exit(main())
