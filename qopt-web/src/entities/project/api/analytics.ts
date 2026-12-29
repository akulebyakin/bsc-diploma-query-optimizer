import { useEffect, useRef } from 'react';
import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type EndpointAnalytics,
  type QueryOrigin,
  type QueryStatistics,
  type RunQueries,
} from '@/shared/api';
import { projectKeys } from './projects';

export const analyticsPeriods = ['5m', '1h', '24h', '7d', 'all'] as const;
export type AnalyticsPeriod = (typeof analyticsPeriods)[number];
export type AnalyticsSource = 'ALL' | 'APPLICATION' | 'TESTS';
export const workKinds = ['ALL', 'HTTP', 'ACTIVITY', 'JOB', 'LISTENER', 'ASYNC', 'OTHER'] as const;
/** Kind of work: requests, and background work by what starts it (ADR 0086). */
export type WorkKind = (typeof workKinds)[number];

export const querySorts = ['TIME', 'SLOWEST', 'FREQUENT'] as const;
export type QuerySort = (typeof querySorts)[number];

export interface AnalyticsFilter {
  period: AnalyticsPeriod;
  source: AnalyticsSource;
  kind: WorkKind;
  /** Only this endpoint: the figures of the detail pane. */
  endpoint?: string;
}

/** New batches refresh the figures at most this often. */
export const ANALYTICS_REFRESH_MS = 5000;

/** Reads the figures of the Live page again when `batches`, the counter of the live stream, grows. */
function useRefreshOnBatches(projectId: number, batches: number | undefined) {
  const client = useQueryClient();
  const seen = useRef<number | undefined>(undefined);
  const refreshedAt = useRef(0);
  useEffect(() => {
    if (batches === undefined) return undefined;
    const first = seen.current === undefined;
    if (first) seen.current = batches;
    if (first || seen.current === batches) return undefined;
    const timer = window.setTimeout(
      () => {
        seen.current = batches;
        refreshedAt.current = Date.now();
        void client.invalidateQueries({ queryKey: projectKeys.analytics(projectId) });
      },
      Math.max(0, refreshedAt.current + ANALYTICS_REFRESH_MS - Date.now()),
    );
    return () => window.clearTimeout(timer);
  }, [client, projectId, batches]);
}

/**
 * Request times per endpoint (operation getEndpointAnalytics, ADR 0076). They are read again with new `batches` and
 * once a minute, because the period moves on without new requests too.
 */
export function useEndpointAnalytics(
  projectId: number,
  { period, source, kind, endpoint }: AnalyticsFilter,
  { batches, enabled = true }: { batches?: number | undefined; enabled?: boolean } = {},
) {
  useRefreshOnBatches(projectId, batches);
  return useQuery({
    queryKey: [...projectKeys.analytics(projectId), period, source, kind, endpoint ?? null],
    queryFn: ({ signal }) => {
      const query = new URLSearchParams({ period, source, kind });
      if (endpoint) query.set('endpoint', endpoint);
      return api.get<EndpointAnalytics>(`/projects/${projectId}/live/analytics?${query}`, { signal });
    },
    enabled: enabled && Number.isFinite(projectId),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
    meta: { inlineErrors: true },
  });
}

export interface QueryFilter {
  period: AnalyticsPeriod;
  source: AnalyticsSource;
  /** Narrows the list of queries only, like the endpoint. */
  origin?: QueryOrigin | null;
  endpoint?: string | null;
  sort: QuerySort;
}

/** Figures per query and per origin (operation getQueryStatistics, ADR 0112), refreshed like the request times. */
export function useQueryStatistics(
  projectId: number,
  { period, source, origin, endpoint, sort }: QueryFilter,
  { batches, enabled = true }: { batches?: number | undefined; enabled?: boolean } = {},
) {
  useRefreshOnBatches(projectId, batches);
  return useQuery({
    queryKey: [
      ...projectKeys.analytics(projectId),
      'queries',
      period,
      source,
      origin ?? null,
      endpoint ?? null,
      sort,
    ],
    queryFn: ({ signal }) => {
      const query = new URLSearchParams({ period, source, sort });
      if (origin) query.set('origin', origin);
      if (endpoint) query.set('endpoint', endpoint);
      return api.get<QueryStatistics>(`/projects/${projectId}/live/query-statistics?${query}`, { signal });
    },
    enabled: enabled && Number.isFinite(projectId),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
    meta: { inlineErrors: true },
  });
}

/**
 * Queries inside the runs of an endpoint (operation getRunQueries, ADR 0101). New batches do not refresh them: the runs
 * on screen would change while they are read.
 */
export function useRunQueries(
  projectId: number,
  { period, source, endpoint }: { period: AnalyticsPeriod; source: AnalyticsSource; endpoint: string },
) {
  return useQuery({
    queryKey: [...projectKeys.runQueries(projectId), period, source, endpoint],
    queryFn: ({ signal }) =>
      api.get<RunQueries>(
        `/projects/${projectId}/live/queries?${new URLSearchParams({ period, source, endpoint })}`,
        { signal },
      ),
    enabled: Number.isFinite(projectId),
    staleTime: 60_000,
    meta: { inlineErrors: true },
  });
}
