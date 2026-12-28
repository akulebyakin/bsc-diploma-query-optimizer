import { fixedRows, placeOf, useFixPlan } from '@/entities/fix-plan';
import {
  applyProblemFilters,
  defaultProblemFilters,
  useProblems,
  useProblemTypes,
  withoutGroups,
} from '@/entities/problem';
import type { NavCount } from './nav-items';

/** Counts shown next to the sections of the main menu (ADR 0061); the same queries as the pages, so no extra load. */
export function useNavCounts(projectId: number | null): Partial<Record<NavCount, number>> {
  const enabled = projectId !== null;
  const id = projectId ?? 0;
  const problems = useProblems(id, '24h', enabled);
  const plan = useFixPlan(id, enabled);
  const types = useProblemTypes();
  return {
    problems:
      problems.data &&
      withoutGroups(
        applyProblemFilters(problems.data.items, defaultProblemFilters, (p) => placeOf(plan.data?.fixes, p)),
      ).length,
    fixPlan: plan.data?.fixes.filter((f) => f.step !== 'DONE').length || undefined,
    fixed:
      (problems.data && plan.data && fixedRows(plan.data.fixes, problems.data.items).length) || undefined,
    problemTypes: types.data?.length,
  };
}
