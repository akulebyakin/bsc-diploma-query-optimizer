#!/usr/bin/env python3
"""Test-process metrics of the testing criterion (docs/testing/qa/07-metrics.md). Standard library only.

Subcommands
  collect  reads the reports of one test cycle and writes docs/testing/qa/metrics/cycle-<N>.json
           (Surefire/Failsafe XML per module of the root pom.xml, the JaCoCo aggregate CSV, Vitest's
           coverage-summary.json and test counts, the Playwright JSON report, the Newman summary, PIT mutations.xml,
           the system test result and the wall-clock time of each suite)
  ci       reads the last N runs of the workflow `ci` on `main` with `gh` and writes metrics/ci-runs.json
  report   reads metrics/cycle-*.json, metrics/ci-runs.json, the defect log, the test case catalogue, the
           traceability matrix and the k6 summaries; writes metrics/summary.json, metrics/*.svg and
           metrics/dashboard.md

Every figure in the outputs is computed from these files; nothing is typed in. Formulas: 07-metrics.md section 2.
"""
from __future__ import annotations

import argparse
import csv
import datetime as dt
import html
import importlib.util
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
QA = ROOT / 'docs/testing/qa'
METRICS = QA / 'metrics'


# ------------------------------------------------------------------------------------------------------- inputs
def reactor_modules(root: Path = ROOT) -> list[str]:
    """Modules of the root pom.xml; reports of other folders (e.g. a removed module's target) are ignored."""
    text = (root / 'pom.xml').read_text(encoding='utf-8')
    return re.findall(r'<module>([^<]+)</module>', text)


def junit_reports(directory: Path) -> dict:
    """Totals of the TEST-*.xml files of one Surefire or Failsafe report folder."""
    totals = {'tests': 0, 'failures': 0, 'errors': 0, 'skipped': 0, 'time': 0.0, 'classes': 0, 'failed': []}
    for path in sorted(directory.glob('TEST-*.xml')):
        suite = ET.parse(path).getroot()
        totals['classes'] += 1
        for key in ('tests', 'failures', 'errors', 'skipped'):
            totals[key] += int(suite.get(key, 0))
        totals['time'] += float(suite.get('time', 0) or 0)
        for case in suite.iter('testcase'):
            if case.find('failure') is not None or case.find('error') is not None:
                totals['failed'].append(f"{case.get('classname')}.{case.get('name')}")
    totals['time'] = round(totals['time'], 1)
    return totals


def java_results(root: Path, modules: list[str]) -> dict:
    """Per module: unit (surefire) and integration (failsafe) totals. `root` holds <module>/target/<kind>-reports or
    <module>/<kind> (a saved copy)."""
    result = {}
    for module in modules:
        entry = {}
        for kind, level in (('surefire', 'unit'), ('failsafe', 'integration')):
            for candidate in (root / module / 'target' / f'{kind}-reports', root / module / kind):
                if candidate.is_dir():
                    entry[level] = junit_reports(candidate)
                    break
        if entry:
            result[module] = entry
    return result


def jacoco(csv_path: Path) -> dict:
    """Line and branch coverage per module (group) of the JaCoCo aggregate CSV, and the total."""
    per: dict[str, list[int]] = {}
    with csv_path.open(encoding='utf-8') as f:
        for row in csv.DictReader(f):
            v = per.setdefault(row['GROUP'], [0, 0, 0, 0])
            v[0] += int(row['LINE_COVERED']); v[1] += int(row['LINE_MISSED'])
            v[2] += int(row['BRANCH_COVERED']); v[3] += int(row['BRANCH_MISSED'])
    out = {m: {'lines': ratio(v[0], v[0] + v[1]), 'linesCovered': v[0], 'linesTotal': v[0] + v[1],
               'branches': ratio(v[2], v[2] + v[3])} for m, v in sorted(per.items())}
    total = [sum(v[i] for v in per.values()) for i in range(4)]
    out['total'] = {'lines': ratio(total[0], total[0] + total[1]), 'linesCovered': total[0],
                    'linesTotal': total[0] + total[1], 'branches': ratio(total[2], total[2] + total[3])}
    return out


def playwright(path: Path) -> dict:
    stats = json.loads(path.read_text(encoding='utf-8'))['stats']
    return {'passed': stats.get('expected', 0), 'failed': stats.get('unexpected', 0), 'flaky': stats.get('flaky', 0),
            'skipped': stats.get('skipped', 0), 'seconds': round(stats.get('duration', 0) / 1000, 1)}


def pit(path: Path) -> dict:
    root = ET.parse(path).getroot()
    statuses = [m.get('status') for m in root.iter('mutation')]
    killed = sum(1 for s in statuses if s in ('KILLED', 'TIMED_OUT', 'MEMORY_ERROR', 'RUN_ERROR'))
    no_cov = sum(1 for s in statuses if s == 'NO_COVERAGE')
    covered = len(statuses) - no_cov
    return {'mutations': len(statuses), 'killed': killed, 'noCoverage': no_cov,
            'score': ratio(killed, len(statuses)), 'strength': ratio(killed, covered)}


