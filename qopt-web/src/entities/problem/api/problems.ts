import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api, MAX_PAGE_SIZE, type ProblemDetail, type ProblemList } from '@/shared/api';
import type { PeriodFilter } from '../model/filter';

export const problemKeys = {
  list: (projectId: number, period: PeriodFilter) => ['problems', projectId, period] as const,
  one: (id: number) => ['problem', id] as const,
  endpoints: (projectId: number) => ['endpoints', projectId] as const,
};

/** The latest analysis of a project for a period; other filters are applied on the client (see contract). */
export function useProblems(projectId: number, period: PeriodFilter, enabled = true) {
  return useQuery({
    enabled,
    queryKey: problemKeys.list(projectId, period),
    queryFn: ({ signal }) =>
      api.get<ProblemList>(`/projects/${projectId}/problems`, {
        query: { period, size: MAX_PAGE_SIZE },
        signal,
      }),
    placeholderData: keepPreviousData,
    meta: { inlineErrors: true },
  });
}

export function useProblem(id: number) {
  return useQuery({
    queryKey: problemKeys.one(id),
    queryFn: ({ signal }) => api.get<ProblemDetail>(`/problems/${id}`, { signal }),
    enabled: Number.isFinite(id),
  });
}

export function useEndpoints(projectId: number) {
  return useQuery({
    queryKey: problemKeys.endpoints(projectId),
    queryFn: ({ signal }) => api.get<string[]>(`/projects/${projectId}/endpoints`, { signal }),
    staleTime: 60_000,
  });
}
