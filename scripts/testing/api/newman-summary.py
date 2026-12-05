#!/usr/bin/env python3
"""Reduces a Newman JSON report to what the metrics need, without headers, bodies, URLs with keys or tokens.

Usage: newman-summary.py NEWMAN_JSON OUT_JSON [--commit C] [--images TAG] [--started ISO] [--newman VERSION]
The output lists per executed request: folder, name, method, path, status code, response time and its assertions
(name, passed, error message with token-like strings removed), and the totals Newman reports.
"""
from __future__ import annotations

import argparse
import json
import re
from pathlib import Path

TOKENISH = re.compile(r'[A-Za-z0-9_\-.]{40,}')


def clean(text: str | None) -> str | None:
    return None if text is None else TOKENISH.sub('<redacted>', text)


def folders(collection: dict) -> dict[str, str]:
    """Request id -> folder name."""
    result: dict[str, str] = {}
    for f in collection.get('item', []):
        for item in f.get('item', []):
            result[item.get('id') or item.get('name')] = f.get('name')
    return result


def summarize(report: dict) -> dict:
    run = report['run']
    where = folders(report.get('collection', {}))
    executions = []
    for e in run.get('executions', []):
        item = e.get('item', {})
        url = e.get('request', {}).get('url', {})
        path = '/' + '/'.join(url.get('path', [])) if isinstance(url, dict) else ''
        response = e.get('response') or {}
        executions.append({
            'folder': where.get(item.get('id')) or where.get(item.get('name')),
            'name': item.get('name'),
            'method': e.get('request', {}).get('method'),
            'path': clean(path),
            'status': response.get('code'),
            'responseTimeMs': response.get('responseTime'),
            'assertions': [{'name': a.get('assertion'), 'passed': not a.get('error'),
                            'error': clean((a.get('error') or {}).get('message'))}
                           for a in e.get('assertions', []) or []],
        })
    stats = run.get('stats', {})
    timings = run.get('timings', {})
    failed = [{'name': x['name'], 'assertion': a['name'], 'error': a['error']}
              for x in executions for a in x['assertions'] if not a['passed']]
    return {
        'requests': stats.get('requests', {}),
        'assertions': stats.get('assertions', {}),
        'testScripts': stats.get('testScripts', {}),
        'distinctRequests': len({x['name'] for x in executions}),
        'durationMs': (timings.get('completed') or 0) - (timings.get('started') or 0),
        'responseAverageMs': timings.get('responseAverage'),
        'failures': failed,
        'executions': executions,
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument('report', type=Path)
    parser.add_argument('out', type=Path)
    parser.add_argument('--commit')
    parser.add_argument('--images')
    parser.add_argument('--started')
    parser.add_argument('--newman')
    args = parser.parse_args()
    summary = {'commit': args.commit, 'images': args.images, 'started': args.started, 'newman': args.newman,
               **summarize(json.loads(args.report.read_text(encoding='utf-8')))}
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(summary, indent=1) + '\n', encoding='utf-8')
    a = summary['assertions']
    print(f"requests {summary['requests'].get('total')}, assertions {a.get('total')}, failed {a.get('failed')}")


if __name__ == '__main__':
    main()