def ratio(a: float, b: float) -> float | None:
    return round(a / b, 4) if b else None


def counts(text: str) -> dict:
    """'files=43,tests=500,passed=500,failed=0' -> dict of ints."""
    return {k: int(v) for k, v in (p.split('=') for p in text.split(',') if p)}


def collect(args) -> dict:
    modules = [m for m in reactor_modules() if m not in ('qopt-coverage',)]
    cycle = {'cycle': args.cycle, 'label': args.label, 'commit': args.commit, 'date': args.date,
             'durationsSeconds': counts(args.durations) if args.durations else {}}
    if args.java_root:
        cycle['java'] = java_results(Path(args.java_root), modules)
    if args.jacoco:
        cycle['jacoco'] = jacoco(Path(args.jacoco))
    if args.web_coverage:
        total = json.loads(Path(args.web_coverage).read_text(encoding='utf-8'))['total']
        cycle['webCoverage'] = {'lines': round(total['lines']['pct'] / 100, 4),
                                'branches': round(total['branches']['pct'] / 100, 4),
                                'linesCovered': total['lines']['covered'], 'linesTotal': total['lines']['total']}
    if args.vitest:
        cycle['vitest'] = counts(args.vitest)
    if args.playwright:
        cycle['playwright'] = playwright(Path(args.playwright))
    if args.system:
        cycle['system'] = counts(args.system)
    if args.newman:
        n = json.loads(Path(args.newman).read_text(encoding='utf-8'))
        cycle['newman'] = {'requests': n['requests'].get('total'), 'requestsFailed': n['requests'].get('failed'),
                           'distinctRequests': n.get('distinctRequests'),
                           'assertions': n['assertions'].get('total'), 'assertionsFailed': n['assertions'].get('failed'),
                           'seconds': round((n.get('durationMs') or 0) / 1000, 1)}
    if args.pit:
        cycle['pit'] = {Path(p).parts[-4] if len(Path(p).parts) >= 4 else p: pit(Path(p)) for p in args.pit}
    if args.manual:
        cycle['manual'] = counts(args.manual)
    if args.extra:
        cycle.update(json.loads(args.extra))
    METRICS.mkdir(parents=True, exist_ok=True)
    out = METRICS / f'cycle-{args.cycle}.json'
    out.write_text(json.dumps(cycle, indent=1) + '\n', encoding='utf-8')
    print(f'wrote {out.relative_to(ROOT)}')
    return cycle


# ---------------------------------------------------------------------------------------------------------- ci
CLASSES = ('success', 'code', 'test', 'mixed', 'infra', 'unclassified', 'cancelled')
INFRA_JOBS = {'dependency-scan (Dependency-Check, licences, npm audit)', 'image-scan (Trivy)'}


def ci(args) -> list[dict]:
    """Last runs of `ci` on main with each job's conclusion. A failed run is 'infra' when only infrastructure jobs
    failed or the failed step is the Sonar server start (07-metrics.md, section 2)."""
    runs = json.loads(subprocess.check_output(
        ['gh', 'run', 'list', '--workflow', 'ci', '--branch', 'main', '-L', str(args.limit), '--json',
         'databaseId,conclusion,status,createdAt,updatedAt,event,headSha'], text=True))
    out = []
    for r in runs:
        if r['status'] != 'completed':
            continue
        jobs = json.loads(subprocess.check_output(
            ['gh', 'run', 'view', str(r['databaseId']), '--json', 'jobs'], text=True))['jobs']
        failed = sorted(j['name'] for j in jobs if j['conclusion'] in ('failure', 'timed_out'))
        started = [j['startedAt'] for j in jobs if j.get('startedAt')]
        ended = [j['completedAt'] for j in jobs if j.get('completedAt')]
        minutes = None
        if started and ended:
            minutes = round((parse_time(max(ended)) - parse_time(min(started))).total_seconds() / 60, 1)
        out.append({'id': r['databaseId'], 'createdAt': r['createdAt'], 'event': r['event'],
                    'sha': r['headSha'][:7], 'conclusion': r['conclusion'], 'failedJobs': failed,
                    'minutes': minutes})
    METRICS.mkdir(parents=True, exist_ok=True)
    (METRICS / 'ci-runs.json').write_text(json.dumps(out, indent=1) + '\n', encoding='utf-8')
    print(f'wrote {len(out)} runs')
    return out


def parse_time(s: str) -> dt.datetime:
    return dt.datetime.fromisoformat(s.replace('Z', '+00:00'))


def classify_run(run: dict, causes: dict) -> str:
    """success, cancelled, or the hand classification of metrics/ci-causes.json (infra, code, test, mixed,
    unclassified); a red run without an entry is infra when only infrastructure jobs failed, else unclassified."""
    if run['conclusion'] in ('success', 'cancelled'):
        return run['conclusion']
    if str(run['id']) in causes:
        return causes[str(run['id'])]['class']
    if run['failedJobs'] and set(run['failedJobs']) <= INFRA_JOBS:
        return 'infra'
    return 'unclassified'


