#!/usr/bin/env python3
"""Coverage summary of the whole repository from the real reports (docs/testing/README.md).

Reads the JaCoCo CSV reports of the Java modules (target/site/jacoco/jacoco.csv, written by ./mvnw verify) and the
Vitest V8 summary of the SPA (qopt-web/coverage/coverage-summary.json, written by npm run test:coverage) and prints a
Markdown table. With --badges DIR it also writes coverage-java.svg and coverage-web.svg. Missing reports are listed
as "no report", never invented. Python 3 standard library only.
"""
import csv
import glob
import json
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def jacoco(path):
    lines = [0, 0]
    branches = [0, 0]
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            lines[0] += int(row["LINE_COVERED"])
            lines[1] += int(row["LINE_COVERED"]) + int(row["LINE_MISSED"])
            branches[0] += int(row["BRANCH_COVERED"])
            branches[1] += int(row["BRANCH_COVERED"]) + int(row["BRANCH_MISSED"])
    return lines, branches


def pct(pair):
    return 100.0 * pair[0] / pair[1] if pair[1] else 0.0


def badge(label, value, path):
    color = "#2e7d32" if value >= 80 else "#9e6a03" if value >= 70 else "#c62828"
    text = f"{value:.1f}%"
    lw, vw = 6 * len(label) + 12, 6 * len(text) + 12
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" width="{lw + vw}" height="20" role="img" '
           f'aria-label="{label}: {text}"><title>{label}: {text}</title>'
           f'<rect width="{lw}" height="20" fill="#555"/><rect x="{lw}" width="{vw}" height="20" fill="{color}"/>'
           f'<g fill="#fff" font-family="Verdana,DejaVu Sans,sans-serif" font-size="11" text-anchor="middle">'
           f'<text x="{lw / 2}" y="14">{label}</text><text x="{lw + vw / 2}" y="14">{text}</text></g></svg>\n')
    with open(path, "w") as f:
        f.write(svg)


def main(argv):
    badges = argv[argv.index("--badges") + 1] if "--badges" in argv else None
    out = ["| Part | Lines | Branches |", "|---|---|---|"]
    total_lines = [0, 0]
    for csv_path in sorted(glob.glob(os.path.join(ROOT, "qopt-*", "target", "site", "jacoco", "jacoco.csv"))):
        module = os.path.relpath(csv_path, ROOT).split(os.sep)[0]
        lines, branches = jacoco(csv_path)
        total_lines = [total_lines[0] + lines[0], total_lines[1] + lines[1]]
        out.append(f"| {module} | {pct(lines):.1f}% ({lines[0]}/{lines[1]}) | "
                   f"{pct(branches):.1f}% ({branches[0]}/{branches[1]}) |")
    aggregate = os.path.join(ROOT, "qopt-coverage", "target", "site", "jacoco-aggregate", "jacoco.csv")
    java = None
    if os.path.exists(aggregate):
        lines, branches = jacoco(aggregate)
        java = pct(lines)
        out.append(f"| **Java, all modules** | **{java:.1f}%** ({lines[0]}/{lines[1]}) | "
                   f"{pct(branches):.1f}% ({branches[0]}/{branches[1]}) |")
    elif total_lines[1]:
        java = pct(total_lines)
        out.append(f"| **Java, modules above** | **{java:.1f}%** ({total_lines[0]}/{total_lines[1]}) | |")
    else:
        out.append("| Java | no report | |")
    web_path = os.path.join(ROOT, "qopt-web", "coverage", "coverage-summary.json")
    web = None
    if os.path.exists(web_path):
        with open(web_path) as f:
            total = json.load(f)["total"]
        web = total["lines"]["pct"]
        out.append(f"| **qopt-web (SPA)** | **{web:.2f}%** ({total['lines']['covered']}/{total['lines']['total']}) | "
                   f"{total['branches']['pct']:.2f}% ({total['branches']['covered']}/{total['branches']['total']}) |")
    else:
        out.append("| qopt-web (SPA) | no report | |")
    print("\n".join(out))
    if badges:
        os.makedirs(badges, exist_ok=True)
        if java is not None:
            badge("coverage java", java, os.path.join(badges, "coverage-java.svg"))
        if web is not None:
            badge("coverage web", web, os.path.join(badges, "coverage-web.svg"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
