import { describe, expect, it } from 'vitest';
import type { LatestQueries } from '@/shared/api';
import { originOf } from './origins';
import { dotsOf, nearest, ticksOf } from './stream';

const execution = (id: number, second: number, durationMs: number, queryIndex = 0, failed = false) => ({
  id,
  startedAt: new Date(Date.UTC(2026, 11, 29, 12, 0, second)).toISOString(),
  durationMs,
  failed,
  queryIndex,
});
const minute = (shown: LatestQueries['shown']): LatestQueries => ({
  startAt: '2026-12-29T12:00:00Z',
  endAt: '2026-12-29T12:01:00Z',
  executions: shown.length,
  queries: [
    { query: 'select 1', origin: 'HTTP', endpoint: 'GET /a' },
    { query: 'select 2', origin: 'KAFKA', endpoint: 'KAFKA L.on' },
  ],
  shown,
});

describe('dots of the last minute (ADR 0112)', () => {
  it('puts time on x and the logarithm of the duration on y', () => {
    const [a, b, c] = dotsOf(
      minute([execution(1, 0, 0.01), execution(2, 30, 3000), execution(3, 45, 1)]),
      null,
    );
    expect([a?.x, b?.x, c?.x]).toEqual([0, 0.5, 0.75]);
    expect([a?.y, b?.y]).toEqual([0, 0.96]);
    expect(c?.y).toBeCloseTo(0.96 / Math.log10(30_000));
  });

  it('keeps one origin and marks at most five slow ones', () => {
    const l = minute([
      ...Array.from({ length: 8 }, (_, i) => execution(i, i, 200 + i)),
      execution(20, 20, 5, 1, true),
    ]);
    expect(dotsOf(l, 'KAFKA').map((d) => [d.id, d.failed])).toEqual([[20, true]]);
    expect(
      dotsOf(l, null)
        .filter((d) => d.slow)
        .map((d) => d.id),
    ).toEqual([3, 4, 5, 6, 7]);
  });

  it('extends the scale for a very slow query', () => {
    const labels = (ms: number) => ticksOf(minute([execution(1, 1, ms)])).map((t) => t.label);
    expect(labels(10)).toEqual(['0.1 ms', '1 ms', '10 ms', '100 ms', '1 s']);
    expect(labels(12_000)).toEqual(['0.1 ms', '1 ms', '10 ms', '100 ms', '1 s', '10 s']);
  });

  it('finds the dot next to the pointer, also after the dots have moved', () => {
    const dots = dotsOf(minute([execution(1, 30, 3000), execution(2, 45, 3000)]), null);
    const size = { width: 600, height: 300 };
    expect(nearest(dots, { x: 305, y: 5 }, size, 0)?.id).toBe(1);
    expect(nearest(dots, { x: 305, y: 5 }, size, 0.25)?.id).toBe(2);
    expect(nearest(dots, { x: 100, y: 200 }, size, 0)).toBeNull();
  });

  it('knows what runs an endpoint', () => {
    expect(originOf({ kind: 'HTTP', name: 'GET /a' })).toBe('HTTP');
    expect(originOf({ kind: 'ACTIVITY', name: 'ACTIVITY Billing/Create' })).toBe('TEMPORAL');
    expect(originOf({ kind: 'LISTENER', name: 'RABBIT L.on' })).toBe('RABBIT');
    expect(originOf({ kind: 'JOB', name: 'JOB Report.run' })).toBe('JOB');
  });
});
