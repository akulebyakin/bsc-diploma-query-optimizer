import type { EndpointAnalytics, EndpointAnalyticsPoint, EndpointTimes } from '@/shared/api';
import { formatCount, formatShare } from '@/shared/lib/format';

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

/** 412.3 -> "412 ms", 4.13 -> "4.1 ms", 4 -> "4 ms": whole numbers, one decimal under 10 ms. */
export const ms = (value: number): string =>
  `${value >= 9.95 ? formatCount(Math.round(value)) : Number(value.toFixed(value > 0 && value < 0.1 ? 2 : 1))} ms`;

export const databaseShare = (m: Means): string | null =>
  m.response === null || m.response === 0
    ? null
    : `${formatShare(Math.min(1, m.database / m.response))} in the database`;

export const splitText = (m: Means): string =>
  m.response === null
    ? `Database ${ms(m.database)}, whole response not measured`
    : `Database ${ms(m.database)}, application ${ms(applicationOf(m))}`;

export const plural = (count: number, word: string): string => `${count} ${word}${count === 1 ? '' : 's'}`;

export type SortKey = 'requests' | 'average' | 'p95';
export type SortOrder = 'asc' | 'desc';

const sortValue: Record<SortKey, (e: EndpointTimes) => number | null> = {
  requests: (e) => e.requests,
  average: averageOf,
  p95: (e) => e.p95ResponseMs ?? null,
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
    };
  });
}
