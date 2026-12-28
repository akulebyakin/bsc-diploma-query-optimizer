import { useQuery } from '@tanstack/react-query';
import { api, MAX_PAGE_SIZE, type Suggestion, type SuggestionList } from '@/shared/api';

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
