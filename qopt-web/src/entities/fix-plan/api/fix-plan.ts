import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type AddPlannedFixRequest,
  type CodeChangedRequest,
  type FixPlan,
  type FixStep,
} from '@/shared/api';

export const fixPlanKey = (projectId: number) => ['fix-plan', projectId] as const;

/** Steps that change without the user: a test runs, or new requests are awaited. */
const MOVING: readonly FixStep[] = ['TESTING', 'CHECK_LIVE'];

/** The plan is shared by the team and by AI agents; it is polled while a step runs on the platform (SCR-19). */
export function useFixPlan(projectId: number, enabled = true, pollMs = 5000) {
  return useQuery({
    enabled,
    queryKey: fixPlanKey(projectId),
    queryFn: ({ signal }) => api.get<FixPlan>(`/projects/${projectId}/fix-plan`, { signal }),
    refetchInterval: (query) =>
      query.state.data?.fixes.some((f) => MOVING.includes(f.step)) ? pollMs : false,
    // Also read by the sidebar: without this a 404 of this call would replace every page.
    meta: { handlesErrors: true },
  });
}

function usePlanMutation<T>(projectId: number, mutationFn: (input: T) => Promise<FixPlan>) {
  const client = useQueryClient();
  return useMutation({
    mutationFn,
    onSuccess: (plan) => client.setQueryData(fixPlanKey(projectId), plan),
  });
}

export const useAddPlannedFix = (projectId: number) =>
  usePlanMutation(projectId, (fix: AddPlannedFixRequest) =>
    api.post<FixPlan>(`/projects/${projectId}/fix-plan/fixes`, fix),
  );

export const useRemovePlannedFix = (projectId: number) =>
  usePlanMutation(projectId, (fixId: number) =>
    api.delete<FixPlan>(`/projects/${projectId}/fix-plan/fixes/${fixId}`),
  );

export const useMarkCodeChanged = (projectId: number) =>
  usePlanMutation(projectId, (fixIds: number[]) => {
    const body: CodeChangedRequest = { fixIds };
    return api.post<FixPlan>(`/projects/${projectId}/fix-plan/code-changed`, body);
  });
