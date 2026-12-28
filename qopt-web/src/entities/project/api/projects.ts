import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type ConnectionStatus,
  type ConnectRepositoryRequest,
  type ProjectMember,
  type ProjectRepository,
  type ProjectSummary,
  type RegisteredProject,
} from '@/shared/api';

export const projectKeys = {
  all: ['projects'] as const,
  one: (id: number) => ['projects', id] as const,
  connection: (id: number) => ['projects', id, 'connection'] as const,
  live: (id: number) => ['projects', id, 'live'] as const,
  analytics: (id: number) => ['projects', id, 'analytics'] as const,
  runQueries: (id: number) => ['projects', id, 'run-queries'] as const,
  versions: (id: number) => ['projects', id, 'versions'] as const,
  members: (id: number) => ['projects', id, 'members'] as const,
  repository: (id: number) => ['projects', id, 'repository'] as const,
};

export function useProjects() {
  return useQuery({
    queryKey: projectKeys.all,
    queryFn: ({ signal }) => api.get<ProjectSummary[]>('/projects', { signal }),
    // keeps the connection dots fresh (ADR 0060)
    refetchInterval: 30_000,
  });
}

export function useProject(id: number) {
  return useQuery({
    queryKey: projectKeys.one(id),
    queryFn: ({ signal }) => api.get<ProjectSummary>(`/projects/${id}`, { signal }),
    enabled: Number.isFinite(id),
  });
}

/** Polled every 5 seconds until the first contact, then every 15 seconds (ADR 0060). */
export function useConnection(id: number) {
  return useQuery({
    queryKey: projectKeys.connection(id),
    queryFn: ({ signal }) => api.get<ConnectionStatus>(`/projects/${id}/connection`, { signal }),
    refetchInterval: (query) => (query.state.data?.state === 'WAITING' ? 5000 : 15_000),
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

/** Who may open the project (ADR 0073); the owner comes first. */
export function useMembers(id: number) {
  return useQuery({
    queryKey: projectKeys.members(id),
    queryFn: ({ signal }) => api.get<ProjectMember[]>(`/projects/${id}/members`, { signal }),
    meta: { inlineErrors: true },
  });
}

export function useAddMember(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (email: string) => api.post<ProjectMember>(`/projects/${id}/members`, { email }),
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: projectKeys.members(id) }),
  });
}

export function useRemoveMember(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (userId: number) => api.delete(`/projects/${id}/members/${userId}`),
    onSettled: () => client.invalidateQueries({ queryKey: projectKeys.members(id) }),
  });
}

/** The GitHub repository for "Create pull request" (ADR 0092); the token never comes back. */
export function useRepository(id: number) {
  return useQuery({
    queryKey: projectKeys.repository(id),
    queryFn: ({ signal }) => api.get<ProjectRepository>(`/projects/${id}/repository`, { signal }),
    meta: { inlineErrors: true },
  });
}

/** The plan shows the repository too, so it is read again. */
const planKey = (id: number) => ['fix-plan', id];

export function useConnectRepository(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: ConnectRepositoryRequest) =>
      api.put<ProjectRepository>(`/projects/${id}/repository`, body),
    meta: { handlesErrors: true },
    onSuccess: (repository) => {
      client.setQueryData(projectKeys.repository(id), repository);
      void client.invalidateQueries({ queryKey: planKey(id) });
    },
  });
}

export function useDisconnectRepository(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api.delete(`/projects/${id}/repository`),
    onSettled: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: projectKeys.repository(id) }),
        client.invalidateQueries({ queryKey: planKey(id) }),
      ]),
  });
}
