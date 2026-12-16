import type { ProblemSummary, ProblemType } from '@/shared/api/types';

import { problemTypeValues } from './labels';

export type StatusFilter = 'OPEN' | 'NOT_DETECTED' | 'ALL';
export type PeriodFilter = '24h' | '7d' | '30d';
export type SortKey = 'share' | 'calls';

export interface ProblemFilters {
  endpoint: string;
  type: ProblemType | 'ALL';
  status: StatusFilter;
  period: PeriodFilter;
  q: string;
  sort: SortKey;
  order: 'asc' | 'desc';
}

export const defaultProblemFilters: ProblemFilters = {
  endpoint: '',
  type: 'ALL',
  status: 'OPEN',
  period: '24h',
  q: '',
  sort: 'share',
  order: 'desc',
};

const pick = <T extends string>(value: string | null, allowed: readonly T[], fallback: T): T =>
  allowed.includes(value as T) ? (value as T) : fallback;

/** Filters live in the URL so a filtered list can be shared and Back works (3.2). */
export function filtersFromParams(params: URLSearchParams): ProblemFilters {
  return {
    endpoint: params.get('endpoint') ?? '',
    type: pick<ProblemType | 'ALL'>(params.get('type'), ['ALL', ...problemTypeValues], 'ALL'),
    status: pick(params.get('status'), ['OPEN', 'NOT_DETECTED', 'ALL'] as const, 'OPEN'),
    period: pick(params.get('period'), ['24h', '7d', '30d'] as const, '24h'),
    q: params.get('q') ?? '',
    sort: pick(params.get('sort'), ['share', 'calls'] as const, 'share'),
    order: pick(params.get('order'), ['asc', 'desc'] as const, 'desc'),
  };
}

export function filtersToParams(filters: ProblemFilters): URLSearchParams {
  const params = new URLSearchParams();
  (Object.keys(defaultProblemFilters) as (keyof ProblemFilters)[]).forEach((key) => {
    const value = filters[key];
    if (value !== defaultProblemFilters[key]) params.set(key, value);
  });
  return params;
}

/** "Clear filters" appears when a filter or the search is set; sorting is not a filter. */
export function hasActiveFilters(filters: ProblemFilters): boolean {
  return (
    filters.endpoint !== '' ||
    filters.type !== 'ALL' ||
    filters.status !== 'OPEN' ||
    filters.period !== '24h' ||
    filters.q.trim() !== ''
  );
}

/** Endpoint, type, status and search filter; sort by share of time (default) or calls. Pure: input unchanged. */
export function applyProblemFilters(
  items: readonly ProblemSummary[],
  filters: ProblemFilters,
): ProblemSummary[] {
  const q = filters.q.trim().toLowerCase();
  const direction = filters.order === 'asc' ? 1 : -1;
  const primary = (p: ProblemSummary) => (filters.sort === 'calls' ? p.calls : p.shareOfTime);
  const secondary = (p: ProblemSummary) => (filters.sort === 'calls' ? p.shareOfTime : p.calls);
  return items
    .filter((p) => !filters.endpoint || p.endpoint === filters.endpoint)
    .filter((p) => filters.type === 'ALL' || p.type === filters.type)
    .filter((p) => filters.status === 'ALL' || p.status === filters.status)
    .filter(
      (p) =>
        !q ||
        p.title.toLowerCase().includes(q) ||
        (p.placeInCode ?? '').toLowerCase().includes(q) ||
        p.summary.toLowerCase().includes(q),
    )
    .sort(
      (a, b) =>
        direction * (primary(a) - primary(b)) || direction * (secondary(a) - secondary(b)) || a.id - b.id,
    );
}
