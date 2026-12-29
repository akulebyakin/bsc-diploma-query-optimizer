import type { LatestQueries, LatestQuery, QueryOrigin } from '@/shared/api';

export interface Dot {
  id: number;
  /** Place in the minute, 0 = its start, 1 = its end. */
  x: number;
  /** Height on the logarithmic scale, 0 to 1. */
  y: number;
  durationMs: number;
  failed: boolean;
  /** One of the slowest: drawn larger. */
  slow: boolean;
  query: LatestQuery;
}

const LOWEST_MS = 0.1;
const SLOW_MS = 100;
const SLOW_DOTS = 5;

/** Room above the slowest dots, so that they are not cut off. */
const TOP = 0.96;

/** Upper end of the scale: 3 s, or as much as the slowest query needs. */
const highest = (l: LatestQueries) => l.shown.reduce((max, e) => (e.durationMs > max ? max * 10 : max), 3000);

const heightOf = (ms: number, top: number) =>
  (TOP * Math.log10(Math.max(ms, LOWEST_MS) / LOWEST_MS)) / Math.log10(top / LOWEST_MS);

export function dotsOf(l: LatestQueries, origin: QueryOrigin | null): Dot[] {
  const start = Date.parse(l.startAt);
  const span = Date.parse(l.endAt) - start;
  const top = highest(l);
  const slow = new Set(
    l.shown
      .filter((e) => e.durationMs >= SLOW_MS)
      .sort((a, b) => b.durationMs - a.durationMs)
      .slice(0, SLOW_DOTS)
      .map((e) => e.id),
  );
  return l.shown.flatMap((e) => {
    const query = l.queries[e.queryIndex];
    if (!query || (origin !== null && query.origin !== origin)) return [];
    return [
      {
        id: e.id,
        x: (Date.parse(e.startedAt) - start) / span,
        y: heightOf(e.durationMs, top),
        durationMs: e.durationMs,
        failed: e.failed,
        slow: slow.has(e.id),
        query,
      },
    ];
  });
}

export function ticksOf(l: LatestQueries): { label: string; y: number }[] {
  const top = highest(l);
  return [LOWEST_MS, 1, 10, 100, 1000, 10_000, 100_000]
    .filter((ms) => ms < top)
    .map((ms) => ({ label: ms < 1000 ? `${ms} ms` : `${ms / 1000} s`, y: heightOf(ms, top) }));
}

/** The dot next to a point of the plot, at most `reach` pixels away; `moved` = how far the dots went left, 0 to 1. */
export function nearest(
  dots: readonly Dot[],
  point: { x: number; y: number },
  size: { width: number; height: number },
  moved: number,
  reach = 28,
): Dot | null {
  let found: Dot | null = null;
  let best = reach;
  for (const d of dots) {
    const distance = Math.hypot((d.x - moved) * size.width - point.x, (1 - d.y) * size.height - point.y);
    if (distance < best) {
      best = distance;
      found = d;
    }
  }
  return found;
}
