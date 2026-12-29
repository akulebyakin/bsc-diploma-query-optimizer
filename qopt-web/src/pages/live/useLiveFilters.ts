import { useCallback, useMemo } from 'react';
import { useSearchParams } from 'react-router';
import {
  analyticsPeriods,
  workKinds,
  type AnalyticsPeriod,
  type AnalyticsSource,
  type WorkKind,
} from '@/entities/project';
import type { SortKey, SortOrder } from './figures';

export interface LiveFilters {
  period: AnalyticsPeriod;
  source: AnalyticsSource;
  kind: WorkKind;
  sort: SortKey;
  order: SortOrder;
  /** Name of the open endpoint. */
  endpoint: string | null;
}

const defaults: LiveFilters = {
  period: 'all',
  source: 'ALL',
  kind: 'ALL',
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
      kind: oneOf(params.get('kind'), workKinds, defaults.kind),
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
  const hrefFor = useCallback((endpoint: string | null) => `?${search({ endpoint })}`, [search]);
  return { filters, update, hrefFor };
}
