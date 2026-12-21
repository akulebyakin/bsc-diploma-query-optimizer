import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, MAX_PAGE_SIZE, type DecisionRequest, type Suggestion, type SuggestionList } from '@/shared/api';

export const suggestionKeys = {
  list: (projectId: number) => ['suggestions', projectId] as const,
  one: (id: number) => ['suggestion', id] as const,
};

export function useSuggestions(projectId: number, enabled = true) {
  return useQuery({
    enabled,
    queryKey: suggestionKeys.list(projectId),
    queryFn: async ({ signal }) =>
      (
        await api.get<SuggestionList>(`/projects/${projectId}/suggestions`, {
          query: { size: MAX_PAGE_SIZE },
          signal,
        })
      ).items,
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
