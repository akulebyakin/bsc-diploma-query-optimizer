import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  MAX_PAGE_SIZE,
  type AddUserRequest,
  type RoleInfo,
  type User,
  type UserList,
  type UserPatch,
  type UserRolesRequest,
} from '@/shared/api';

export const userKeys = { all: ['users'] as const, roles: ['roles'] as const };

export function useUsers() {
  return useQuery({
    queryKey: userKeys.all,
    queryFn: async ({ signal }) =>
      (await api.get<UserList>('/users', { query: { size: MAX_PAGE_SIZE }, signal })).items,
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

/** Replaces the roles of a user (ADR 0038); the server ends the user's sessions when they changed. */
export function useSetUserRoles() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, roles }: { id: number } & UserRolesRequest) => {
      const body: UserRolesRequest = { roles };
      return api.put<User>(`/users/${id}/roles`, body);
    },
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: userKeys.all }),
  });
}

export function useDeactivateUser() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => {
      const body: UserPatch = { active: false };
      return api.patch<User>(`/users/${id}`, body);
    },
    onSuccess: () => client.invalidateQueries({ queryKey: userKeys.all }),
  });
}
