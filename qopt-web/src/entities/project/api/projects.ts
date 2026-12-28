import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type AddWorkflowRequest,
  type ConnectionStatus,
  type ConnectRepositoryRequest,
  type GitHubAppManifest,
  type GitHubSignIn,
  type ProjectMember,
  type ProjectRepository,
  type ProjectSummary,
  type RegisteredProject,
  type RepositoryChoices,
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
  repositoryChoices: (id: number) => ['projects', id, 'repository', 'choices'] as const,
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

/**
 * The GitHub repository for "Create pull request" (ADR 0092); the token never comes back. The person merges the pull
 * request with the workflow in another tab, so the page looks again until it is there.
 */
export function useRepository(id: number) {
  return useQuery({
    queryKey: projectKeys.repository(id),
    queryFn: ({ signal }) => api.get<ProjectRepository>(`/projects/${id}/repository`, { signal }),
    refetchInterval: ({ state: { data } }) => (data?.workflowPullRequestUrl ? 10_000 : false),
    refetchOnWindowFocus: ({ state: { data } }) => (data?.workflowPullRequestUrl ? 'always' : false),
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

/** Repositories of the GitHub App that this person may write to (ADR 0102); more are added in a tab of GitHub. */
export function useRepositoryChoices(id: number, enabled: boolean) {
  return useQuery({
    queryKey: projectKeys.repositoryChoices(id),
    queryFn: ({ signal }) => api.get<RepositoryChoices>(`/projects/${id}/repository/choices`, { signal }),
    enabled,
    refetchOnWindowFocus: 'always',
    meta: { inlineErrors: true },
  });
}

/** Leaves the page for GitHub, which sends the browser back to the settings. */
export function useGitHubSignIn(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api.post<GitHubSignIn>(`/projects/${id}/repository/github-sign-in`),
    meta: { handlesErrors: true },
    onSuccess: ({ url }) => {
      window.location.assign(url);
      // the demo stays on this page
      return client.invalidateQueries({ queryKey: projectKeys.repositoryChoices(id) });
    },
  });
}

/** Leaves the page for GitHub with the form that creates the GitHub App of the platform. */
export function useRegisterGitHubApp(id: number) {
  return useMutation({
    mutationFn: () => api.post<GitHubAppManifest>(`/projects/${id}/repository/github-app`),
    meta: { handlesErrors: true },
    onSuccess: ({ url, manifest }) => {
      const form = document.createElement('form');
      form.method = 'post';
      form.action = url;
      const field = document.createElement('input');
      field.type = 'hidden';
      field.name = 'manifest';
      field.value = manifest;
      form.append(field);
      document.body.append(form);
      form.submit();
      form.remove();
    },
  });
}

export function useAddWorkflow(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: AddWorkflowRequest) =>
      api.post<ProjectRepository>(`/projects/${id}/repository/workflow`, body),
    meta: { handlesErrors: true },
    onSuccess: (repository) => client.setQueryData(projectKeys.repository(id), repository),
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