# ------------------------------------------------------------------------------------------------- documents
def table_rows(path: Path, first_header: str) -> list[dict]:
    """Rows of the first Markdown table in `path` whose header starts with `first_header`."""
    rows, header = [], None
    for line in path.read_text(encoding='utf-8').splitlines():
        if not line.startswith('|'):
            if header is not None and rows:
                break
            continue
        cells = [c.strip() for c in line.strip().strip('|').split('|')]
        if header is None:
            if cells and cells[0] == first_header:
                header = cells
            continue
        if set(''.join(cells)) <= set('-: '):
            continue
        rows.append(dict(zip(header, cells)))
    return rows


def load_catalogue() -> list[dict]:
    spec = importlib.util.spec_from_file_location('check_test_cases', ROOT / 'scripts/testing/check-test-cases.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.parse_catalogue(QA / '03-test-cases')


def lines_of_code(root: Path = ROOT) -> dict:
    """Non-blank lines of production code: src/main/java of the reactor modules and qopt-web/src without tests,
    mocks and generated files. A size measure for defect density, not a Sonar ncloc."""
    java = 0
    for module in reactor_modules(root):
        for p in (root / module / 'src/main/java').rglob('*.java'):
            java += sum(1 for line in p.read_text(encoding='utf-8').splitlines() if line.strip())
    web = 0
    for p in (root / 'qopt-web/src').rglob('*.ts*'):
        name = p.name
        if '.test.' in name or name.endswith('.gen.ts') or '/mocks/' in str(p) or '/test/' in str(p):
            continue
        web += sum(1 for line in p.read_text(encoding='utf-8').splitlines() if line.strip())
    return {'java': java, 'web': web, 'total': java + web}


def k6_results() -> list[dict]:
    out = []
    for summary in sorted((ROOT / 'docs/testing/load/results').glob('*-vt-*/*-summary.json')):
        mode = 'on' if '-vt-on' in summary.parent.name else 'off'
        phase = summary.name.replace('-summary.json', '')
        data = json.loads(summary.read_text(encoding='utf-8'))
        metrics = data.get('metrics', {})
        dur = metrics.get('http_req_duration', {})
        failed = metrics.get('http_req_failed', {})
        out.append({'run': summary.parent.name, 'mode': mode, 'phase': phase,
                    'p95': round(dur.get('p(95)', 0), 1), 'median': round(dur.get('med', 0), 1),
                    'requests': metrics.get('http_reqs', {}).get('count'),
                    'errorRate': failed.get('value', failed.get('rate'))})
    return out


# --------------------------------------------------------------------------------------------------- metrics
def cycle_totals(c: dict) -> dict:
    """Executed, passed, failed and pass rate of one cycle over every automated suite it has."""
    suites = {}
    for module, levels in c.get('java', {}).items():
        for level, t in levels.items():
            s = suites.setdefault(f'java-{level}', {'executed': 0, 'failed': 0, 'skipped': 0, 'seconds': 0.0})
            s['executed'] += t['tests'] - t['skipped']
            s['failed'] += t['failures'] + t['errors']
            s['skipped'] += t['skipped']
            s['seconds'] += t['time']
    if 'vitest' in c:
        suites['web-component'] = {'executed': c['vitest']['tests'], 'failed': c['vitest'].get('failed', 0),
                                   'skipped': c['vitest'].get('skipped', 0)}
    if 'playwright' in c:
        p = c['playwright']
        suites['web-e2e'] = {'executed': p['passed'] + p['failed'] + p['flaky'], 'failed': p['failed'],
                             'skipped': p['skipped'], 'flaky': p['flaky'], 'seconds': p['seconds']}
    if 'system' in c:
        suites['system'] = {'executed': c['system']['passed'] + c['system']['failed'], 'failed': c['system']['failed'],
                            'skipped': 0}
    if 'newman' in c:
        suites['api-collection'] = {'executed': c['newman']['assertions'], 'failed': c['newman']['assertionsFailed'],
                                    'skipped': 0, 'seconds': c['newman']['seconds']}
    if 'manual' in c:
        suites['manual'] = {'executed': c['manual']['executed'], 'failed': c['manual']['failed'],
                            'skipped': c['manual'].get('notExecuted', 0)}
    executed = sum(s['executed'] for s in suites.values())
    failed = sum(s['failed'] for s in suites.values())
    return {'suites': suites, 'executed': executed, 'failed': failed, 'passed': executed - failed,
            'passRate': ratio(executed - failed, executed)}


def defect_metrics(defects: list[dict], kloc: float) -> dict:
    product = [d for d in defects if d['Type'] == 'product']
    by = lambda key, rows: {v: sum(1 for d in rows if d[key] == v) for v in sorted({d[key] for d in rows})}
    later = [d for d in product if d['Stage'] in ('post-merge', 'system', 'production')]
    closed = [d for d in defects if d['Status'] == 'Closed']
    return {
        'total': len(defects), 'product': len(product),
        'byType': by('Type', defects), 'bySeverity': by('Severity', defects), 'byStatus': by('Status', defects),
        'byStage': by('Stage', defects), 'byRisk': by('Risk', defects),
        'productBySeverity': by('Severity', product),
        'densityPerKloc': round(len(product) / kloc, 3) if kloc else None,
        'leakagePreMerge': ratio(len(later), len(product)),
        'leakedProduct': [d['Id'] for d in later],
        'closedShare': ratio(len(closed), len(defects)),
    }


def traceability(path: Path) -> dict:
    rows = table_rows(path, 'Requirement')
    def covered(rows_):
        return {'total': len(rows_), 'withCases': sum(1 for r in rows_ if r.get('Test cases', '-') not in ('-', '')),
                'withAutomated': sum(1 for r in rows_ if r.get('Automated tests', '-') not in ('-', '')),
                'passed': sum(1 for r in rows_ if r.get('Cycle 2', '').startswith('PASS'))}
    must = [r for r in rows if r.get('Priority') == 'Must']
    nfr = [r for r in rows if r['Requirement'].startswith('NFR')]
    return {'all': covered(rows), 'must': covered(must), 'nfr': covered(nfr),
            'uncovered': [r['Requirement'] for r in rows if r.get('Test cases', '-') in ('-', '')]}


# ------------------------------------------------------------------------------------------------------- charts
PALETTE = {'blue': '#2a6fdb', 'teal': '#1f9e89', 'amber': '#e0a100', 'red': '#d1495b', 'grey': '#8a94a6',
           'dark': '#2b2f36', 'light': '#e9edf3', 'violet': '#7b5cd6'}


def svg(width: int, height: int, body: list[str], title: str) -> str:
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" '
            f'viewBox="0 0 {width} {height}" font-family="Helvetica, Arial, sans-serif" font-size="12">'
            f'<rect width="100%" height="100%" fill="white"/>'
            f'<text x="12" y="20" font-size="14" font-weight="bold" fill="{PALETTE["dark"]}">{html.escape(title)}</text>'
            + ''.join(body) + '</svg>\n')


