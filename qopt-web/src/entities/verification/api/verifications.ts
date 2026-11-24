import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type StartVerificationRequest,
  type Verification,
  type VerificationOptions,
  type VerificationResult,
  type VerificationSummary,
} from '@/shared/api';

export const verificationKeys = {
  list: (projectId: number) => ['verifications', projectId] as const,
  one: (id: number) => ['verification', id] as const,
  result: (id: number) => ['verification-result', id] as const,
  options: (suggestionId: number) => ['verification-options', suggestionId] as const,
};

const active = (v?: Verification) => v?.status === 'QUEUED' || v?.status === 'RUNNING';

export function useVerifications(projectId: number) {
  return useQuery({
    queryKey: verificationKeys.list(projectId),
    queryFn: ({ signal }) =>
      api.get<VerificationSummary[]>(`/projects/${projectId}/verifications`, { signal }),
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

export function useCancelVerification(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api.post<Verification>(`/verifications/${id}/cancel`),
    onSuccess: (v) => client.setQueryData(verificationKeys.one(id), v),
  });
}
