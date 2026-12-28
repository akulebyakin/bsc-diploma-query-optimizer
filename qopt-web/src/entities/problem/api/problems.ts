import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  MAX_PAGE_SIZE,
  type CodePlace,
  type ProblemDetail,
  type ProblemList,
  type ProblemTypeInfo,
  type WontFixRequest,
} from '@/shared/api';
import type { PeriodFilter } from '../model/filter';

export const problemKeys = {
  list: (projectId: number, period: PeriodFilter) => ['problems', projectId, period] as const,
  one: (id: number) => ['problem', id] as const,
  place: (id: number) => ['code-place', id] as const,
  types: ['problem-types'] as const,
  endpoints: (projectId: number) => ['endpoints', projectId] as const,
};

/** The problems of a project, rejected and fixed ones too; the period is for open ones. Other filters are applied on the client (see contract). */
export function useProblems(projectId: number, period: PeriodFilter, enabled = true) {
  return useQuery({
    enabled,
    queryKey: problemKeys.list(projectId, period),
    queryFn: ({ signal }) =>
      api.get<ProblemList>(`/projects/${projectId}/problems`, {
        query: { period, status: 'ALL', size: MAX_PAGE_SIZE },
        signal,
      }),
    placeholderData: keepPreviousData,
    meta: { inlineErrors: true },
  });
}

/** The problem types with their descriptions, in the order the server gives (ADR 0084); a release changes them. */
export function useProblemTypes(enabled = true) {
  return useQuery({
    enabled,
    queryKey: problemKeys.types,
    queryFn: ({ signal }) => api.get<ProblemTypeInfo[]>('/problem-types', { signal }),
    staleTime: 60 * 60_000,
    // Every page asks for the count in the menu: a failure here must not replace the page.
    meta: { handlesErrors: true },
  });
}

export function useProblem(id: number) {
  return useQuery({
    queryKey: problemKeys.one(id),
    queryFn: ({ signal }) => api.get<ProblemDetail>(`/problems/${id}`, { signal }),
    enabled: Number.isFinite(id),
  });
}

/** Line and link of a problem's place in the connected repository (ADR 0106); the server may wait for GitHub. */
export function useCodePlace(id: number) {
  return useQuery({
    queryKey: problemKeys.place(id),
    queryFn: ({ signal }) => api.get<CodePlace>(`/problems/${id}/code-place`, { signal }),
    staleTime: 5 * 60_000,
    // Only the link is missing then: a failure here must not replace the page.
    meta: { handlesErrors: true },
  });
}

/** The answer is the problem with its new status; the lists and the open counts of the projects are read again. */
function useWontFixChange<T = undefined>(id: number, send: (body: T) => Promise<ProblemDetail>) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: send,
    meta: { handlesErrors: true },
    onSuccess: (problem) => {
      client.setQueryData(problemKeys.one(id), problem);
      void client.invalidateQueries({
        predicate: (q) => ['problems', 'projects', 'fix-plan'].includes(String(q.queryKey[0])),
      });
    },
  });
}

/** Marks a problem as "Won't fix" with a reason (ADR 0099). */
export function useMarkWontFix(id: number) {
  return useWontFixChange(id, (body: WontFixRequest) =>
    api.put<ProblemDetail>(`/problems/${id}/wont-fix`, body),
  );
}

/** Takes the mark back: the problem is open again, or no longer found, as the latest analysis says. */
export function useClearWontFix(id: number) {
  return useWontFixChange(id, () => api.delete<ProblemDetail>(`/problems/${id}/wont-fix`));
}

export function useEndpoints(projectId: number) {
  return useQuery({
    queryKey: problemKeys.endpoints(projectId),
    queryFn: ({ signal }) => api.get<string[]>(`/projects/${projectId}/endpoints`, { signal }),
    staleTime: 60_000,
  });
}