def hbars(rows: list[tuple[str, list[float]]], series: list[tuple[str, str]], title: str, unit: str = '',
          max_value: float | None = None, width: int = 760, fmt=lambda v: f'{v:g}') -> str:
    """Horizontal grouped bars: rows of (label, values per series)."""
    label_w, bar_h, gap = 230, 14, 10
    group_h = bar_h * len(series) + gap
    height = 60 + group_h * len(rows) + 20
    top = 50
    vmax = max_value or max((v for _, vs in rows for v in vs if v is not None), default=1) or 1
    plot_w = width - label_w - 90
    body = []
    for i, (name, color) in enumerate(series):
        body.append(f'<rect x="{label_w + i * 150}" y="30" width="10" height="10" fill="{color}"/>'
                    f'<text x="{label_w + 14 + i * 150}" y="39">{html.escape(name)}</text>')
    for r, (label, values) in enumerate(rows):
        y0 = top + r * group_h
        body.append(f'<text x="{label_w - 8}" y="{y0 + group_h / 2}" text-anchor="end">{html.escape(label)}</text>')
        for i, v in enumerate(values):
            if v is None:
                continue
            w = max(1, plot_w * v / vmax)
            y = y0 + i * bar_h
            body.append(f'<rect x="{label_w}" y="{y}" width="{w:.1f}" height="{bar_h - 2}" fill="{series[i][1]}"/>'
                        f'<text x="{label_w + w + 4:.1f}" y="{y + bar_h - 4}">{html.escape(fmt(v))}{unit}</text>')
    return svg(width, height, body, title)


