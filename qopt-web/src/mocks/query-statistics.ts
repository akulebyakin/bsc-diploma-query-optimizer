import { querySorts, type QuerySort } from '@/entities/project';
import type { QueryEntry, QueryFigures, QueryOrigin, QueryStatistics } from '@/shared/api/types';
import { analyticsOf } from './analytics';
import type { MockProject } from './data';
import { db } from './db';
import { mockQueriesOf } from './run-queries';

const ORIGINS: Record<string, QueryOrigin> = {
  KAFKA: 'KAFKA',
  RABBIT: 'RABBIT',
  JMS: 'JMS',
  ACTIVITY: 'TEMPORAL',
  JOB: 'JOB',
  ASYNC: 'ASYNC',
  OTHER: 'OTHER',
};
const originOf = (endpoint: string): QueryOrigin => ORIGINS[endpoint.split(' ')[0] ?? ''] ?? 'HTTP';

export const isOrigin = (value: string): value is QueryOrigin | 'ALL' =>
  value === 'ALL' || value === 'HTTP' || value in ORIGINS;
export const isQuerySort = (value: string): value is QuerySort => querySorts.some((s) => s === value);

const round = (value: number) => Math.round(value * 1000) / 1000;

/** Figures of several queries together; the percentile is that of the slowest one, which is close enough here. */
function together(list: readonly QueryFigures[]): QueryFigures {
  const executions = list.reduce((sum, f) => sum + f.executions, 0);
  const totalMs = round(list.reduce((sum, f) => sum + f.totalMs, 0));
  const largest = (value: (f: QueryFigures) => number) =>
    executions === 0 ? null : Math.max(...list.map(value));
  return {
    executions,
    failed: list.reduce((sum, f) => sum + f.failed, 0),
    totalMs,
    meanMs: executions === 0 ? null : round(totalMs / executions),
    p95Ms: largest((f) => f.p95Ms ?? 0),
    maxMs: largest((f) => f.maxMs ?? 0),
  };
}

const byTime = (a: { figures: QueryFigures }, b: { figures: QueryFigures }) =>
  b.figures.totalMs - a.figures.totalMs;

const ORDER: Record<QuerySort, (f: QueryFigures) => number> = {
  TIME: (f) => f.totalMs,
  SLOWEST: (f) => f.meanMs ?? 0,
  FREQUENT: (f) => f.executions,
};

/** Response of getQueryStatistics (ADR 0112) for a mock project; its numbers follow from those of the endpoints. */
export function queryStatisticsOf(
  project: MockProject,
  period: Parameters<typeof analyticsOf>[1],
  source: Parameters<typeof analyticsOf>[2],
  { origin, endpoint, sort }: { origin: QueryOrigin | 'ALL'; endpoint: string | null; sort: QuerySort },
): QueryStatistics {
  const times = analyticsOf(project, period, source, 'ALL', null);
  const ids = new Map<string, number>();
  const all = times.endpoints.flatMap((e) =>
    mockQueriesOf(e.name, e.queriesPerRequest).map(
      ([query, placeInCode, executions, share, rows, runs = 1]): QueryEntry => {
        if (!ids.has(query)) ids.set(query, ids.size + 1);
        const count = Math.max(1, Math.round(e.requests * executions * runs));
        const totalMs = round(e.totalDatabaseMs * share * runs);
        const mean = totalMs / count;
        return {
          id: ids.get(query)!,
          query,
          origin: originOf(e.name),
          endpoint: e.name,
          placeInCode,
          figures: {
            executions: count,
            failed: query.startsWith('insert') ? Math.round(count * 0.004) : 0,
            totalMs,
            meanMs: round(mean),
            p95Ms: round(mean * 2.4),
            maxMs: round(mean * 9),
          },
          rowsRead: rows ?? null,
          problems: [],
        };
      },
    ),
  );
  // the open problems of an endpoint belong to its query with the most time
  for (const e of times.endpoints) {
    const main = all.filter((q) => q.endpoint === e.name).sort(byTime)[0];
    if (main)
      main.problems = db.problems
        .filter((p) => p.projectId === project.id && p.endpoint === e.name && p.status === 'OPEN')
        .map(({ id, type }) => ({ id, type }));
  }
  const total = together(all.map((q) => q.figures));
  const requests = times.series.reduce((sum, s) => sum + s.requests * s.meanDatabaseMs, 0);
  const seriesOf = (f: QueryFigures) =>
    f.executions === 0
      ? []
      : times.series.map((s) => {
          const share = requests === 0 ? 0 : (s.requests * s.meanDatabaseMs) / requests;
          return {
            startAt: s.startAt,
            executions: Math.max(1, Math.round(f.executions * share)),
            failed: Math.round(f.failed * share),
            totalMs: round(f.totalMs * share),
          };
        });
  const origins = [...new Set(all.map((q) => q.origin))]
    .map((o) => {
      const own = all.filter((q) => q.origin === o);
      const figures = together(own.map((q) => q.figures));
      return {
        origin: o,
        figures,
        series: seriesOf(figures),
        endpoints: [...new Set(own.map((q) => q.endpoint))]
          .map((name) => ({
            name: name ?? null,
            figures: together(own.filter((q) => q.endpoint === name).map((q) => q.figures)),
          }))
          .sort(byTime),
      };
    })
    .sort(byTime);
  return {
    startAt: times.startAt,
    endAt: times.endAt,
    total,
    stepSeconds: times.stepSeconds,
    series: seriesOf(total),
    origins,
    queries: all
      .filter((q) => (origin === 'ALL' || q.origin === origin) && (!endpoint || q.endpoint === endpoint))
      .sort((a, b) => ORDER[sort](b.figures) - ORDER[sort](a.figures))
      .slice(0, 50),
    omittedQueries: 0,
  };
}
