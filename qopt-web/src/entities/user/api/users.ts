import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type AddUserRequest, type RoleInfo, type User } from '@/shared/api';

export const userKeys = { all: ['users'] as const, roles: ['roles'] as const };

export function useUsers() {
  return useQuery({
    queryKey: userKeys.all,
    queryFn: ({ signal }) => api.get<User[]>('/users', { signal }),
    meta: { inlineErrors: true },
  });
}

export function useRoles() {
  return useQuery({
    queryKey: userKeys.roles,
    queryFn: ({ signal }) => api.get<RoleInfo[]>('/roles', { signal }),
    staleTime: Infinity,
  });
}

export function useAddUser() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: AddUserRequest) => api.post<User>('/users', body),
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: userKeys.all }),
  });
}

export function useDeactivateUser() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.post<User>(`/users/${id}/deactivate`),
    onSuccess: () => client.invalidateQueries({ queryKey: userKeys.all }),
  });
}
