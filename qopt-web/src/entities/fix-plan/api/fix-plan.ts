import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type AddPlannedFixRequest,
  type ApplicationUrlRequest,
  type CodeChangedRequest,
  type CreatePullRequestRequest,
  type FixPlan,
  type FixStep,
} from '@/shared/api';

export const fixPlanKey = (projectId: number) => ['fix-plan', projectId] as const;

/** Steps that change without the user: a test runs, or new requests are awaited. */
const MOVING: readonly FixStep[] = ['TESTING', 'CHECK_LIVE'];

/** A step runs on the platform, or a pull request is on its way in GitHub (ADR 0092). */
const moves = (plan: FixPlan | undefined) =>
  plan !== undefined &&
  (plan.pullRequest?.status === 'RUNNING' ||
    plan.pullRequest?.status === 'OPEN' ||
    plan.fixes.some((f) => MOVING.includes(f.step)));

/** The plan is shared by the team and by AI agents; it is polled while a step runs on the platform (SCR-19). */
export function useFixPlan(projectId: number, enabled = true, pollMs = 5000) {
  return useQuery({
    enabled,
    queryKey: fixPlanKey(projectId),
    queryFn: ({ signal }) => api.get<FixPlan>(`/projects/${projectId}/fix-plan`, { signal }),
    refetchInterval: (query) => (moves(query.state.data) ? pollMs : false),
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

/** The fix waits for the change of the code again (ADR 0107). */
export const useUndoCodeChanged = (projectId: number) =>
  usePlanMutation(projectId, (fixId: number) =>
    api.delete<FixPlan>(`/projects/${projectId}/fix-plan/fixes/${fixId}/code-changed`),
  );

/** Where the application runs, for links to its pages; null forgets it. */
export const useSetApplicationUrl = (projectId: number) =>
  usePlanMutation(projectId, (applicationUrl: string | null) => {
    const body: ApplicationUrlRequest = { applicationUrl };
    return api.put<FixPlan>(`/projects/${projectId}/fix-plan/application-url`, body);
  });

export const useCreatePullRequest = (projectId: number) =>
  usePlanMutation(projectId, (fixIds: number[]) => {
    const body: CreatePullRequestRequest = { fixIds };
    return api.post<FixPlan>(`/projects/${projectId}/fix-plan/pull-request`, body);
  });
