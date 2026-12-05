#!/usr/bin/env python3
"""Checks the manual test case catalogue in docs/testing/qa/03-test-cases/ and writes its index.

Every case is a level-2 heading `## TC-<AREA>-<NN> <title>` in a file `TC-<AREA>.md`, followed by a two-column field
table, **Preconditions:**, **Steps:** (a numbered list) and **Expected result:**. The check fails (exit 1) when
- a field is missing or has a value outside its set (priority, smoke, type, technique, last result);
- an id is repeated, does not match its file, or a requirement or risk id is unknown;
- a path in "Automated by" does not exist in the repository;
- a case with "Last result" NOT EXECUTED gives no reason, or a FAIL or BLOCKED case names no defect;
- the catalogue is outside the agreed size: 45-60 cases, 6-10 smoke, at least 10 negative and 8 boundary cases.

Usage: python3 scripts/testing/check-test-cases.py [--write-index] [--dir DIR] [--json FILE]
`--write-index` writes index.md next to the cases; `--json` writes the parsed cases for qa-metrics.py.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_DIR = ROOT / 'docs/testing/qa/03-test-cases'

FIELDS = ['Priority', 'Smoke', 'Type', 'Technique', 'Requirements', 'Risks', 'Expected result from', 'Automated by',
          'Cycle 0', 'Last result', 'Evidence']
PRIORITIES = {'P1', 'P2', 'P3', 'P4'}
SMOKE = {'yes', 'no'}
TYPES = {'positive', 'negative', 'boundary'}
TECHNIQUES = {'EP', 'BVA', 'decision table', 'state transition', 'use case', 'error guessing'}
RESULTS = {'PASS', 'FAIL', 'BLOCKED', 'NOT EXECUTED'}
REQUIREMENT = re.compile(r'^(US[1-7]\.[1-5]|NFR[1-7]|SC[1-3]|E[1-7])$')
RISK = re.compile(r'^R(0[1-9]|1[0-5])$')
DEFECT = re.compile(r'\b(DEF-\d{2}|E2E-[1-7])\b')
HEADING = re.compile(r'^## TC-([A-Z]+)-(\d{2}) (.+)$')
ROW = re.compile(r'^\| ([^|]+?) \| (.*) \|$')
LIMITS = {'cases': (45, 60), 'smoke': (6, 10), 'negative': (10, None), 'boundary': (8, None)}


def parse_file(path: Path) -> list[dict]:
    """Cases of one TC-<AREA>.md file, in file order, with their fields and section presence."""
    cases: list[dict] = []
    current: dict | None = None
    for line in path.read_text(encoding='utf-8').splitlines():
        heading = HEADING.match(line)
        if heading:
            current = {'id': f'TC-{heading.group(1)}-{heading.group(2)}', 'area': heading.group(1),
                       'title': heading.group(3).strip(), 'file': path.name, 'fields': {}, 'sections': set(),
                       'steps': 0}
            cases.append(current)
            continue
        if current is None:
            continue
        row = ROW.match(line)
        if row and row.group(1) not in ('Field', '---'):
            current['fields'][row.group(1).strip()] = row.group(2).strip()
        for section in ('Preconditions', 'Steps', 'Expected result'):
            if line.startswith(f'**{section}:**'):
                current['sections'].add(section)
                if section != 'Steps' and not line[len(section) + 5:].strip():
                    current['sections'].discard(section)
        if re.match(r'^\d+\. \S', line) and 'Steps' in current['sections']:
            current['steps'] += 1
    return cases


def parse_catalogue(directory: Path) -> list[dict]:
    cases: list[dict] = []
    for path in sorted(directory.glob('TC-*.md')):
        cases.extend(parse_file(path))
    return cases


def automated_paths(value: str) -> list[str]:
    """Backticked tokens of an "Automated by" value that look like repository paths."""
    return [token for token in re.findall(r'`([^`]+)`', value) if '/' in token or token.endswith(('.py', '.sh'))]


def check(cases: list[dict], root: Path = ROOT) -> list[str]:
    errors: list[str] = []
    seen: set[str] = set()
    for case in cases:
        cid, f = case['id'], case['fields']
        if cid in seen:
            errors.append(f'{cid}: id used twice')
        seen.add(cid)
        if case['file'] != f'TC-{case["area"]}.md':
            errors.append(f'{cid}: in {case["file"]}, expected TC-{case["area"]}.md')
        for name in FIELDS:
            if not f.get(name):
                errors.append(f'{cid}: field "{name}" missing or empty')
        for section in ('Preconditions', 'Steps', 'Expected result'):
            if section not in case['sections']:
                errors.append(f'{cid}: section "{section}" missing or empty')
        if case['steps'] == 0:
            errors.append(f'{cid}: no numbered step')
        for name, allowed in (('Priority', PRIORITIES), ('Smoke', SMOKE), ('Type', TYPES), ('Technique', TECHNIQUES),
                              ('Last result', RESULTS)):
            if f.get(name) and f[name] not in allowed:
                errors.append(f'{cid}: {name} "{f[name]}" not one of {sorted(allowed)}')
        for req in filter(None, (r.strip() for r in f.get('Requirements', '').split(','))):
            if not REQUIREMENT.match(req):
                errors.append(f'{cid}: unknown requirement "{req}"')
        for risk in filter(None, (r.strip() for r in f.get('Risks', '').split(','))):
            if not RISK.match(risk):
                errors.append(f'{cid}: unknown risk "{risk}"')
        auto = f.get('Automated by', '')
        if auto and auto != 'manual':
            paths = automated_paths(auto)
            if not paths:
                errors.append(f'{cid}: "Automated by" names no path (write "manual" for none)')
            for p in paths:
                if not (root / p).exists():
                    errors.append(f'{cid}: automated test {p} does not exist')
        result, evidence = f.get('Last result'), f.get('Evidence', '')
        if result == 'NOT EXECUTED' and (not evidence or evidence.lower() in {'-', 'pending'}):
            errors.append(f'{cid}: NOT EXECUTED needs a reason in "Evidence"')
        if result in {'FAIL', 'BLOCKED'} and not DEFECT.search(evidence):
            errors.append(f'{cid}: {result} needs a defect id (DEF-nn or E2E-n) in "Evidence"')
    counts = summary(cases)
    for key, (low, high) in LIMITS.items():
        value = counts[key]
        if value < low or (high is not None and value > high):
            errors.append(f'catalogue: {key} = {value}, expected {low}..{high if high else "any"}')
    return errors


def summary(cases: list[dict]) -> dict:
    def count(field: str, value: str) -> int:
        return sum(1 for c in cases if c['fields'].get(field) == value)
    return {
        'cases': len(cases),
        'smoke': count('Smoke', 'yes'),
        'negative': count('Type', 'negative'),
        'boundary': count('Type', 'boundary'),
        'positive': count('Type', 'positive'),
        'automated': sum(1 for c in cases if c['fields'].get('Automated by', 'manual') != 'manual'),
        'by_priority': {p: count('Priority', p) for p in sorted(PRIORITIES)},
        'by_result': {r: count('Last result', r) for r in sorted(RESULTS)},
    }


def index(cases: list[dict]) -> str:
    s = summary(cases)
    lines = [
        '# Test case catalogue (index)', '',
        'Generated by `python3 scripts/testing/check-test-cases.py --write-index`; do not edit by hand. The cases are in',
        'the `TC-<AREA>.md` files of this folder.', '',
        '## Fields', '',
        '| Field | Meaning |', '|---|---|',
        '| Priority | P1-P4 from the risk score of the feature ([01-test-plan.md](../01-test-plan.md) section 6) |',
        '| Smoke | yes: part of the smoke set that is run first on every new build |',
        '| Type | positive, negative (invalid input or forbidden action) or boundary (value at or next to a limit) |',
        '| Technique | EP, BVA, decision table, state transition, use case, error guessing ([04-test-design.md](../04-test-design.md)) |',
        '| Requirements, Risks | ids of `docs/requirements/` and of the risk table |',
        '| Expected result from | the document the expected result is taken from (OpenAPI, UX catalogue, ADR) |',
        '| Automated by | the test that runs the case; "manual" if none |',
        '| Cycle 0 | result in the PetClinic run of 2026-11-27, only where its report shows it; "-" otherwise |',
        '| Last result | PASS, FAIL, BLOCKED or NOT EXECUTED in cycle 2; "Evidence" says where it comes from |', '',
        '## Totals', '',
        f'{s["cases"]} cases: {s["smoke"]} smoke, {s["positive"]} positive, {s["negative"]} negative, '
        f'{s["boundary"]} boundary; {s["automated"]} with an automated test.', '',
        '| Priority | Cases |', '|---|---|',
        *[f'| {p} | {n} |' for p, n in s['by_priority'].items()], '',
        '| Last result | Cases |', '|---|---|',
        *[f'| {r} | {n} |' for r, n in s['by_result'].items()], '',
        '## Cases', '',
        '| Id | Title | Priority | Smoke | Type | Technique | Requirements | Automated | Cycle 0 | Last result |',
        '|---|---|---|---|---|---|---|---|---|---|',
    ]
    for c in cases:
        f = c['fields']
        anchor = c['id'].lower() + '-' + re.sub(r'[^a-z0-9 _-]', '', c['title'].lower()).replace(' ', '-')
        c0 = f.get('Cycle 0', '-').split(' ')[0]
        lines.append(f'| [{c["id"]}]({c["file"]}#{anchor}) | {c["title"]} | {f.get("Priority")} | {f.get("Smoke")} | '
                     f'{f.get("Type")} | {f.get("Technique")} | {f.get("Requirements")} | '
                     f'{"yes" if f.get("Automated by", "manual") != "manual" else "no"} | {c0} | {f.get("Last result")} |')
    return '\n'.join(lines) + '\n'


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--dir', type=Path, default=DEFAULT_DIR)
    parser.add_argument('--write-index', action='store_true')
    parser.add_argument('--json', type=Path)
    args = parser.parse_args(argv)
    cases = parse_catalogue(args.dir)
    errors = check(cases)
    if args.write_index:
        (args.dir / 'index.md').write_text(index(cases), encoding='utf-8')
    if args.json:
        args.json.write_text(json.dumps([{**c, 'sections': sorted(c['sections'])} for c in cases], indent=1),
                             encoding='utf-8')
    for e in errors:
        print(e, file=sys.stderr)
    s = summary(cases)
    print(f'{s["cases"]} cases, {s["smoke"]} smoke, {s["negative"]} negative, {s["boundary"]} boundary; '
          f'{len(errors)} problems')
    return 1 if errors else 0


if __name__ == '__main__':
    sys.exit(main())
