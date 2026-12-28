import { placeOf, useFixPlan } from '@/entities/fix-plan';
import { useProblems, useProblemTypes } from '@/entities/problem';
import type { NavCount } from './nav-items';

/** Counts shown next to the sections of the main menu (ADR 0061); the same queries as the pages, so no extra load. */
export function useNavCounts(projectId: number | null): Partial<Record<NavCount, number>> {
  const enabled = projectId !== null;
  const id = projectId ?? 0;
  const problems = useProblems(id, '24h', enabled);
  const plan = useFixPlan(id, enabled);
  const types = useProblemTypes();
  return {
    problems: problems.data?.items.filter((p) => placeOf(plan.data?.fixes, p) === 'OPEN').length,
    fixPlan: plan.data?.fixes.filter((f) => f.step !== 'DONE').length || undefined,
    problemTypes: types.data?.length,
  };
}
