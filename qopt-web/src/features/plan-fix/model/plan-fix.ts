import { useMutation, useQueryClient } from '@tanstack/react-query';
import { fixPlanKey, testable, useAddPlannedFix, useFixPlan, useUndoCodeChanged } from '@/entities/fix-plan';
import { useProject } from '@/entities/project';
import type { Suggestion } from '@/shared/api';
import { useTestFix } from './start-test';

type Tested = Pick<Suggestion, 'id' | 'changesData' | 'verdict' | 'runningVerificationId' | 'status'>;

/**
 * "Add to plan" (ADR 0107): a fix without a test gets one at once, so the plan never waits for a second click. A fix
 * that worked once and whose problem came back waits for the change of the code again.
 */
export function usePlanFix(projectId: number) {
  const client = useQueryClient();
  const plan = useFixPlan(projectId).data;
  const add = useAddPlannedFix(projectId);
  const undo = useUndoCodeChanged(projectId);
  const test = useTestFix();
  const hasCopy = useProject(projectId).data?.hasSnapshot !== false;
  return useMutation({
    mutationFn: async ({ problemId, suggestion }: { problemId: number; suggestion?: Tested }) => {
      const worked = plan?.fixes.find(
        (f) =>
          f.step === 'DONE' &&
          (suggestion ? f.suggestion?.id === suggestion.id : !f.suggestion && f.problemId === problemId),
      );
      if (worked) await undo.mutateAsync(worked.id);
      else await add.mutateAsync(suggestion ? { suggestionId: suggestion.id } : { problemId });
      if (suggestion && hasCopy && testable(suggestion)) test.mutate(suggestion.id);
      void client.invalidateQueries({ queryKey: fixPlanKey(projectId) });
    },
    // the requests above already show their own errors
    meta: { handlesErrors: true },
  });
}
