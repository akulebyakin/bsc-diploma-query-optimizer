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
  value === 'ALL' || value === 'HTTP' || Object.values<string>(ORIGINS).includes(value);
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
    latest: latestOf(
      all.filter((q) => origin === 'ALL' || q.origin === origin),
      project.streaming ? times.endAt : (project.lastDataAt ?? times.endAt),
    ),
    runs: origins.map(({ origin: o }) => {
      const own = times.endpoints.filter((e) => originOf(e.name) === o);
      const runs = own.reduce((sum, e) => sum + e.requests, 0);
      return {
        origin: o,
        runs,
        failed: own.reduce((sum, e) => sum + (e.failedRequests ?? 0), 0),
        retried: o === 'TEMPORAL' ? Math.round(runs * 0.02) : 0,
        meanWaitMs: o === 'TEMPORAL' ? 48.2 : null,
      };
    }),
    queues: origins.some((o) => o.origin === 'KAFKA')
      ? [
          { group: 'clinic', topic: 'visits.created', messages: 128, reportedAt: times.endAt },
          { group: 'clinic', topic: 'owners.changed', messages: 0, reportedAt: times.endAt },
        ]
      : [],
  };
}

const DOTS = 480;
/** The same "random" numbers every time, so that tests and snapshots do not change. */
const noise = (n: number) => {
  const x = Math.sin(n * 12.9898) * 43758.5453;
  return x - Math.floor(x);
};

/** Single executions of the last minute, each query by its share of the executions, at least a few. */
function latestOf(all: readonly QueryEntry[], endAt: string): QueryStatistics['latest'] {
  const now = Date.parse(endAt);
  const sum = all.reduce((s, q) => s + Math.sqrt(q.figures.executions), 0);
  const shown = all
    .flatMap((q, queryIndex) =>
      Array.from({ length: Math.ceil((DOTS * Math.sqrt(q.figures.executions)) / sum) }, (_, i) => {
        const n = queryIndex * 1000 + i;
        const spread = Math.exp((noise(n) + noise(n + 0.3) + noise(n + 0.6) - 1.5) * 1.6);
        return {
          id: n + 1,
          queryIndex,
          at: now - noise(n + 0.8) * 60_000,
          durationMs: round((q.figures.meanMs ?? 0) * spread * (noise(n + 0.9) < 0.012 ? 12 : 1)),
          failed: q.figures.failed > 0 && i < Math.min(2, q.figures.failed),
        };
      }),
    )
    .sort((a, b) => a.at - b.at)
    .map(({ at, ...e }) => ({ startedAt: new Date(at).toISOString(), ...e }));
  return {
    startAt: new Date(now - 60_000).toISOString(),
    endAt,
    executions: shown.length,
    queries: all.map((q) => ({ query: q.query, origin: q.origin, endpoint: q.endpoint ?? null })),
    shown,
  };
}
