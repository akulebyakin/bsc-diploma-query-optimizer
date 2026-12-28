import { useSearchParams } from 'react-router';
import { placeOf, useFixPlan, type ProblemPlace } from '@/entities/fix-plan';
import { filtersFromParams, groupOf, isPartType, partsOf, useProblems } from '@/entities/problem';
import type { ProblemDetail } from '@/shared/api';

export interface GroupPart {
  id: number;
  type: ProblemDetail['type'];
  title: string;
  place: ProblemPlace;
  /** Queries of one request that go away with this problem; null when they are counted at another one. */
  queries: number | null;
}

/** The group a problem belongs to, or the problems a group is made of (ADR 0110), from the list it was opened in. */
export function useGroup(p: ProblemDetail, projectId: number) {
  const [params] = useSearchParams();
  const list = useProblems(projectId, filtersFromParams(params).period);
  const plan = useFixPlan(projectId);
  const items = list.data?.items ?? [];
  const leadOf = (id: number) => items.find((x) => x.id === id)?.leadProblemId ?? id;
  const counted = new Set<number>();
  const parts = partsOf(p, items).map((x): GroupPart => {
    const lead = leadOf(x.id);
    const top = p.topQueries.find(
      (q) => q.problem && (q.problem.id === x.id || leadOf(q.problem.id) === lead),
    );
    // Two findings of one query remove the same queries.
    const again = counted.has(lead);
    counted.add(lead);
    const own = x.measure?.unit === 'TIMES' ? x.measure.value : null;
    return {
      id: x.id,
      type: x.type,
      title: x.title,
      place: placeOf(plan.data?.fixes, x),
      queries: again ? null : (top?.perRequest ?? own),
    };
  });
  const sum = parts.reduce((n, x) => n + (x.queries ?? 0), 0);
  const total = p.measure?.value ?? 0;
  return {
    group: isPartType(p.type) ? groupOf(p, items) : undefined,
    parts,
    total,
    /** Queries that no problem explains. */
    rest: parts.some((x) => x.queries !== null) ? Math.max(0, Math.round(total - sum)) : 0,
    search: params.toString() ? `?${params.toString()}` : '',
  };
}
