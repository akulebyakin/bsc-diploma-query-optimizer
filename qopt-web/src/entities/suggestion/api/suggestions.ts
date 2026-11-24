import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type DecisionRequest, type Suggestion, type SuggestionSummary } from '@/shared/api';

export const suggestionKeys = {
  list: (projectId: number) => ['suggestions', projectId] as const,
  one: (id: number) => ['suggestion', id] as const,
};

export function useSuggestions(projectId: number) {
  return useQuery({
    queryKey: suggestionKeys.list(projectId),
    queryFn: ({ signal }) => api.get<SuggestionSummary[]>(`/projects/${projectId}/suggestions`, { signal }),
    meta: { inlineErrors: true },
  });
}

export function useSuggestion(id: number) {
  return useQuery({
    queryKey: suggestionKeys.one(id),
    queryFn: ({ signal }) => api.get<Suggestion>(`/suggestions/${id}`, { signal }),
    enabled: Number.isFinite(id),
  });
}

/** Accept, reject or reopen (SCR-09). Conflicts (ERR-09) and field errors are shown by the dialog. */
export function useDecide(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: DecisionRequest) => api.post<Suggestion>(`/suggestions/${id}/decision`, body),
    meta: { handlesErrors: true },
    onSuccess: (suggestion) => {
      client.setQueryData(suggestionKeys.one(id), suggestion);
      return client.invalidateQueries({
        predicate: (q) => ['suggestions', 'problem', 'verification-result'].includes(String(q.queryKey[0])),
      });
    },
  });
}
