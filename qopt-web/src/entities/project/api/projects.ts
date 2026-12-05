import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type ConnectionStatus, type ProjectSummary, type RegisteredProject } from '@/shared/api';

export const projectKeys = {
  all: ['projects'] as const,
  one: (id: number) => ['projects', id] as const,
  connection: (id: number) => ['projects', id, 'connection'] as const,
  live: (id: number) => ['projects', id, 'live'] as const,
};

export function useProjects() {
  return useQuery({
    queryKey: projectKeys.all,
    queryFn: ({ signal }) => api.get<ProjectSummary[]>('/projects', { signal }),
  });
}

export function useProject(id: number) {
  return useQuery({
    queryKey: projectKeys.one(id),
    queryFn: ({ signal }) => api.get<ProjectSummary>(`/projects/${id}`, { signal }),
    enabled: Number.isFinite(id),
  });
}

/** Polled every 5 seconds until the first queries arrive (SCR-04). */
export function useConnection(id: number) {
  return useQuery({
    queryKey: projectKeys.connection(id),
    queryFn: ({ signal }) => api.get<ConnectionStatus>(`/projects/${id}/connection`, { signal }),
    refetchInterval: (query) => (query.state.data?.state === 'RECEIVING' ? false : 5000),
  });
}

export function useRegisterProject() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (name: string) => api.post<RegisteredProject>('/projects', { name }),
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: projectKeys.all }),
  });
}

export function useCreateAccessKey(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api.post<RegisteredProject>(`/projects/${id}/access-key`),
    onSuccess: () => client.invalidateQueries({ queryKey: projectKeys.connection(id) }),
  });
}
