import type { ProblemSummary, ProblemType } from '@/shared/api/types';

import { problemTypeValues } from './labels';

export type StatusFilter = 'OPEN' | 'IN_PLAN' | 'NOT_DETECTED' | 'WONT_FIX' | 'ALL';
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
    status: pick(
      params.get('status'),
      ['OPEN', 'IN_PLAN', 'NOT_DETECTED', 'WONT_FIX', 'ALL'] as const,
      'OPEN',
    ),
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

type Row = ProblemSummary;

/** Compares two values in the direction of the sort; a value that was not measured (null) is last either way. */
function compare(a: number | null, b: number | null, direction: 1 | -1): number {
  if (a === null || b === null) return a === b ? 0 : a === null ? 1 : -1;
  return direction * (a - b);
}

/** Puts the other findings of a query right after its lead finding (ADR 0074); a lead that is filtered out changes nothing. */
function groupByLead(sorted: Row[]): Row[] {
  const shown = new Set(sorted.map((p) => p.id));
  const isFollower = (p: Row) => p.leadProblemId !== p.id && shown.has(p.leadProblemId);
  return sorted
    .filter((p) => !isFollower(p))
    .flatMap((lead) => [lead, ...sorted.filter((p) => isFollower(p) && p.leadProblemId === lead.id)]);
}

/** Endpoint, type, status and search filter; sort by share of time (default) or calls. Pure: input unchanged. */
export function applyProblemFilters(
  items: readonly ProblemSummary[],
  filters: ProblemFilters,
  /** The tab of a problem; the fix plan moves an open one to "In plan" or "Fixed" (ADR 0107). */
  tabOf: (p: ProblemSummary) => StatusFilter = (p) => p.status,
): ProblemSummary[] {
  const q = filters.q.trim().toLowerCase();
  const direction = filters.order === 'asc' ? 1 : -1;
  const primary = (p: Row) => (filters.sort === 'calls' ? p.calls : p.shareOfTime);
  const secondary = (p: Row) => (filters.sort === 'calls' ? p.shareOfTime : p.calls);
  const sorted = items
    .filter((p) => !filters.endpoint || p.endpoint === filters.endpoint)
    .filter((p) => filters.type === 'ALL' || p.type === filters.type)
    .filter((p) => filters.status === 'ALL' || tabOf(p) === filters.status)
    .filter(
      (p) =>
        !q ||
        p.title.toLowerCase().includes(q) ||
        (p.placeInCode ?? '').toLowerCase().includes(q) ||
        p.summary.toLowerCase().includes(q),
    )
    .sort(
      (a, b) =>
        compare(primary(a), primary(b), direction) ||
        compare(secondary(a), secondary(b), direction) ||
        a.id - b.id,
    );
  return groupByLead(sorted);
}
