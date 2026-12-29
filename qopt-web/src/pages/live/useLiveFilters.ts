import { useCallback, useMemo } from 'react';
import { useSearchParams } from 'react-router';
import {
  analyticsPeriods,
  type AnalyticsPeriod,
  type AnalyticsSource,
  querySorts,
  type QuerySort,
} from '@/entities/project';
import type { QueryOrigin } from '@/shared/api';
import { originValues } from './origins';
import type { SortKey, SortOrder } from './figures';

export type LiveView = 'queries' | 'endpoints';

export interface LiveFilters {
  period: AnalyticsPeriod;
  source: AnalyticsSource;
  /** What ran the queries; null = all. */
  origin: QueryOrigin | null;
  view: LiveView;
  /** Order of the queries; `sort` is that of the endpoints. */
  by: QuerySort;
  sort: SortKey;
  order: SortOrder;
  /** Name of the open endpoint. */
  endpoint: string | null;
}

const defaults: LiveFilters = {
  period: 'all',
  source: 'ALL',
  origin: null,
  view: 'queries',
  by: 'TIME',
  sort: 'average',
  order: 'desc',
  endpoint: null,
};

const oneOf = <T extends string>(value: string | null, allowed: readonly T[], fallback: T): T =>
  allowed.find((a) => a === value) ?? fallback;

/** Filters, sorting and the open endpoint as URL state: links can be shared and Back works. */
export function useLiveFilters() {
  const [params, setParams] = useSearchParams();
  const filters = useMemo<LiveFilters>(
    () => ({
      period: oneOf(params.get('period'), analyticsPeriods, defaults.period),
      source: oneOf(params.get('source'), ['ALL', 'APPLICATION', 'TESTS'], defaults.source),
      origin: originValues.find((o) => o === params.get('origin')) ?? null,
      // an open endpoint is in the list of endpoints
      view: params.get('endpoint')
        ? 'endpoints'
        : oneOf(params.get('view'), ['queries', 'endpoints'], defaults.view),
      by: oneOf(params.get('by'), querySorts, defaults.by),
      sort: oneOf(params.get('sort'), ['last', 'requests', 'average', 'p95', 'database'], defaults.sort),
      order: oneOf(params.get('order'), ['asc', 'desc'], defaults.order),
      endpoint: params.get('endpoint') || null,
    }),
    [params],
  );
  const search = useCallback(
    (patch: Partial<LiveFilters>) => {
      const next = new URLSearchParams();
      for (const [key, value] of Object.entries({ ...filters, ...patch }))
        if (value !== null && value !== defaults[key as keyof LiveFilters]) next.set(key, value);
      return next;
    },
    [filters],
  );
  const update = useCallback(
    (patch: Partial<LiveFilters>) => setParams(search(patch), { replace: true }),
    [search, setParams],
  );
  const hrefFor = useCallback(
    (endpoint: string | null) => `?${search({ endpoint, view: 'endpoints' })}`,
    [search],
  );
  return { filters, update, hrefFor };
}
