import { describe, expect, it } from 'vitest';
import { db } from './db';
import { queryStatisticsOf } from './query-statistics';

const project = (id: number) => db.projects.find((p) => p.id === id)!;

describe('query statistics of the demo', () => {
  it('names every origin of the second project, the most time first, and adds up', () => {
    const s = queryStatisticsOf(project(2), '24h', 'ALL', { origin: 'ALL', endpoint: null, sort: 'TIME' });
    expect(s.origins.map((o) => o.origin)).toEqual(expect.arrayContaining(['HTTP', 'KAFKA', 'JOB']));
    const times = s.origins.map((o) => o.figures.totalMs);
    expect(times).toEqual([...times].sort((a, b) => b - a));
    expect(s.origins.reduce((sum, o) => sum + o.figures.executions, 0)).toBe(s.total.executions);
  });

  it('narrows only the list of queries', () => {
    const all = queryStatisticsOf(project(2), '24h', 'ALL', { origin: 'ALL', endpoint: null, sort: 'TIME' });
    const kafka = queryStatisticsOf(project(2), '24h', 'ALL', {
      origin: 'KAFKA',
      endpoint: null,
      sort: 'FREQUENT',
    });
    expect(kafka.total).toEqual(all.total);
    expect(new Set(kafka.queries.map((q) => q.origin))).toEqual(new Set(['KAFKA']));
  });
});
