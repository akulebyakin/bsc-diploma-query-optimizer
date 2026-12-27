import { describe, expect, it } from 'vitest';
import type { EndpointTimes } from '@/shared/api';
import {
  chartPoints,
  databaseShare,
  extremes,
  hasBackground,
  ms,
  namedShare,
  totalTime,
  visibleEndpoints,
} from './figures';

const endpoint = (over: Partial<EndpointTimes>): EndpointTimes => ({
  name: 'GET /',
  kind: 'HTTP',
  requests: 10,
  measuredRequests: 10,
  meanResponseMs: 10,
  p95ResponseMs: 20,
  minResponseMs: 1,
  maxResponseMs: 30,
  meanDatabaseMs: 5,
  totalDatabaseMs: 50,
  queriesPerRequest: 1,
  isNew: false,
  problems: [],
  suggestions: [],
  ...over,
});
const fast = endpoint({ name: 'GET /oups', meanResponseMs: 4, p95ResponseMs: 9, requests: 30 });
const slow = endpoint({ name: 'GET /owners', meanResponseMs: 412, p95ResponseMs: 690, requests: 20 });
const old = endpoint({ name: 'JOB Old.run', meanResponseMs: null, p95ResponseMs: null, meanDatabaseMs: 50 });
const names = (list: EndpointTimes[]) => list.map((e) => e.name);

describe('figures of the Live page (ADR 0076)', () => {
  it('writes a total in the unit that fits', () => {
    expect([840, 12_400, 312_000, 17_163_000].map(totalTime)).toEqual([
      '840 ms',
      '12.4 s',
      '5.2 min',
      '4.8 h',
    ]);
  });

  it('knows how many queries ran in work with a name (ADR 0086)', () => {
    const other = endpoint({ name: 'OTHER Report.run', kind: 'OTHER', requests: 5, queriesPerRequest: 2 });
    expect(namedShare([])).toBeNull();
    expect(namedShare([fast, other])).toBe(0.75);
    expect(hasBackground([fast, slow])).toBe(false);
    expect(hasBackground([fast, other])).toBe(true);
  });

  it('writes milliseconds as whole numbers, with one decimal under 10', () => {
    expect([0, 0.04, 4, 4.13, 9.96, 412.4, 2140].map(ms)).toEqual([
      '0 ms',
      '0.04 ms',
      '4 ms',
      '4.1 ms',
      '10 ms',
      '412 ms',
      '2,140 ms',
    ]);
  });

  it('gives the database share only when the response was measured', () => {
    expect(databaseShare({ response: 412, database: 356 })).toBe('86% in the database');
    expect(databaseShare({ response: null, database: 356 })).toBeNull();
  });

  it('sorts by the chosen column, endpoints without that time last, and filters by name', () => {
    const all = [old, fast, slow];
    expect(names(visibleEndpoints(all, { q: '', sort: 'average', order: 'desc' }))).toEqual([
      'GET /owners',
      'JOB Old.run',
      'GET /oups',
    ]);
    expect(names(visibleEndpoints(all, { q: '', sort: 'p95', order: 'asc' }))).toEqual([
      'GET /oups',
      'GET /owners',
      'JOB Old.run',
    ]);
    expect(names(visibleEndpoints(all, { q: ' JOB ', sort: 'requests', order: 'desc' }))).toEqual([
      'JOB Old.run',
    ]);
  });

  it('names the slowest and the fastest endpoint, none without requests', () => {
    expect(extremes([old, fast, slow])).toEqual({ slowest: slow, fastest: fast });
    expect(extremes([])).toBeNull();
  });

  it('puts the points on the time axis of the whole period, gaps included', () => {
    const at = (minute: number) => `2026-12-25T10:0${minute}:00Z`;
    const points = chartPoints({
      startAt: at(0),
      endAt: at(5),
      stepSeconds: 60,
      series: [0, 1, 4].map((m) => ({
        startAt: at(m),
        requests: 1,
        meanResponseMs: 2,
        p95ResponseMs: m || null,
        meanDatabaseMs: 1,
      })),
    });
    expect(points.map((p) => p.x)).toEqual([0, 0.25, 1]);
    expect(points.map((p) => p.p95)).toEqual([null, 1, 4]);
  });
});