def columns(labels: list[str], stacks: list[tuple[str, str, list[float]]], title: str, width: int = 760,
            height: int = 320, marks: list[str] | None = None) -> str:
    """Stacked columns: stacks = (series name, colour, values per label)."""
    left, bottom, top = 80, 90, 50
    plot_h = height - top - bottom
    n = len(labels)
    col_w = max(4, (width - left - 20) / max(n, 1) * 0.7)
    step = (width - left - 20) / max(n, 1)
    totals = [sum(s[2][i] for s in stacks) for i in range(n)]
    vmax = max(totals + [1])
    body = []
    for i, (name, color, _) in enumerate(stacks):
        body.append(f'<rect x="{left + i * 150}" y="30" width="10" height="10" fill="{color}"/>'
                    f'<text x="{left + 14 + i * 150}" y="39">{html.escape(name)}</text>')
    body.append(f'<line x1="{left}" y1="{top + plot_h}" x2="{width - 10}" y2="{top + plot_h}" stroke="#999"/>')
    for i, label in enumerate(labels):
        x = left + i * step + (step - col_w) / 2
        y = top + plot_h
        for name, color, values in stacks:
            h = plot_h * values[i] / vmax
            if h > 0:
                y -= h
                body.append(f'<rect x="{x:.1f}" y="{y:.1f}" width="{col_w:.1f}" height="{h:.1f}" fill="{color}"/>')
        body.append(f'<text x="{x + col_w / 2:.1f}" y="{y - 3:.1f}" text-anchor="middle" font-size="10">'
                    f'{totals[i]:g}</text>')
        if marks and marks[i]:
            body.append(f'<text x="{x + col_w / 2:.1f}" y="{top + plot_h + 14}" text-anchor="middle" '
                        f'font-size="10" fill="{PALETTE["red"]}">{html.escape(marks[i])}</text>')
        if n <= 12 or i % max(1, n // 10) == 0:
            body.append(f'<text x="{x + col_w / 2:.1f}" y="{top + plot_h + 28}" text-anchor="end" font-size="10" '
                        f'transform="rotate(-35 {x + col_w / 2:.1f} {top + plot_h + 28})">{html.escape(label)}</text>')
    return svg(width, height, body, title)


def scatter_risk(points: list[tuple], title: str, width: int = 760, height: int = 340) -> str:
    """Risk score (x) against defects found (y), one dot per point; risks on the same point share one label. A point is
    (label, score, defects) or (label, score, defects, priority); the colour follows the priority (P1 red ... P4 blue)."""
    left, bottom, top, right = 60, 50, 60, 30
    pw, ph = width - left - right, height - top - bottom
    xmax = max((p[1] for p in points), default=1) + 2
    ymax = max((p[2] for p in points), default=1) + 1
    colours = {'P1': PALETTE['red'], 'P2': PALETTE['amber'], 'P3': PALETTE['teal'], 'P4': PALETTE['blue']}
    body = [f'<line x1="{left}" y1="{top + ph}" x2="{left + pw}" y2="{top + ph}" stroke="#999"/>',
            f'<line x1="{left}" y1="{top}" x2="{left}" y2="{top + ph}" stroke="#999"/>',
            f'<text x="{left + pw / 2}" y="{height - 12}" text-anchor="middle">risk score P x I (01-test-plan.md)</text>',
            f'<text x="16" y="{top + ph / 2}" transform="rotate(-90 16 {top + ph / 2})" text-anchor="middle">defects found</text>']
    for i, (prio, colour) in enumerate(colours.items()):
        body.append(f'<circle cx="{left + 10 + i * 70}" cy="36" r="5" fill="{colour}"/>'
                    f'<text x="{left + 20 + i * 70}" y="40">{prio}</text>')
    for v in range(0, int(xmax) + 1, 5):
        x = left + pw * v / xmax
        body.append(f'<text x="{x:.1f}" y="{top + ph + 14}" text-anchor="middle" font-size="10">{v}</text>')
    for v in range(0, int(ymax) + 1):
        y = top + ph - ph * v / ymax
        body.append(f'<text x="{left - 6}" y="{y + 3:.1f}" text-anchor="end" font-size="10">{v}</text>')
    grouped: dict[tuple, list] = {}
    for p in points:
        grouped.setdefault((p[1], p[2]), []).append(p)
    for (x, y), group in sorted(grouped.items()):
        cx, cy = left + pw * x / xmax, top + ph - ph * y / ymax
        prio = group[0][3] if len(group[0]) > 3 else None
        colour = colours.get(prio, PALETTE['grey'])
        label = ', '.join(p[0] for p in group)
        body.append(f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="6" fill="{colour}" fill-opacity="0.85"/>'
                    f'<text x="{cx + 8:.1f}" y="{cy - 6:.1f}" font-size="10">{html.escape(label)}</text>')
    return svg(width, height, body, title)


# ------------------------------------------------------------------------------------------------------ report
def report(args) -> dict:
    cycles = {}
    for path in sorted(METRICS.glob('cycle-*.json')):
        c = json.loads(path.read_text(encoding='utf-8'))
        cycles[str(c['cycle'])] = c
    defects = table_rows(QA / '06-defect-log.md', 'Id')
    catalogue = load_catalogue()
    loc = lines_of_code()
    kloc = loc['total'] / 1000
    risks = table_rows(QA / '01-test-plan.md', 'Id')
    ci_runs = json.loads((METRICS / 'ci-runs.json').read_text(encoding='utf-8')) if (METRICS / 'ci-runs.json').exists() else []
    causes_path = METRICS / 'ci-causes.json'
    causes = json.loads(causes_path.read_text(encoding='utf-8')) if causes_path.exists() else {}
    k6 = k6_results()
    trace = traceability(QA / '02-traceability.md') if (QA / '02-traceability.md').exists() else {}

    totals = {k: cycle_totals(c) for k, c in cycles.items()}
    dm = defect_metrics(defects, kloc)
    cat = {
        'cases': len(catalogue),
        'byPriority': {p: sum(1 for c in catalogue if c['fields'].get('Priority') == p) for p in ('P1', 'P2', 'P3', 'P4')},
        'byResult': {r: sum(1 for c in catalogue if c['fields'].get('Last result') == r)
                     for r in ('PASS', 'FAIL', 'BLOCKED', 'NOT EXECUTED')},
        'automated': sum(1 for c in catalogue if c['fields'].get('Automated by') != 'manual'),
        'cycle0': {r: sum(1 for c in catalogue if c['fields'].get('Cycle 0', '-').startswith(r)) for r in ('PASS', 'FAIL')},
    }
    executed = cat['byResult']['PASS'] + cat['byResult']['FAIL'] + cat['byResult']['BLOCKED']
    cat['executedShare'] = ratio(executed, cat['cases'])
    cat['passRate'] = ratio(cat['byResult']['PASS'], executed)

    # risk-based prioritisation: defects per priority band of their risk
    prio_of = {r['Id']: r['Priority'] for r in risks if r.get('Id', '').startswith('R')}
    score_of = {r['Id']: int(r['Score']) for r in risks if r.get('Id', '').startswith('R')}
    by_prio = {p: {'risks': sum(1 for v in prio_of.values() if v == p),
                   'defects': sum(1 for d in defects if prio_of.get(d['Risk']) == p),
                   'productMajorOrWorse': sum(1 for d in defects if prio_of.get(d['Risk']) == p and d['Type'] == 'product'
                                              and d['Severity'] in ('Critical', 'Major')),
                   'cases': sum(1 for c in catalogue if c['fields'].get('Priority') == p)} for p in ('P1', 'P2', 'P3', 'P4')}

    ci_classes = [classify_run(r, causes) for r in ci_runs]
    ci_summary = {'runs': len(ci_runs), **{k: ci_classes.count(k) for k in CLASSES}}
    if ci_runs:
        ci_summary['lastGreen'] = next((r['id'] for r in ci_runs if r['conclusion'] == 'success'), None)
        ci_summary['lastRed'] = next((r['id'] for r in ci_runs if r['conclusion'] == 'failure'), None)
        ci_summary['medianMinutes'] = sorted(r['minutes'] for r in ci_runs if r['minutes'])[len(ci_runs) // 2] if ci_runs else None

    summary = {'generated': dt.datetime.now(dt.timezone.utc).strftime('%Y-%m-%dT%H:%MZ'),
               'linesOfCode': loc, 'cycles': {k: {**totals[k], 'label': cycles[k].get('label'),
                                                  'commit': cycles[k].get('commit'),
                                                  'durationsSeconds': cycles[k].get('durationsSeconds')}
                                              for k in cycles},
               'coverage': {k: {'java': cycles[k].get('jacoco', {}).get('total'), 'web': cycles[k].get('webCoverage')}
                            for k in cycles},
               'mutation': {k: cycles[k].get('pit') for k in cycles if cycles[k].get('pit')},
               'defects': dm, 'catalogue': cat, 'riskPriorities': by_prio, 'traceability': trace,
               'ci': ci_summary, 'k6': k6}
    (METRICS / 'summary.json').write_text(json.dumps(summary, indent=1) + '\n', encoding='utf-8')
    charts(summary, cycles, ci_runs, ci_classes, score_of, defects, prio_of)
    dashboard(summary)
    print('wrote metrics/summary.json, charts and dashboard.md')
    return summary


def charts(summary, cycles, ci_runs, ci_classes, score_of, defects, prio_of=None):
    prio_of = prio_of or {}
    last = cycles[max(cycles, key=int)] if cycles else {}
    t = cycle_totals(last) if last else {'suites': {}}
    order = [('java-unit', 'Java unit and property'), ('web-component', 'SPA component (Vitest)'),
             ('java-integration', 'Java integration (Testcontainers)'), ('api-collection', 'API collection (assertions)'),
             ('web-e2e', 'SPA end-to-end (Playwright)'), ('system', 'System test (compose stack)'),
             ('manual', 'Catalogue test cases')]
    rows = [(name, [t['suites'][k]['executed']]) for k, name in order if k in t['suites']]
    (METRICS / 'pyramid.svg').write_text(hbars(rows, [('executed tests', PALETTE['blue'])],
                                               f'Tests per level, cycle {last.get("cycle", "?")}'), encoding='utf-8')

    cov_rows = []
    c_ids = [c for c in sorted(cycles, key=int) if cycles[c].get('jacoco') or cycles[c].get('webCoverage')]
    keys = sorted({m for c in cycles.values() for m in c.get('jacoco', {}) if m != 'total'})
    for m in keys + ['total']:
        cov_rows.append(('Java ' + ('all modules' if m == 'total' else m.split('/')[-1]),
                         [round(100 * (cycles[c].get('jacoco', {}).get(m, {}) or {}).get('lines', 0) or 0, 1)
                          if cycles[c].get('jacoco') else None for c in c_ids]))
    cov_rows.append(('qopt-web (SPA)', [round(100 * cycles[c]['webCoverage']['lines'], 1) if cycles[c].get('webCoverage')
                                        else None for c in c_ids]))
    colours = [PALETTE['grey'], PALETTE['blue'], PALETTE['teal']]
    (METRICS / 'coverage.svg').write_text(hbars(cov_rows, [(f'cycle {c} lines', colours[i % 3]) for i, c in enumerate(c_ids)],
                                                'Line coverage per module (gate: Java 80 %, SPA 70 %)', unit=' %',
                                                max_value=100), encoding='utf-8')

    sev = ['Critical', 'Major', 'Minor', 'Trivial']
    stages = ['pre-merge', 'post-merge', 'system']
    colour = {'pre-merge': PALETTE['teal'], 'post-merge': PALETTE['amber'], 'system': PALETTE['red']}
    stacks = [(s, colour[s], [sum(1 for d in defects if d['Severity'] == v and d['Stage'] == s) for v in sev])
              for s in stages]
    (METRICS / 'defects.svg').write_text(columns(sev, stacks, 'Defects by severity and the stage that found them'),
                                         encoding='utf-8')

    cyc_rows = [(f'cycle {k} ({(cycles[k].get("label") or "")[:28]})', [summary['cycles'][k]['executed'],
                 summary['cycles'][k]['failed']]) for k in sorted(cycles, key=int)]
    (METRICS / 'cycles.svg').write_text(hbars(cyc_rows, [('executed', PALETTE['blue']), ('failed', PALETTE['red'])],
                                              'Executed and failed tests per cycle'), encoding='utf-8')

    if ci_runs:
        runs = list(reversed(ci_runs))
        cls = list(reversed(ci_classes))
        col = {'success': PALETTE['teal'], 'code': PALETTE['red'], 'test': PALETTE['violet'], 'mixed': '#a33a4a',
               'infra': PALETTE['amber'], 'unclassified': PALETTE['dark'], 'cancelled': PALETTE['grey']}
        stacks = [(k, col[k], [(r['minutes'] or 0) if c == k else 0 for r, c in zip(runs, cls)])
                  for k in CLASSES if k in cls]
        labels = [f"{r['createdAt'][5:10]} {r['sha']}" for r in runs]
        (METRICS / 'ci-trend.svg').write_text(columns(labels, stacks, f'Last {len(runs)} runs of ci on main: minutes and '
                                                      'cause of a red run (metrics/ci-causes.json)', width=1000,
                                                      height=360),
                                              encoding='utf-8')

    k6 = summary['k6']
    if k6:
        rows = [(f"{r['phase']} (virtual threads {r['mode']})", [r['median'], r['p95']]) for r in k6
                if not r['phase'].startswith('stress')]
        (METRICS / 'k6.svg').write_text(hbars(rows, [('median ms', PALETTE['teal']), ('p95 ms', PALETTE['blue'])],
                                              'k6 load phases, 20 virtual users (run 2026-11-25)', unit=' ms',
                                              fmt=lambda v: f'{v:.1f}'), encoding='utf-8')

    tr = summary.get('traceability') or {}
    if tr:
        rows = [(name, [round(100 * tr[k]['withCases'] / tr[k]['total'], 1), round(100 * tr[k]['withAutomated'] / tr[k]['total'], 1),
                        round(100 * tr[k]['passed'] / tr[k]['total'], 1)])
                for k, name in (('must', 'Must stories'), ('all', 'All requirements'), ('nfr', 'NFR1-NFR7')) if tr[k]['total']]
        (METRICS / 'traceability.svg').write_text(hbars(rows, [('with test cases', PALETTE['blue']),
                                                               ('with automated tests', PALETTE['teal']),
                                                               ('passed in cycle 2', PALETTE['violet'])],
                                                        'Requirements coverage', unit=' %', max_value=100),
                                                  encoding='utf-8')

    found = {r: sum(1 for d in defects if d['Risk'] == r) for r in score_of}
    (METRICS / 'risk.svg').write_text(scatter_risk([(r, score_of[r], found[r], prio_of.get(r)) for r in score_of],
                                                   'Risk score against defects found per risk'), encoding='utf-8')


def pct(v):
    return '-' if v is None else f'{100 * v:.1f} %'


def dashboard(s: dict):
    lines = ['# Metrics dashboard', '',
             f'Generated by `python3 scripts/testing/qa-metrics.py report` at {s["generated"]} from the files in this folder,',
             'the defect log, the test case catalogue and the traceability matrix. Interpretation: [07-metrics.md](../07-metrics.md).', '',
             '## Cycles', '', '| Cycle | Label | Commit | Executed | Failed | Pass rate |', '|---|---|---|---|---|---|']
    for k, c in sorted(s['cycles'].items(), key=lambda x: int(x[0])):
        lines.append(f'| {k} | {c["label"]} | `{c["commit"]}` | {c["executed"]} | {c["failed"]} | {pct(c["passRate"])} |')
    lines += ['', '| Cycle | Suite | Executed | Failed | Skipped | Seconds |', '|---|---|---|---|---|---|']
    for k, c in sorted(s['cycles'].items(), key=lambda x: int(x[0])):
        for name, v in c['suites'].items():
            lines.append(f'| {k} | {name} | {v["executed"]} | {v["failed"]} | {v.get("skipped", 0)} | '
                         f'{v.get("seconds", "-") if v.get("seconds") is None else round(v["seconds"], 1)} |')
    lines += ['', '## Coverage', '', '| Cycle | Java lines | Java branches | SPA lines | SPA branches |', '|---|---|---|---|---|']
    for k, c in sorted(s['coverage'].items(), key=lambda x: int(x[0])):
        j, w = c['java'] or {}, c['web'] or {}
        lines.append(f'| {k} | {pct(j.get("lines"))} | {pct(j.get("branches"))} | {pct(w.get("lines"))} | {pct(w.get("branches"))} |')
    if s['mutation']:
        lines += ['', '## Mutation testing (PIT)', '', '| Cycle | Module | Mutations | Killed | Score | Strength |', '|---|---|---|---|---|---|']
        for k, mods in s['mutation'].items():
            for m, v in mods.items():
                lines.append(f'| {k} | {m} | {v["mutations"]} | {v["killed"]} | {pct(v["score"])} | {pct(v["strength"])} |')
    d = s['defects']
    lines += ['', '## Defects', '',
              f'{d["total"]} defects ({d["product"]} product); by severity {d["bySeverity"]}; by stage {d["byStage"]}; '
              f'by status {d["byStatus"]}.', '',
              f'- Defect density: {d["densityPerKloc"]} product defects per 1,000 non-blank lines '
              f'({s["linesOfCode"]["total"]:,} lines: Java {s["linesOfCode"]["java"]:,}, SPA {s["linesOfCode"]["web"]:,}).',
              f'- Leakage past the pre-merge suite: {pct(d["leakagePreMerge"])} ({", ".join(d["leakedProduct"])}).',
              f'- Closed: {pct(d["closedShare"])}.', '',
              '## Test cases', '',
              f'{s["catalogue"]["cases"]} cases, {s["catalogue"]["automated"]} with an automated test; by priority '
              f'{s["catalogue"]["byPriority"]}; last result {s["catalogue"]["byResult"]}; executed '
              f'{pct(s["catalogue"]["executedShare"])}, pass rate {pct(s["catalogue"]["passRate"])}; in cycle 0 '
              f'{s["catalogue"]["cycle0"]}.', '',
              '## Risk-based prioritisation', '', '| Priority | Risks | Cases | Defects | Product defects Major or worse |',
              '|---|---|---|---|---|']
    for p, v in s['riskPriorities'].items():
        lines.append(f'| {p} | {v["risks"]} | {v["cases"]} | {v["defects"]} | {v["productMajorOrWorse"]} |')
    if s.get('traceability'):
        t = s['traceability']
        lines += ['', '## Traceability', '', '| Set | Requirements | With cases | With automated tests | Passed in cycle 2 |',
                  '|---|---|---|---|---|']
        for k in ('must', 'all', 'nfr'):
            lines.append(f'| {k} | {t[k]["total"]} | {t[k]["withCases"]} | {t[k]["withAutomated"]} | {t[k]["passed"]} |')
        lines.append(f'\nWithout a test case: {", ".join(t["uncovered"]) or "none"}.')
    if s['ci'].get('runs'):
        c = s['ci']
        lines += ['', '## CI on main', '',
                  f'Last {c["runs"]} completed runs: {c["success"]} green; red: {c["code"]} code, {c["test"]} test, '
                  f'{c["mixed"]} mixed, {c["infra"]} infrastructure only, {c["unclassified"]} unclassified; '
                  f'{c["cancelled"]} cancelled; median {c["medianMinutes"]} '
                  f'minutes; last green run {c["lastGreen"]}, last red run {c["lastRed"]}.']
    lines += ['', '## Charts', '']
    for name, caption in (('pyramid', 'Tests per level'), ('cycles', 'Cycles'), ('coverage', 'Coverage'),
                          ('defects', 'Defects'), ('risk', 'Risk against defects'), ('traceability', 'Traceability'),
                          ('ci-trend', 'CI trend'), ('k6', 'Load test')):
        if (METRICS / f'{name}.svg').exists():
            lines += [f'![{caption}]({name}.svg)', '']
    (METRICS / 'dashboard.md').write_text('\n'.join(lines) + '\n', encoding='utf-8')


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = parser.add_subparsers(dest='command', required=True)
    c = sub.add_parser('collect')
    c.add_argument('--cycle', type=int, required=True)
    c.add_argument('--label', default='')
    c.add_argument('--commit', default='')
    c.add_argument('--date', default='')
    c.add_argument('--durations', help='java=934,web=171,...')
    c.add_argument('--java-root')
    c.add_argument('--jacoco')
    c.add_argument('--web-coverage')
    c.add_argument('--vitest', help='files=43,tests=500,failed=0')
    c.add_argument('--playwright')
    c.add_argument('--system', help='passed=7,failed=0')
    c.add_argument('--newman')
    c.add_argument('--pit', nargs='*')
    c.add_argument('--manual', help='executed=..,failed=..,notExecuted=..')
    c.add_argument('--extra', help='JSON object merged into the cycle')
    g = sub.add_parser('ci')
    g.add_argument('--limit', type=int, default=30)
    sub.add_parser('report')
    args = parser.parse_args(argv)
    {'collect': collect, 'ci': ci, 'report': report}[args.command](args)


if __name__ == '__main__':
    main()
