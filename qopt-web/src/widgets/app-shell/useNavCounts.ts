import { useFixPlan } from '@/entities/fix-plan';
import { useProblems, useProblemTypes } from '@/entities/problem';
import { useSuggestions } from '@/entities/suggestion';
import { useVerifications } from '@/entities/verification';
import type { NavCount } from './nav-items';

/** Counts shown next to the sections of the main menu (ADR 0061); the same queries as the pages, so no extra load. */
export function useNavCounts(projectId: number | null): Partial<Record<NavCount, number>> {
  const enabled = projectId !== null;
  const id = projectId ?? 0;
  const problems = useProblems(id, '24h', enabled);
  const suggestions = useSuggestions(id, enabled);
  const verifications = useVerifications(id, enabled);
  const plan = useFixPlan(id, enabled);
  const types = useProblemTypes();
  return {
    problems: problems.data?.items.filter(
      (p) => p.status === 'OPEN' && !plan.data?.fixes.some((f) => f.problemId === p.id),
    ).length,
    fixPlan: plan.data?.fixes.filter((f) => f.step !== 'DONE').length || undefined,
    suggestions: suggestions.data?.length,
    verifications: verifications.data?.length,
    problemTypes: types.data?.length,
  };
}
