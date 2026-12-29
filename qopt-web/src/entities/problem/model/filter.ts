import type { ProblemSummary, ProblemType } from '@/shared/api/types';

import { byEndpoint, isPartType, partsOf } from './group';
import { problemTypeValues } from './labels';

export type StatusFilter = 'OPEN' | 'IN_PLAN' | 'NOT_DETECTED' | 'WONT_FIX' | 'ALL';
export type PeriodFilter = '24h' | '7d' | '30d';
export type SortKey = 'share' | 'calls';

export interface ProblemFilters {
  /** None = all endpoints. */
  endpoint: readonly string[];
  type: ProblemType | 'ALL';
  status: StatusFilter;
  period: PeriodFilter;
  q: string;
  sort: SortKey;
  order: 'asc' | 'desc';
}

export const defaultProblemFilters: ProblemFilters = {
  endpoint: [],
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
    endpoint: params.getAll('endpoint').filter(Boolean),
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
  filters.endpoint.forEach((endpoint) => params.append('endpoint', endpoint));
  (Object.keys(defaultProblemFilters) as (keyof ProblemFilters)[]).forEach((key) => {
    if (key === 'endpoint') return;
    const value = filters[key];
    if (value !== defaultProblemFilters[key]) params.set(key, value);
  });
  return params;
}

/** "Clear filters" appears when a filter or the search is set; sorting is not a filter. */
export function hasActiveFilters(filters: ProblemFilters): boolean {
  return (
    filters.endpoint.length > 0 ||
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

/**
 * Puts the other findings of a query right after its lead finding (ADR 0074); a lead that is filtered out changes
 * nothing. A group is no lead: its problems stand under it on their own (ADR 0110).
 */
function groupByLead(sorted: Row[], groups: readonly Row[]): Row[] {
  const shown = new Set(sorted.map((p) => p.id));
  const isFollower = (p: Row) =>
    p.leadProblemId !== p.id &&
    shown.has(p.leadProblemId) &&
    !groups.some((g) => g.id === p.leadProblemId || g.id === p.id);
  return sorted
    .filter((p) => !isFollower(p))
    .flatMap((lead) => [lead, ...sorted.filter((p) => isFollower(p) && p.leadProblemId === lead.id)]);
}

/** Puts a request with too many queries above the problems that cause them; the first of them sets the place. */
function groupByRequest(rows: Row[], groups: readonly Row[], keepAlone: boolean): Row[] {
  const blocks = new Map<number, Row[]>();
  const order: (Row | number)[] = [];
  let last: number | undefined;
  for (const p of rows) {
    const group = groups.find((g) => g.id === p.id || (isPartType(p.type) && g.endpoint === p.endpoint));
    // another finding of the query of a part stays with it
    const id = group?.id ?? (rows.some((r) => r.id === p.leadProblemId && r.id !== p.id) ? last : undefined);
    last = id;
    if (id === undefined) {
      order.push(p);
      continue;
    }
    if (!blocks.has(id)) {
      blocks.set(id, []);
      order.push(id);
    }
    if (p.id !== id) blocks.get(id)?.push(p);
  }
  return order.flatMap((x) => {
    if (typeof x !== 'number') return [x];
    const parts = blocks.get(x) ?? [];
    const group = groups.find((g) => g.id === x);
    // all its problems are on another tab: there is nothing to do here
    return group && (parts.length > 0 || keepAlone) ? [group, ...parts] : [];
  });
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
    .filter((p) => !filters.endpoint.length || filters.endpoint.includes(p.endpoint ?? ''))
    .filter((p) => filters.type === 'ALL' || p.type === filters.type)
    .filter((p) => filters.status === 'ALL' || tabOf(p) === filters.status)
    .filter(
      (p) =>
        !q || [p.title, p.endpoint, p.placeInCode, p.summary].some((text) => text?.toLowerCase().includes(q)),
    )
    .sort(
      (a, b) =>
        compare(primary(a), primary(b), direction) ||
        compare(secondary(a), secondary(b), direction) ||
        a.id - b.id,
    );
  // The tabs "Fixed" and "Rejected" and a list of one type name single problems.
  const grouped = filters.type === 'ALL' && !['NOT_DETECTED', 'WONT_FIX'].includes(filters.status);
  const groups = grouped ? items.filter((p) => partsOf(p, items).length > 0) : [];
  return byEndpoint(groupByRequest(groupByLead(sorted, groups), groups, q !== ''));
}
