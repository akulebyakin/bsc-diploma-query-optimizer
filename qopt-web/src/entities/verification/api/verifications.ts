import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  MAX_PAGE_SIZE,
  type CreateScenarioRequest,
  type ScenarioList,
  type ScenarioVersion,
  type StartVerificationRequest,
  type Verification,
  type VerificationList,
  type VerificationOptions,
  type VerificationPatch,
  type VerificationResult,
} from '@/shared/api';

export const verificationKeys = {
  list: (projectId: number) => ['verifications', projectId] as const,
  one: (id: number) => ['verification', id] as const,
  result: (id: number) => ['verification-result', id] as const,
  options: (suggestionId: number) => ['verification-options', suggestionId] as const,
  scenarios: (suggestionId: number) => ['scenarios', suggestionId] as const,
};

const active = (v?: Verification) => v?.status === 'QUEUED' || v?.status === 'RUNNING';

export function useVerifications(projectId: number, enabled = true) {
  return useQuery({
    enabled,
    queryKey: verificationKeys.list(projectId),
    queryFn: async ({ signal }) =>
      (
        await api.get<VerificationList>(`/projects/${projectId}/verifications`, {
          query: { size: MAX_PAGE_SIZE },
          signal,
        })
      ).items,
    meta: { inlineErrors: true },
  });
}

/** Progress is polled every 5 seconds while queued or running (SCR-08); failures keep polling (ERR-13). */
export function useVerification(id: number, pollMs = 5000) {
  return useQuery({
    queryKey: verificationKeys.one(id),
    queryFn: ({ signal }) => api.get<Verification>(`/verifications/${id}`, { signal }),
    refetchInterval: (query) => (active(query.state.data) || query.state.status === 'error' ? pollMs : false),
    refetchIntervalInBackground: true,
  });
}

export function useVerificationResult(id: number, enabled: boolean) {
  return useQuery({
    queryKey: verificationKeys.result(id),
    queryFn: ({ signal }) => api.get<VerificationResult>(`/verifications/${id}/result`, { signal }),
    enabled,
    staleTime: 60_000,
  });
}

export function useVerificationOptions(suggestionId: number) {
  return useQuery({
    queryKey: verificationKeys.options(suggestionId),
    queryFn: ({ signal }) =>
      api.get<VerificationOptions>(`/suggestions/${suggestionId}/verification-options`, { signal }),
  });
}

/** Stored scenario versions of the suggestion and the draft of its newest finished verification (ADR 0042). */
export function useScenarios(suggestionId: number) {
  return useQuery({
    queryKey: verificationKeys.scenarios(suggestionId),
    queryFn: ({ signal }) => api.get<ScenarioList>(`/suggestions/${suggestionId}/scenarios`, { signal }),
  });
}

/** Stores a new version; 422 INVALID_SCENARIO carries the messages in `scenarioErrors`. */
export function useCreateScenario(suggestionId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: CreateScenarioRequest) =>
      api.post<ScenarioVersion>(`/suggestions/${suggestionId}/scenarios`, body),
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: verificationKeys.scenarios(suggestionId) }),
  });
}

export function useStartVerification(suggestionId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: StartVerificationRequest) =>
      api.post<Verification>(`/suggestions/${suggestionId}/verifications`, body),
    meta: { handlesErrors: true },
    onSuccess: (v) => {
      client.setQueryData(verificationKeys.one(v.id), v);
      return client.invalidateQueries({
        predicate: (q) =>
          ['verifications', 'suggestions', 'suggestion', 'problem'].includes(String(q.queryKey[0])),
      });
    },
  });
}

/** PATCH with status CANCELLED (ADR 0021); 409 VERIFICATION_NOT_CANCELLABLE when the job has started meanwhile. */
export function useCancelVerification(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => {
      const body: VerificationPatch = { status: 'CANCELLED' };
      return api.patch<Verification>(`/verifications/${id}`, body);
    },
    onSuccess: (v) => client.setQueryData(verificationKeys.one(id), v),
  });
}
