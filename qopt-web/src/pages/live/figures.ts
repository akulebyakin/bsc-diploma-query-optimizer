import type { EndpointAnalytics, EndpointAnalyticsPoint, EndpointTimes } from '@/shared/api';
import { formatCount, formatShare, formatWholeMs } from '@/shared/lib/format';

/** Mean times of a group of requests; `response` is null when the collector did not measure it. */
export interface Means {
  response: number | null;
  database: number;
}

export const meansOf = (t: {
  meanResponseMs?: number | null;
  meanDatabaseMs?: number | null;
}): Means | null =>
  t.meanDatabaseMs == null ? null : { response: t.meanResponseMs ?? null, database: t.meanDatabaseMs };

/** The time an endpoint is ranked by: the whole response, or the database part when that is all we know. */
export const averageOf = (e: EndpointTimes): number => e.meanResponseMs ?? e.meanDatabaseMs;

/** Time outside the database; rounding must not make it negative. */
export const applicationOf = (m: Means): number =>
  m.response === null ? 0 : Math.max(0, m.response - m.database);

export const ms = formatWholeMs;

/** A sum of many requests: "840 ms", "12.4 s", "5.2 min", "4.8 h". */
export const totalTime = (value: number): string => {
  if (value < 1000) return ms(value);
  for (const [unit, size, next] of [
    ['s', 1000, 60_000],
    ['min', 60_000, 3_600_000],
  ] as const)
    if (value < next) return `${Number((value / size).toFixed(1))} ${unit}`;
  return `${formatCount(Number((value / 3_600_000).toFixed(1)))} h`;
};

/** Jobs, activities, listeners and other work outside HTTP requests (ADR 0086). */
export const hasBackground = (endpoints: readonly EndpointTimes[]): boolean =>
  endpoints.some((e) => e.kind !== 'HTTP');

/** Share of the SQL statements that ran in work the collector can name; null without statements. */
export function namedShare(endpoints: readonly EndpointTimes[]): number | null {
  const count = (list: readonly EndpointTimes[]) =>
    list.reduce((sum, e) => sum + e.requests * e.queriesPerRequest, 0);
  const all = count(endpoints);
  return all === 0 ? null : 1 - count(endpoints.filter((e) => e.kind === 'OTHER')) / all;
}

export const databaseShare = (m: Means): string | null =>
  m.response === null || m.response === 0
    ? null
    : `${formatShare(Math.min(1, m.database / m.response))} in the database`;

export const splitText = (m: Means): string =>
  m.response === null
    ? `Database ${ms(m.database)}, whole response not measured`
    : `Database ${ms(m.database)}, application ${ms(applicationOf(m))}`;

export const plural = (count: number, word: string): string => `${count} ${word}${count === 1 ? '' : 's'}`;

export type SortKey = 'last' | 'requests' | 'average' | 'p95' | 'database';
export type SortOrder = 'asc' | 'desc';

const sortValue: Record<SortKey, (e: EndpointTimes) => number | null> = {
  last: (e) => (e.lastRequestAt ? Date.parse(e.lastRequestAt) : null),
  requests: (e) => e.requests,
  average: averageOf,
  p95: (e) => e.p95ResponseMs ?? null,
  database: (e) => e.totalDatabaseMs,
};

/** Endpoints that match the search, sorted; a time that was not measured comes last in both directions. */
export function visibleEndpoints(
  endpoints: readonly EndpointTimes[],
  { q, sort, order }: { q: string; sort: SortKey; order: SortOrder },
): EndpointTimes[] {
  const text = q.trim().toLowerCase();
  const value = sortValue[sort];
  return endpoints
    .filter((e) => e.name.toLowerCase().includes(text))
    .sort((a, b) => {
      const [x, y] = [value(a), value(b)];
      if (x === null || y === null) return Number(x === null) - Number(y === null);
      return order === 'asc' ? x - y : y - x;
    });
}

/** Slowest and fastest endpoint by mean time; null without requests. */
export function extremes(
  endpoints: readonly EndpointTimes[],
): { slowest: EndpointTimes; fastest: EndpointTimes } | null {
  const sorted = [...endpoints].sort((a, b) => averageOf(b) - averageOf(a));
  const slowest = sorted[0];
  const fastest = sorted[sorted.length - 1];
  return slowest && fastest ? { slowest, fastest } : null;
}

export interface ChartPoint {
  /** 0 to 1 from the start to the end of the period. */
  x: number;
  point: EndpointAnalyticsPoint;
  means: Means;
  /** 95 percent of the requests of the step were faster; null when none was measured. */
  p95: number | null;
}

/** Points of the series on the time axis; steps without requests are bridged by the line. */
export function chartPoints(
  a: Pick<EndpointAnalytics, 'startAt' | 'endAt' | 'stepSeconds' | 'series'>,
): ChartPoint[] {
  const start = Date.parse(a.startAt);
  const steps = Math.max(1, Math.ceil((Date.parse(a.endAt) - start) / (a.stepSeconds * 1000)));
  return a.series.map((point) => {
    const step = Math.round((Date.parse(point.startAt) - start) / (a.stepSeconds * 1000));
    return {
      x: steps === 1 ? 0 : Math.min(1, step / (steps - 1)),
      point,
      means: { response: point.meanResponseMs ?? null, database: point.meanDatabaseMs },
      p95: point.p95ResponseMs ?? null,
    };
  });
}
